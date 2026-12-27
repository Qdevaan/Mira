package com.mira.player.loading

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.IntentCompat
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Kept
import com.mira.player.data.Release
import com.mira.player.data.Secret
import com.mira.player.data.UpdateNotes
import com.mira.player.data.Updates
import com.mira.player.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Gets new versions of the app from its own project, and hands them to Android to install. */
class Updating(private val app: Context, private val scope: CoroutineScope) {
  sealed interface State {
    data object Idle : State
    data object Looking : State
    data object Newest : State
    data class Getting(val release: Release, val part: Float) : State
    data class Ready(val release: Release) : State

    /** [refused] is that there is a key, but not the right one. */
    data class NoKey(val refused: Boolean) : State
    data class Failed(val why: String) : State
  }

  // Where Android doesn't take it along to another phone, which couldn't open the key anyway
  val notes = Kept(app.noBackupFilesDir.resolve("updates.json"), UpdateNotes.serializer(), UpdateNotes(), scope)
  private val folder = app.noBackupFilesDir.resolve("updates")
  private fun file(release: Release) = folder.resolve("Mira-${release.build}.apk")

  private val _state = MutableStateFlow<State>(State.Idle)
  val state: StateFlow<State> = _state.asStateFlow()
  private var job: Job? = null

  init {
    val ready = notes.now.ready
    if (ready != null && ready.build > BuildConfig.VERSION_CODE && file(ready).exists()) {
      _state.value = State.Ready(ready)
    } else {
      folder.deleteRecursively()
      if (ready != null) notes.change { it.copy(ready = null) }
    }
  }

  fun useKey(key: String) {
    notes.change { it.copy(key = if (key.isBlank()) "" else Secret.close(key.trim())) }
    look()
  }

  /** Now and then, when the app is opened. Large files only where they cost nothing. */
  fun lookBySelf() {
    val notes = notes.now
    if (!notes.auto || System.currentTimeMillis() - notes.at in 0..PAUSE_MS) return
    if (app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) return
    look()
  }

  fun look() {
    if (job?.isActive == true) return
    val before = _state.value
    job = scope.launch {
      _state.value = State.Looking
      _state.value = try {
        val key = notes.now.key.takeIf { it.isNotEmpty() }
        val opened = key?.let { Secret.open(it) ?: throw Updates.NoKey(refused = true) }
        val updates = Updates(notes.now.from, opened)
        val newest = updates.newest(FILE)
        notes.change { it.copy(at = System.currentTimeMillis()) }
        if (newest == null || newest.build <= BuildConfig.VERSION_CODE) State.Newest else get(updates, newest)
      } catch (needed: Updates.NoKey) {
        State.NoKey(needed.refused)
      } catch (failed: Exception) {
        Log.w("Mira", "can't look for a new version", failed)
        // What was ready still is
        before as? State.Ready ?: State.Failed(Fetch.why(failed))
      }
    }
  }

  private fun get(updates: Updates, release: Release): State {
    val file = file(release)
    if (!file.exists()) {
      folder.deleteRecursively()
      folder.mkdirs()
      _state.value = State.Getting(release, 0f)
      updates.get(release, file) { _state.value = State.Getting(release, it) }
    }
    // Android checks who signed it. This only sees to it that it is this app at all
    val inside = app.packageManager.getPackageArchiveInfo(file.path, 0)
    if (inside?.packageName != app.packageName) {
      file.delete()
      return State.Failed(tr("What GitHub sent isn't Mira."))
    }
    notes.change { it.copy(ready = release) }
    return State.Ready(release)
  }

  /** Android has to be told once that this app may install something. */
  fun mayInstall() = app.packageManager.canRequestPackageInstalls()

  fun permission(): Intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))

  /** The app ends when it works, because it is replaced. */
  fun install() {
    val release = (_state.value as? State.Ready)?.release ?: return
    if (job?.isActive == true) return
    job = scope.launch {
      runCatching {
        val file = file(release)
        val installer = app.packageManager.packageInstaller
        val how = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
          setAppPackageName(app.packageName)
          setSize(file.length())
          // Whoever tapped "Install" needn't be asked again, if Android agrees
          if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        installer.openSession(installer.createSession(how)).use { session ->
          session.openWrite("Mira", 0, file.length()).use { out ->
            file.inputStream().use { it.copyTo(out) }
            session.fsync(out)
          }
          val answer = PendingIntent.getBroadcast(app, 0, Intent(app, Installed::class.java), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
          session.commit(answer.intentSender)
        }
      }.onFailure {
        Log.w("Mira", "can't install the new version", it)
        _state.value = State.Failed(tr("The new version can't be installed."))
      }
    }
  }

  internal fun answered(status: Int, message: String?) {
    Log.i("Mira", "installing: $status $message")
    // Who said no may want it later
    if (status == PackageInstaller.STATUS_SUCCESS || status == PackageInstaller.STATUS_FAILURE_ABORTED) return
    _state.value = State.Failed(
      when (status) {
        PackageInstaller.STATUS_FAILURE_STORAGE -> tr("There isn't enough space for the new version.")
        PackageInstaller.STATUS_FAILURE_BLOCKED -> tr("Your phone blocks it. On a Samsung, turn off “Auto Blocker” in the phone's settings.")
        PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> tr("The new version doesn't fit to this one.")
        else -> tr("Android didn't install the new version.")
      },
    )
  }

  private companion object {
    const val PAUSE_MS = 60 * 60 * 1000L
    val FILE = if (Build.SUPPORTED_ABIS.first() == "x86_64") "Mira-x86_64.apk" else "Mira.apk"
  }
}

/** Android's answer to an installation. */
class Installed : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
      runCatching { context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    } else {
      App.app.updating.answered(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
  }
}
