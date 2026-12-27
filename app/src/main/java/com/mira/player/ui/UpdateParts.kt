package com.mira.player.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.loading.Updating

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
  val state by App.app.updating.state.collectAsState()
  val install = rememberInstall()
  when (val now = state) {
    is Updating.State.Ready -> Goes("A new version is ready", "Mira ${now.release.name}. Tap to install it", Glyphs.Update, install)
    is Updating.State.Getting -> Column {
      Note("Getting Mira ${now.release.name}")
      Progress(now.part, Modifier.padding(horizontal = Space.l))
    }
    else -> Unit
  }
}

@Composable
internal fun UpdateSettings() {
  val updating = App.app.updating
  val state by updating.state.collectAsState()
  val notes by updating.notes.flow.collectAsState()
  val install = rememberInstall()
  var writing by remember { mutableStateOf(false) }

  Note("This is Mira ${BuildConfig.VERSION_NAME}.")
  when (val now = state) {
    is Updating.State.Ready -> {
      if (now.release.news.isNotEmpty()) Note("New in ${now.release.name}:\n${now.release.news}")
      Solid("Install Mira ${now.release.name}", Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), Glyphs.Update, onClick = install)
      Note("Mira closes for it. Open it again afterwards: your videos, settings and places all stay.")
    }
    is Updating.State.Getting -> {
      Note("Getting Mira ${now.release.name}")
      Progress(now.part, Modifier.padding(horizontal = Space.l))
    }
    Updating.State.Looking -> Note("Looking for a new version")
    Updating.State.Newest -> Note("It is the newest one.")
    is Updating.State.Failed -> Note(now.why)
    is Updating.State.NoKey -> Note(if (now.refused) "GitHub doesn't accept the key. It may have run out, or not be for Mira's project." else "Mira's project on GitHub is private, so it only opens with a key.")
    Updating.State.Idle -> if (notes.at > 0) Note("Looked for a new one ${DateUtils.getRelativeTimeSpanString(notes.at).toString().replaceFirstChar { it.lowercase() }}.")
  }
  if (state !is Updating.State.Ready) {
    Solid("Look for a new version", Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), enabled = state != Updating.State.Looking && state !is Updating.State.Getting) { updating.look() }
  }
  OnOff("Get new versions by itself", "Looks when you open Mira, and downloads over Wi-Fi", notes.auto) { on -> updating.notes.change { it.copy(auto = on) } }
  Goes(if (notes.key.isEmpty()) "Key for GitHub" else "Use another key", if (notes.key.isEmpty()) "Needed once, while the project is private" else "There is one. It never leaves this phone, except to GitHub") { writing = true }
  if (writing) GitHubKey(notes.key.isNotEmpty()) { writing = false }
}

@Composable
private fun GitHubKey(has: Boolean, onClose: () -> Unit) {
  val context = LocalContext.current
  var typed by remember { mutableStateOf("") }
  Question("Key for GitHub", onClose, "Use it", {
    App.app.updating.useKey(typed)
    onClose()
  }, "Not now", ready = typed.isNotBlank()) {
    Note("1. Tap “Make a key” and sign in to GitHub.\n2. Under “Repository access” pick “Only select repositories”, then Mira.\n3. Under “Permissions”, “Contents” has to say “Read-only”.\n4. Generate it, copy it and paste it here.")
    Quiet("Make a key") { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE))) } }
    Field(typed, "The key", secret = true) { typed = it }
    if (has) Quiet("Forget the old one") {
      App.app.updating.useKey("")
      onClose()
    }
  }
}

private const val PAGE = "https://github.com/settings/personal-access-tokens/new?name=Mira+updates&description=Lets+Mira+fetch+its+new+versions&contents=read"
