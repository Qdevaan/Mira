package com.mira.player.player

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Lines
import com.mira.player.data.Offer
import com.mira.player.data.Online
import com.mira.player.ui.Field
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Goes
import com.mira.player.ui.Note
import com.mira.player.ui.OnOff
import com.mira.player.ui.Quiet
import com.mira.player.ui.Radius
import com.mira.player.ui.RowBones
import com.mira.player.ui.Size
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.Type
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.strong
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All that is said, as a list that one can search. A tap goes there. */
@Composable
fun WhatWasSaid(player: Player, onDone: () -> Unit) {
  val state by player.script.state.collectAsState()
  val delay by player.subtitleDelay.collectAsState()
  var asked by remember { mutableStateOf("") }
  LaunchedEffect(Unit) { player.readScript() }

  Column {
    when (val now = state) {
      null, Script.State.Reading -> {
        Note("Reading the subtitles")
        RowBones(4, picture = false)
      }
      is Script.State.None -> Note(now.why)
      is Script.State.Read -> {
        val later = (delay * 1000).toLong()
        val found = remember(now, asked) { Lines.search(now.lines, asked) }
        // Where one is, once: the list shouldn't run away under the finger
        val here = remember(now) { Lines.at(now.lines, player.positionMs.value - later) }
        val list = rememberLazyListState((here - 2).coerceAtLeast(0))
        LaunchedEffect(asked) { if (asked.isNotBlank()) list.scrollToItem(0) else list.scrollToItem((here - 2).coerceAtLeast(0)) }
        Field(asked, "A word you remember", Modifier.padding(start = Space.l, end = Space.l, bottom = Space.s), Glyphs.Search) { asked = it }
        if (found.isEmpty()) Note("Nobody says that in this video.")
        LazyColumn(state = list) {
          itemsIndexed(found) { _, line ->
            val current = now.lines.getOrNull(here) === line
            Row(
              Modifier.fillMaxWidth()
                .clickable {
                  player.seekTo(line.startMs + later)
                  onDone()
                }
                .heightIn(min = Size.touch).padding(horizontal = Space.l, vertical = Space.s),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
            ) {
              Text(clock(line.startMs + later), Modifier.widthIn(min = Size.time), style = Type.label, color = colours.muted)
              Text(line.text.replace('\n', ' '), style = if (current) Type.body.strong else Type.body, color = if (current) colours.accent else colours.text)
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
    Quiet("Get a key") { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.opensubtitles.com/en/consumers"))) } }
    Field(typed, "The key", Modifier.padding(horizontal = Space.l)) { typed = it }
    Solid("Use it", Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), enabled = typed.isNotBlank()) { player.settings { it.copy(subtitleKey = typed.trim()) } }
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
    DropdownMenu(choosing, { choosing = false }, shape = Radius.control, containerColor = colours.high, tonalElevation = Dp.Hairline) {
      LANGUAGES.forEach { one ->
        DropdownMenuItem({ Text(nameOf(one)) }, {
          player.settings { it.copy(subtitleLanguage = one) }
          choosing = false
        })
      }
    }
  }
  if (offers == null) {
    Solid("Look for “${video?.title.orEmpty()}”", Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), enabled = !busy) {
      ask {
        val now = video ?: return@ask
        offers = withContext(Dispatchers.IO) { Online(key).search(now.tidy, now.bits(context)?.use { Online.hash(it) }, language) }
      }
    }
    Note("Only the title and a number made from the file are sent.")
  }
  if (busy) RowBones(3, picture = false)
  trouble?.let {
    Note(it)
    if (settings.subtitleKey.isNotEmpty()) Quiet("Use another key") { player.settings { all -> all.copy(subtitleKey = "") } }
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
  if (intro != null) Quiet("Forget the marks") { player.markIntro { null } }
}
