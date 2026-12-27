package com.mira.player.player

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Lines
import com.mira.player.data.Offer
import com.mira.player.data.Online
import com.mira.player.ui.clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

@Composable
private fun Field(text: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
  Row(
    modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.weight(1f)) {
      if (text.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
      BasicTextField(
        text, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      )
    }
    if (text.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Clear") }
  }
}

@Composable
private fun Note(text: String) {
  Text(text, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** All that is said, as a list that one can search. A tap goes there. */
@Composable
fun WhatWasSaid(player: Player, onDone: () -> Unit) {
  val state by player.script.state.collectAsState()
  val delay by player.subtitleDelay.collectAsState()
  var asked by remember { mutableStateOf("") }
  LaunchedEffect(Unit) { player.readScript() }

  Column(Modifier.padding(horizontal = 12.dp)) {
    when (val now = state) {
      null, Script.State.Reading -> Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
        Text("Reading the subtitles")
      }
      is Script.State.None -> Note(now.why)
      is Script.State.Read -> {
        val later = (delay * 1000).toLong()
        val found = remember(now, asked) { Lines.search(now.lines, asked) }
        // Where one is, once: the list shouldn't run away under the finger
        val here = remember(now) { Lines.at(now.lines, player.positionMs.value - later) }
        val list = rememberLazyListState((here - 2).coerceAtLeast(0))
        LaunchedEffect(asked) { if (asked.isNotBlank()) list.scrollToItem(0) else list.scrollToItem((here - 2).coerceAtLeast(0)) }
        Field(asked, "A word you remember", Modifier.padding(bottom = 8.dp)) { asked = it }
        if (found.isEmpty()) Note("Nobody says that in this video.")
        LazyColumn(state = list) {
          itemsIndexed(found) { _, line ->
            val current = now.lines.getOrNull(here) === line
            Row(
              Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                .clickable {
                  player.seekTo(line.startMs + later)
                  onDone()
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(clock(line.startMs + later), Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              Text(line.text.replace('\n', ' '), style = MaterialTheme.typography.bodyMedium)
            }
          }
        }
      }
    }
  }
}

private val LANGUAGES = listOf(
  "en", "ar", "bn", "zh-cn", "nl", "fr", "de", "el", "he", "hi", "hu", "id", "it", "ja", "ko", "fa", "pl", "pt-br", "pt-pt", "ro", "ru", "es", "sv", "ta", "th", "tr",
  "uk", "ur", "vi",
)

private fun nameOf(language: String): String = Locale.forLanguageTag(language).getDisplayName(Locale.ENGLISH).ifEmpty { language }

@Composable
fun FindOnline(player: Player, onDone: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsState()
  val video by player.video.collectAsState()
  val scope = rememberCoroutineScope()
  val key = settings.subtitleKey.ifEmpty { BuildConfig.SUBTITLE_KEY }
  val language = settings.subtitleLanguage ?: Locale.getDefault().language.takeIf { own -> LANGUAGES.any { it == own } } ?: "en"
  var choosing by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  var trouble by remember { mutableStateOf<String?>(null) }
  var offers by remember(language, video?.address) { mutableStateOf<List<Offer>?>(null) }

  if (key.isEmpty()) {
    var typed by remember { mutableStateOf("") }
    Note("The subtitles come from OpenSubtitles.com. They ask for a key, which is free: make an account there, then a “consumer”, and paste its key here. Only once.")
    TextButton({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.opensubtitles.com/en/consumers"))) } }) { Text("Get a key") }
    Field(typed, "The key") { typed = it }
    Button({ player.settings { it.copy(subtitleKey = typed.trim()) } }, Modifier.padding(vertical = 10.dp), enabled = typed.isNotBlank()) { Text("Use it") }
    return
  }

  fun ask(what: suspend () -> Unit) {
    if (busy) return
    busy = true
    trouble = null
    scope.launch {
      try {
        what()
      } catch (stopped: CancellationException) {
        throw stopped
      } catch (failed: IOException) {
        trouble = failed.message?.takeIf { it.startsWith("OpenSubtitles") || it.startsWith("That is") || it.startsWith("Too many") } ?: "No connection to OpenSubtitles.com."
      } catch (_: RuntimeException) {
        trouble = "OpenSubtitles.com sent something that can't be read."
      } finally {
        busy = false
      }
    }
  }

  Box {
    Goes("Language", nameOf(language)) { choosing = true }
    DropdownMenu(choosing, { choosing = false }) {
      LANGUAGES.forEach { one ->
        DropdownMenuItem({ Text(nameOf(one)) }, {
          player.settings { it.copy(subtitleLanguage = one) }
          choosing = false
        })
      }
    }
  }
  if (offers == null) {
    Button(
      {
        ask {
          val now = video ?: return@ask
          offers = withContext(Dispatchers.IO) { Online(key).search(now.tidy, now.channel(context)?.use { Online.hash(it) }, language) }
        }
      },
      Modifier.fillMaxWidth().padding(vertical = 10.dp), enabled = !busy,
    ) { Text("Look for “${video?.title.orEmpty()}”", maxLines = 1) }
    Note("Only the title and a number made from the file are sent.")
  }
  if (busy) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp)
  trouble?.let {
    Note(it)
    if (settings.subtitleKey.isNotEmpty()) TextButton({ player.settings { all -> all.copy(subtitleKey = "") } }) { Text("Use another key") }
  }
  if (offers?.isEmpty() == true) Note("There are none in ${nameOf(language)} for this video.")
  offers?.forEach { offer ->
    val about = listOfNotNull("Made for this file".takeIf { offer.exact }, "${offer.downloads} downloads", "with sounds described".takeIf { offer.forDeaf }).joinToString(", ")
    Goes(offer.release, about) {
      ask {
        val file = withContext(Dispatchers.IO) {
          val bytes = Online(key).get(offer)
          if (Lines.read(bytes).isEmpty()) throw IOException("OpenSubtitles.com sent an empty file.")
          val name = (nameOf(offer.language) + " " + offer.file).filter { it.isLetterOrDigit() || it == ' ' || it == '-' }
          App.app.filesDir.resolve("subtitles").apply { mkdirs() }.resolve("$name.srt").apply { writeBytes(bytes) }
        }
        player.addSubtitles(Uri.fromFile(file))
        onDone()
      }
    }
  }
}

/** Marked once, for every episode. */
@Composable
fun IntroPanel(player: Player) {
  val video by player.video.collectAsState()
  val position by player.positionMs.collectAsState()
  val intros by App.app.intros.flow.collectAsState()
  val settings by App.app.settings.flow.collectAsState()
  val tidy = video?.tidy ?: return
  val intro = intros[com.mira.player.data.Show.keyOf(tidy.title)]

  Note("Go to where the intro begins and tap the first one. Do the same where it ends. Every episode of ${tidy.title} then gets a button to skip it.")
  Goes("It begins here, at ${clock(position)}", intro?.startMs?.let { "Marked at ${clock(it)}" } ?: "Not marked yet") {
    player.markIntro { it.copy(startMs = position) }
  }
  Goes("It ends here, at ${clock(position)}", intro?.endMs?.let { "Marked at ${clock(it)}" } ?: "Not marked yet") {
    player.markIntro { it.copy(endMs = position) }
  }
  if (intro?.startMs != null && intro.endMs != null && !intro.whole) Note("The end has to come after the beginning, by no more than ten minutes.")
  OnOff("Skip intros without asking", on = settings.skipIntros) { on -> player.settings { it.copy(skipIntros = on) } }
  if (intro != null) TextButton({ player.markIntro { null } }) { Text("Forget the marks") }
}
