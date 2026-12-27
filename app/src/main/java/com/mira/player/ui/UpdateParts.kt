package com.mira.player.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.loading.Updating
import com.mira.player.tr

/** Asks Android for the permission first, if that is missing. */
@Composable
private fun rememberInstall(): () -> Unit {
  val updating = App.app.updating
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (updating.mayInstall()) updating.install() }
  return { if (updating.mayInstall()) updating.install() else runCatching { ask.launch(updating.permission()) } }
}

/** On the first page, only while there is something new. */
@Composable
fun UpdateRow() {
  val state by App.app.updating.state.collectAsStateWithLifecycle()
  val install = rememberInstall()
  when (val now = state) {
    is Updating.State.Ready -> OnItsCard(Modifier.padding(top = Space.m)) { Goes(tr("A new version is ready"), tr("Mira {0}. Tap to install it", now.release.name), Glyphs.Update, Hue.GREEN, install) }
    is Updating.State.Getting -> Column {
      Note(tr("Getting Mira {0}", now.release.name))
      Progress(now.part, Modifier.padding(horizontal = Space.l))
    }
    else -> Unit
  }
}

/** One button for all of it: it looks, it shows how far the download is, and it installs. */
@Composable
internal fun UpdateSettings() {
  val updating = App.app.updating
  val state by updating.state.collectAsStateWithLifecycle()
  val notes by updating.notes.flow.collectAsStateWithLifecycle()
  val install = rememberInstall()
  val now = state
  val ready = now as? Updating.State.Ready

  Note(tr("This is Mira {0}.", BuildConfig.VERSION_NAME))
  Loads(
    if (ready != null) tr("Install Mira {0}", ready.release.name) else tr("Check for updates"),
    when (now) {
      Updating.State.Looking -> -1f
      is Updating.State.Getting -> now.part
      else -> null
    },
    if (now is Updating.State.Getting) tr("Getting Mira {0}", now.release.name) else tr("Checking for updates"),
    Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), Glyphs.Update,
  ) { if (ready != null) install() else updating.look() }
  when (now) {
    is Updating.State.Ready -> {
      if (now.release.news.isNotEmpty()) Note(tr("New in {0}:\n{1}", now.release.name, now.release.news))
      Note(tr("Mira closes to install it. Your videos, settings and positions stay."))
    }
    is Updating.State.Getting -> Note(tr("Getting Mira {0}", now.release.name))
    Updating.State.Looking -> Note(tr("Checking for updates"))
    Updating.State.Newest -> Note(tr("You have the latest version."))
    is Updating.State.Failed -> Note(now.why)
    Updating.State.Idle -> if (notes.at > 0) Note(tr("Looked for a new one {0}.", DateUtils.getRelativeTimeSpanString(notes.at).toString().replaceFirstChar { it.lowercase() }))
  }
  OnOff(tr("Update automatically"), tr("Checks when you open Mira and downloads over Wi-Fi"), notes.auto) { on -> updating.notes.change { it.copy(auto = on) } }
  Note(tr("New versions come from Mira's own project on GitHub. Android only installs them if they carry the same signature as this one."))
}
