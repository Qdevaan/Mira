package com.mira.player.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.Tongue
import com.mira.player.data.Settings
import com.mira.player.tr
import java.util.Locale


internal val LANGUAGES = listOf(
  "en", "ar", "bn", "zh-cn", "nl", "fr", "de", "el", "he", "hi", "hu", "id", "it", "ja", "ko", "fa", "pl", "pt-br", "pt-pt", "ro", "ru", "es", "sv", "ta", "th", "tr",
  "uk", "ur", "vi",
)

fun languageName(language: String): String = Locale.forLanguageTag(language).getDisplayName(Tongue.locale).ifEmpty { language }

/** The one to look for: what one chose, else the phone's. */
fun subtitleLanguage(settings: Settings): String = settings.subtitleLanguage ?: Locale.getDefault().language.takeIf { it in LANGUAGES } ?: "en"

/** For the subtitles from the internet. */
@Composable
fun SubtitleLanguage() {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  var choosing by remember { mutableStateOf(false) }
  Box(Modifier.onCard()) {
    Goes(tr("Language"), languageName(subtitleLanguage(settings))) { choosing = true }
    Menu(choosing, { choosing = false }) {
      LANGUAGES.forEach { one ->
        MenuRow(languageName(one), chosen = one == subtitleLanguage(settings)) {
          App.app.settings.change { it.copy(subtitleLanguage = one) }
          choosing = false
        }
      }
    }
  }
}

private fun keep(key: String) = App.app.settings.change { it.copy(subtitleKey = key.trim()) }

/** Asks for the key that OpenSubtitles.com wants, among the other things of a panel. */
@Composable
fun SubtitleKey() {
  var typed by rememberSaveable { mutableStateOf("") }
  Column {
    KeyField(typed, { keep(typed) }) { typed = it }
    Solid(tr("Save key"), Modifier.fillMaxWidth().padding(horizontal = LocalEdge.current, vertical = Space.m), enabled = typed.isNotBlank()) { keep(typed) }
  }
}

/** The same in a sheet of its own. */
@Composable
fun AskForKey(onClose: () -> Unit) {
  var typed by rememberSaveable { mutableStateOf("") }
  val done = {
    keep(typed)
    onClose()
  }
  Question("OpenSubtitles.com", onClose, tr("Save key"), done, tr("Not now"), ready = typed.isNotBlank()) { KeyField(typed, done) { typed = it } }
}

@Composable
private fun KeyField(typed: String, onDone: () -> Unit, onChange: (String) -> Unit) {
  val context = LocalContext.current
  Column {
    Note(tr("OpenSubtitles.com asks every app for a key. It is free: make an account there, then a “consumer”, and paste its key here. Only once."))
    Soft(tr("Get a key"), Modifier.alone(), Glyphs.Globe) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.opensubtitles.com/en/consumers"))) } }
    Field(
      typed, tr("Paste the key here"), Modifier.padding(horizontal = LocalEdge.current, vertical = Space.s), keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
      // Not before there is one
      actions = KeyboardActions { if (typed.isNotBlank()) onDone() }, onChange = onChange,
    )
  }
}
