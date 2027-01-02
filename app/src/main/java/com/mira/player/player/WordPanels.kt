package com.mira.player.player

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Lines
import com.mira.player.data.Names
import com.mira.player.data.Offer
import com.mira.player.data.Online
import com.mira.player.data.Trouble
import com.mira.player.listed
import com.mira.player.tr
import com.mira.player.trn
import com.mira.player.ui.Field
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Goes
import com.mira.player.ui.LocalEdge
import com.mira.player.ui.Note
import com.mira.player.ui.OnOff
import com.mira.player.ui.RowBones
import com.mira.player.ui.Size
import com.mira.player.ui.Soft
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.SubtitleKey
import com.mira.player.ui.SubtitleLanguage
import com.mira.player.ui.Type
import com.mira.player.ui.alone
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.languageName
import com.mira.player.ui.strong
import com.mira.player.ui.subtitleLanguage
import java.io.IOException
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
        Note(tr("Reading the subtitles"))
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
        Field(asked, tr("Search for a word"), Modifier.padding(start = Space.l, end = Space.l, bottom = Space.s), Glyphs.Search) { asked = it }
        if (found.isEmpty()) Note(tr("No match in this video."))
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

@Composable
fun FindOnline(player: Player, onDone: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsState()
  val video by player.video.collectAsState()
  val scope = rememberCoroutineScope()
  val key = settings.subtitleKey.ifEmpty { BuildConfig.SUBTITLE_KEY }
  val language = subtitleLanguage(settings)
  var busy by remember { mutableStateOf(false) }
  var trouble by remember { mutableStateOf<String?>(null) }
  var offers by remember(language, video?.address) { mutableStateOf<List<Offer>?>(null) }

  if (key.isEmpty()) return SubtitleKey()
  // The name of the file isn't always what others call the film
  var title by remember(video?.address) { mutableStateOf(video?.title.orEmpty()) }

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
        trouble = failed.takeIf { it is Trouble }?.message ?: tr("No connection to OpenSubtitles.com.")
      } catch (_: RuntimeException) {
        trouble = tr("OpenSubtitles.com sent something that can't be read.")
      } finally {
        busy = false
      }
    }
  }

  SubtitleLanguage()
  Field(title, tr("Title of the film or show"), Modifier.padding(horizontal = LocalEdge.current, vertical = Space.s), Glyphs.Search) {
    title = it
    offers = null
  }
  if (offers == null) {
    Solid(tr("Look for subtitles"), Modifier.fillMaxWidth().padding(horizontal = LocalEdge.current, vertical = Space.m), Glyphs.Search, enabled = !busy && title.isNotBlank()) {
      ask {
        val now = video ?: return@ask
        // Whoever writes another title doesn't want what fits to the file
        val own = title.trim() == now.title
        offers = withContext(Dispatchers.IO) { Online(key).search(if (own) now.tidy else Names.of(title), if (own) now.bits(context)?.use { Online.hash(it) } else null, language) }
      }
    }
    Note(tr("Only the title and a number made from the file are sent."))
  }
  if (busy) RowBones(3, picture = false)
  trouble?.let {
    Note(it)
    if (settings.subtitleKey.isNotEmpty()) Soft(tr("Use another key"), Modifier.alone()) { player.settings { all -> all.copy(subtitleKey = "") } }
  }
  if (offers?.isEmpty() == true) Note(tr("There are none in {0} for this video.", languageName(language)))
  offers?.forEach { offer ->
    val about = listOfNotNull(tr("Made for this file").takeIf { offer.exact }, trn(offer.downloads, "1 download", "{0} downloads"), tr("for the hearing impaired").takeIf { offer.forDeaf }).listed()
    Goes(offer.release, about) {
      ask {
        val file = withContext(Dispatchers.IO) {
          val bytes = Online(key).get(offer)
          if (Lines.read(bytes).isEmpty()) throw Trouble(tr("OpenSubtitles.com sent an empty file."))
          val name = (languageName(offer.language) + " " + offer.file).filter { it.isLetterOrDigit() || it == ' ' || it == '-' }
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

  Note(tr("Go to where the intro begins and tap the first one. Do the same where it ends. Every episode of {0} then gets a button to skip it.", tidy.title))
  Goes(tr("The intro starts here, at {0}", clock(position)), intro?.startMs?.let { tr("Marked at {0}", clock(it)) } ?: tr("Not marked yet")) {
    player.markIntro { it.copy(startMs = position) }
  }
  Goes(tr("The intro ends here, at {0}", clock(position)), intro?.endMs?.let { tr("Marked at {0}", clock(it)) } ?: tr("Not marked yet")) {
    player.markIntro { it.copy(endMs = position) }
  }
  if (intro?.startMs != null && intro.endMs != null && !intro.whole) Note(tr("The end has to come after the beginning, by no more than ten minutes."))
  OnOff(tr("Skip intros automatically"), on = settings.skipIntros) { on -> player.settings { it.copy(skipIntros = on) } }
  if (intro != null) Soft(tr("Remove the marks"), Modifier.alone()) { player.markIntro { null } }
}
