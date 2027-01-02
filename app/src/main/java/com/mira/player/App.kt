package com.mira.player

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.webkit.CookieManager
import com.mira.player.data.Backup
import com.mira.player.data.Bin
import com.mira.player.data.Intro
import com.mira.player.data.Kept
import com.mira.player.data.Library
import com.mira.player.data.Link
import com.mira.player.data.Links
import com.mira.player.data.Many
import com.mira.player.data.Mark
import com.mira.player.data.Near
import com.mira.player.data.Offering
import com.mira.player.data.Pcs
import com.mira.player.data.Posters
import com.mira.player.data.Renaming
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Vault
import com.mira.player.data.Video
import com.mira.player.data.Web
import com.mira.player.loading.Downloads
import com.mira.player.loading.Shrinking
import com.mira.player.loading.Updating
import com.mira.player.player.Hearing
import com.mira.player.player.OnTv
import com.mira.player.player.Player
import com.mira.player.player.Together
import com.mira.player.player.WatchedOver
import com.mira.player.ui.LastLight
import com.mira.player.ui.Thumbs
import com.mira.player.ui.Type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

class App : Application() {
  override fun onCreate() {
    super.onCreate()
    app = this
    speak()
    // What the first page needs is read while Android still makes its window
    background.launch { Type.ready(this@App) }
    background.launch {
      seen.now
      LastLight.now(true)
      LastLight.now(false)
    }
    // The app's own browser isn't even started for this, unless something comes from a page that was open in it
    Web.cookies = { address -> runCatching { CookieManager.getInstance().getCookie(address) }.getOrNull() }
    registerActivityLifecycleCallbacks(Leaving(
      left = {
        inFront.value = false
        unlocked.value = false
        leftAt = SystemClock.elapsedRealtime()
        background.launch { Shortcuts.update(this@App) }
      },
      // Back after a moment, one is still the same person
      back = {
        inFront.value = true
        leftAt?.let { if (SystemClock.elapsedRealtime() - it > AWAY_MS) open.value = false }
        leftAt = null
      },
    ))
  }

  /** In the language that was chosen, or the phone's. */
  fun speak() = Tongue.speak(this, settings.now.language)

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    speak()
  }

  private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val settings by lazy { Kept(filesDir.resolve("settings.json"), Settings.serializer(), Settings(), background) }

  /** The colours the app had last, taken from a film. See Tokens.kt */
  val tones by lazy { Kept(filesDir.resolve("tones.json"), ListSerializer(Float.serializer()), emptyList(), background) }
  val seen by lazy {
    Kept(filesDir.resolve("seen.json"), MapSerializer(String.serializer(), Seen.serializer()), emptyMap(), background)
  }
  val library by lazy { Library(this, background) }

  /** What one threw away. */
  val bin by lazy { Bin(this, library, background) }

  val renaming by lazy { Renaming(this) }

  /** For each show, by [com.mira.player.data.Show.keyOf]. */
  val intros by lazy {
    Kept(filesDir.resolve("intros.json"), MapSerializer(String.serializer(), Intro.serializer()), emptyMap(), background)
  }
  /** The places that are marked in each video. */
  val marks by lazy {
    Kept(filesDir.resolve("marks.json"), MapSerializer(String.serializer(), ListSerializer(Mark.serializer())), emptyMap(), background)
  }

  /** The videos to watch later, the last one first. */
  val later by lazy { Kept(filesDir.resolve("later.json"), ListSerializer(String.serializer()), emptyList(), background) }

  /** The favourites, the last one first. */
  val hearts by lazy { Kept(filesDir.resolve("hearts.json"), ListSerializer(String.serializer()), emptyList(), background) }

  fun heart(video: Video) = hearts.change { if (video.key in it) it - video.key else listOf(video.key) + it }

  /** By their names. */
  val collections by lazy {
    Kept(filesDir.resolve("collections.json"), MapSerializer(String.serializer(), ListSerializer(String.serializer())), emptyMap(), background)
  }

  /** Without the private videos: the file may be passed on, and their names are in it. Not on the main thread. */
  fun backup(): Backup {
    val secret = vault.keys()
    return Backup(
      settings.now, seen.now - secret, intros.now, marks.now - secret, later.now - secret,
      collections.now.mapValues { (_, inside) -> inside - secret }.filterValues { it.isNotEmpty() }, hearts.now - secret,
    )
  }

  fun bringBack(old: Backup) {
    settings.change { now -> old.settings.copy(subtitleKey = now.subtitleKey, kids = now.kids) }
    speak()
    seen.change { Backup.together(it, old.seen) }
    intros.change { old.intros + it }
    marks.change { Backup.marks(it, old.marks) }
    later.change { (it + old.later).distinct() }
    hearts.change { (it + old.hearts).distinct() }
    collections.change { Backup.collections(it, old.collections) }
  }

  val posters by lazy { Posters(this, library, settings, background) }

  val pcs by lazy { Pcs(this, background) }

  val near by lazy { Near(this) }

  val tv by lazy { OnTv(this, background) }

  /** Its converter wants the main thread. */
  val shrinking by lazy { Shrinking(this, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }

  val together by lazy { Together(this, player, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }

  /** Looks at the clock while children watch. */
  val watchedOver by lazy { WatchedOver(this, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }

  /** Writes down what is said. Only once it is asked for, or when it goes on. */
  val hearing by lazy { Hearing(this, player, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }

  val vault by lazy { Vault(this, library, background) }

  /** Whether the private videos may be seen. Only until one leaves the app. */
  val unlocked = MutableStateFlow(false)

  /** Whether one has shown who one is, for those who lock the whole app. */
  val open = MutableStateFlow(false)

  /** Whether one can see any of the app's screens. */
  val inFront = MutableStateFlow(false)

  /** Whether the video is in the small window, above this or other apps. */
  val floating = MutableStateFlow(false)

  /** Null while the app is on the screen, also when that is made anew. */
  private var leftAt: Long? = null

  /** A phone without a lock has nothing to ask for, and nobody should be shut out of the app because of that. */
  fun locked(): Boolean = settings.now.lock && !open.value && getSystemService(KeyguardManager::class.java).isDeviceSecure

  /** Starting the engine takes a moment, so it is made when it is first needed and then kept. */
  val player by lazy { Player(this).also { running.value = it } }

  /** Null until the engine was needed. */
  val running = MutableStateFlow<Player?>(null)

  /** The addresses that were played, the last one first. */
  val links by lazy { Kept(filesDir.resolve("links.json"), ListSerializer(Link.serializer()), emptyList(), background) }

  val downloads by lazy { Downloads(this, settings, seen, background) }

  val updating by lazy { Updating(this, background) }

  /** One came here to search. */
  val searching = MutableStateFlow(false)

  /** A link to download, which another screen or app gave. */
  val wanted = MutableStateFlow<String?>(null)

  /** What can be downloaded there. Here, so that it is still there after the phone was turned. */
  val offered = MutableStateFlow<Offering?>(null)

  /** Many things to choose from, pasted or found on a page. */
  val listed = MutableStateFlow<Many?>(null)

  /** A video at an address. It is remembered, so that one finds it again. */
  fun link(address: String): Video {
    val link = Link(address, System.currentTimeMillis())
    links.change { Links.added(it, link) }
    return link.video()
  }

  /** Neither its address stays nor the picture of it. */
  fun unlink(video: Video) {
    links.change { all -> all.filter { it.address != video.address } }
    background.launch { Thumbs.forget(video) }
  }

  companion object {
    lateinit var app: App
      private set
    private const val AWAY_MS = 60_000L
  }
}

/** Tells when none of the app's screens can be seen any more, and when one can again. */
private class Leaving(private val left: () -> Unit, private val back: () -> Unit) : Application.ActivityLifecycleCallbacks {
  private var seen = 0

  override fun onActivityStarted(activity: Activity) {
    if (seen++ == 0) back()
  }

  override fun onActivityStopped(activity: Activity) {
    seen--
    // Turning the phone makes the screen anew. That isn't leaving
    if (seen == 0 && !activity.isChangingConfigurations) left()
  }

  override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
  override fun onActivityResumed(activity: Activity) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
  override fun onActivityDestroyed(activity: Activity) = Unit
}
