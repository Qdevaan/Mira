package com.mira.player.ui

import com.mira.player.Tongue
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.mira.player.App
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
  val settings by App.app.settings.flow.collectAsState()
  var choosing by remember { mutableStateOf(false) }
  Box {
    Goes(tr("Language"), languageName(subtitleLanguage(settings))) { choosing = true }
    DropdownMenu(choosing, { choosing = false }, shape = Radius.control, containerColor = colours.high, tonalElevation = Dp.Hairline) {
      LANGUAGES.forEach { one ->
        DropdownMenuItem({ Text(languageName(one)) }, {
          App.app.settings.change { it.copy(subtitleLanguage = one) }
          choosing = false
        })
      }
    }
  }
}

/** Asks for the key that OpenSubtitles.com wants. */
@Composable
fun SubtitleKey(onDone: () -> Unit = {}) {
  val context = LocalContext.current
  var typed by remember { mutableStateOf("") }
  Column {
    Note(tr("OpenSubtitles.com asks every app for a key. It is free: make an account there, then a “consumer”, and paste its key here. Only once."))
    Quiet(tr("Get a key")) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.opensubtitles.com/en/consumers"))) } }
    Field(typed, tr("Paste the key here"), Modifier.padding(horizontal = Space.l)) { typed = it }
    Solid(tr("Save key"), Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), enabled = typed.isNotBlank()) {
      App.app.settings.change { it.copy(subtitleKey = typed.trim()) }
      onDone()
    }
  }
}
