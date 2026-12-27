package com.mira.player.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Code
import com.mira.player.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Below the private videos: whether they are encrypted. */
@Composable
internal fun Encryption() {
  val vault = App.app.vault
  val on by vault.encrypted.collectAsStateWithLifecycle()
  val working by vault.working.collectAsStateWithLifecycle()
  // Kept while the phone is turned, or somebody writes down a code that isn't the one any more
  var fresh by rememberSaveable { mutableStateOf<String?>(null) }
  var stopping by remember { mutableStateOf(false) }
  var showing by remember { mutableStateOf<String?>(null) }

  Grouped(Modifier.padding(top = Space.l)) {
    working?.let {
      Column(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(if (it.closing) tr("Encrypting: {0} %", (it.part * 100).roundToInt()) else tr("Decrypting: {0} %", (it.part * 100).roundToInt()))
        Progress(it.part)
        Text(tr("You can keep watching. Leave Mira open until it is done."), style = Type.caption, color = colours.muted)
      }
    }
    OnOff(tr("Encrypt private videos"), tr("No other app and no PC can open them, even if somebody finds the files."), on, Glyphs.Shield, Hue.GREEN) {
      if (!it) stopping = true else fresh = vault.code() ?: Code.new()
    }
    if (on) Goes(tr("Show the recovery code"), tr("For a new phone, or after installing Mira again"), Glyphs.Code, Hue.BLUE) { showing = vault.code() }
    Note(if (on) tr("Hidden from your gallery and other apps, and encrypted.") else tr("Hidden from your gallery and other apps, but not encrypted."))
  }

  fresh?.let { code ->
    var typed by rememberSaveable { mutableStateOf("") }
    Question(
      tr("Your recovery code"), { fresh = null }, tr("Encrypt"), {
        fresh = null
        vault.encrypt(code)
      }, tr("Not now"), ready = Code.tidy(typed) == Code.last(code),
    ) {
      TheCode(code)
      Text(tr("Write it down and keep it safe. You need it after installing Mira again, or on another phone. Without it, nobody can open these videos again, not even you."))
      Field(typed, tr("The last four characters"), label = true, keyboard = PLAIN) { typed = it.take(8) }
    }
  }
  showing?.let { code -> Question(tr("Your recovery code"), { showing = null }, tr("Close"), { showing = null }) { TheCode(code) } }
  if (stopping) {
    Question(
      tr("Stop encrypting?"), { stopping = false }, tr("Decrypt"), {
        stopping = false
        vault.decrypt()
      }, tr("Keep encrypted"),
    ) { Text(tr("Your private videos are decrypted one after the other. They stay hidden from your gallery.")) }
  }
}

private val PLAIN = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done)

@Composable
private fun TheCode(code: String) {
  val context = LocalContext.current
  // Two lines of the same length are easier to write down
  Text(code.split('-').chunked(3).joinToString("\n") { it.joinToString("-") }, style = Type.title.code)
  Quiet(tr("Copy the code")) { copy(context, code) }
}

private fun copy(context: Context, code: String) {
  val clip = ClipData.newPlainText(null, code)
  // Android then doesn't show it in the corner of the screen
  clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
  context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** Stands where the private videos are, if they were encrypted by another phone or before Mira was installed again. */
@Composable
internal fun NeedsCode() {
  val scope = rememberCoroutineScope()
  var typed by rememberSaveable { mutableStateOf("") }
  var wrong by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var lost by remember { mutableStateOf(false) }

  fun enter() {
    if (busy || typed.isBlank()) return
    busy = true
    scope.launch {
      wrong = !App.app.vault.enter(typed)
      busy = false
    }
  }

  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Instead(Glyphs.Lock, tr("Your private videos are encrypted."), detail = tr("Enter the recovery code that you wrote down when you turned this on."))
    Column(Modifier.padding(horizontal = Space.l), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
      Field(typed, tr("Recovery code"), keyboard = PLAIN, actions = KeyboardActions(onDone = { enter() })) {
        typed = it
        wrong = false
      }
      if (wrong) Text(tr("This isn't the right code."), style = Type.label, color = colours.text)
      Solid(tr("Open them"), enabled = !busy && typed.isNotBlank(), plays = true, onClick = ::enter)
      Quiet(tr("I don't have the code")) { lost = true }
    }
  }
  if (lost) {
    Question(
      tr("Start with a new private folder?"), { lost = false }, tr("Start again"), {
        lost = false
        App.app.vault.putAside()
      }, tr("Go back"),
    ) { Text(tr("Without the code these videos can't be opened. Mira doesn't delete them, but puts them aside, in case you find it later.")) }
  }
}
