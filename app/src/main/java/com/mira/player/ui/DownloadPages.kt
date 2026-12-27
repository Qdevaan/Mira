package com.mira.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Codec
import com.mira.player.data.Names
import com.mira.player.data.Offering
import com.mira.player.data.Rendition
import com.mira.player.loading.Download
import com.mira.player.loading.Downloads
import com.mira.player.loading.Stage
import java.util.Locale

private fun about(bytes: Long) = if (bytes > 0) "about ${size(bytes)}" else ""

/** The best that a phone's screen can show. More only takes longer. */
private fun usual(pictures: List<Rendition>): Rendition? = pictures.firstOrNull { it.height in 1..1080 } ?: pictures.firstOrNull()

private fun usual(sounds: List<Rendition>, own: String): List<Rendition> =
  listOfNotNull(sounds.firstOrNull { it.language?.substringBefore('-') == own } ?: sounds.firstOrNull { it.standard } ?: sounds.firstOrNull())

/** What of a link one wants to have: which quality, which languages, which subtitles. */
@Composable
internal fun ChoosePage(offering: Offering, onBack: () -> Unit, onLoad: (String, Rendition?, List<Rendition>, List<Rendition>, String?, Boolean) -> Unit) {
  val settings by App.app.settings.flow.collectAsState()
  val own = remember { Locale.getDefault().language }
  var name by remember { mutableStateOf(offering.name) }
  var picture by remember { mutableStateOf(usual(offering.pictures)) }
  val sounds = offering.soundsOf(picture)
  var chosenSounds by remember { mutableStateOf(usual(sounds, own)) }
  val subtitles = offering.subtitlesOf(picture)
  var without by remember { mutableStateOf(emptySet<String>()) }
  val key = settings.subtitleKey.ifEmpty { BuildConfig.SUBTITLE_KEY }
  var online by remember { mutableStateOf(false) }
  var writing by remember { mutableStateOf(false) }
  val metered by App.app.downloads.metered.collectAsState()
  var asking by remember { mutableStateOf(false) }

  fun load(anywhere: Boolean) =
    onLoad(name, picture, chosenSounds, subtitles.filter { it.label !in without }, subtitleLanguage(settings).takeIf { online && key.isNotEmpty() }, anywhere)

  fun take(one: Rendition?) {
    picture = one
    // The same languages as before, in the group that belongs to this quality
    val now = offering.soundsOf(one)
    chosenSounds = now.filter { new -> chosenSounds.any { it.label == new.label } }.ifEmpty { usual(now, own) }
  }

  Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(spacing())) {
      PageTitle("Download", onBack)
      Field(name, "Name", Modifier.padding(horizontal = Space.l), label = true) { name = it }

      if (offering.file != null) {
        val file = offering.file
        Heading("Quality")
        Choice("Original", listOf(file.extension.uppercase(), size(file.size).takeIf { file.size > 0 }.orEmpty()).filter { it.isNotEmpty() }.joinToString(", "), true) {}
        Note(if (file.sound) "This is only sound. It goes into your music." else "This link is a single file, so there is one quality. All its sound and subtitles come along.")
      }
      if (offering.pictures.isNotEmpty()) {
        Heading("Quality")
        offering.pictures.forEach { one ->
          val detail = listOf(about(offering.size(one, emptyList())), Codec.name(one.codecs).orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
          Choice(one.label, detail, one == picture) { take(one) }
        }
        // Whatever is not in the picture can be had without it
        if (offering.soundsOf(null).any { it.pieces != null }) Choice("Only the sound", "Goes into your music", picture == null) { take(null) }
      }
      val heard = sounds.filter { picture != null || it.pieces != null }
      if (heard.size > 1 || heard.isNotEmpty() && picture != null) {
        Heading("Sound")
        heard.forEach { one ->
          OnOff(one.label, on = one in chosenSounds) { on -> chosenSounds = if (on) chosenSounds + one else (chosenSounds - one).ifEmpty { chosenSounds } }
        }
      }
      if (picture != null || offering.file?.sound == false) {
        Heading("Subtitles")
        subtitles.forEach { one -> OnOff(one.label, on = one.label !in without) { on -> without = if (on) without - one.label else without + one.label } }
        if (subtitles.isEmpty() && offering.file == null) Note("This stream has none of its own.")
        OnOff("From OpenSubtitles.com", if (key.isEmpty()) "Needs a free key, once" else "In ${languageName(subtitleLanguage(settings))}, looked up by the name above", online && key.isNotEmpty()) { on ->
          if (key.isEmpty()) writing = true
          online = on
        }
      }
    }
    val bytes = offering.size(picture, chosenSounds)
    Box(Modifier.aboveTheEdge().padding(horizontal = Space.l, vertical = Space.m)) {
      Solid(if (bytes > 0) "Download, ${if (offering.file != null) size(bytes) else about(bytes)}" else "Download", Modifier.fillMaxWidth(), Glyphs.Download, enabled = name.isNotBlank(), plays = true) {
        if (metered && !settings.loadAnywhere) asking = true else load(false)
      }
    }
  }
  if (asking) {
    val bytes = offering.size(picture, chosenSounds)
    Question("You aren't on Wi-Fi", { asking = false }, "Wait for Wi-Fi", {
      asking = false
      load(false)
    }, "Cancel") {
      Text(if (bytes > 0) "This download uses about ${size(bytes)} of your mobile data." else "This download uses your mobile data, and nobody knows how much.")
      Quiet("Download now anyway") {
        asking = false
        load(true)
      }
    }
  }
  if (writing) Question("OpenSubtitles.com", { writing = false }, "Done", { writing = false }) { SubtitleKey { writing = false } }
}

/** One that is going on, waits, or is finished. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DownloadRow(one: Download, now: Downloads.Now?, onOpen: () -> Unit, onRemove: () -> Unit) {
  val here = now
  // Read, so that the row changes with the network
  val metered by App.app.downloads.metered.collectAsState()
  val waits = one.stage == Stage.WAITING && metered && !App.app.downloads.mayLoad(one)
  val part = here?.part ?: one.part
  val going = one.stage == Stage.WAITING || one.stage == Stage.LOADING || one.stage == Stage.JOINING
  val held = here?.held ?: one.held
  val amount = if (one.size > 0) "${size(held)} of ${if (one.single) "" else "about "}${size(maxOf(one.size, held))}" else size(held)
  val said = when (one.stage) {
    Stage.WAITING -> if (waits) "Waits for Wi-Fi" else "Waiting"
    Stage.LOADING -> if (here == null) "Starting" else listOfNotNull(amount, "${size(here.speed)}/s", left(here)).joinToString(", ")
    Stage.JOINING -> "Joining video and sound"
    Stage.PAUSED -> listOfNotNull("Paused", one.trouble, amount.takeIf { held > 0 }).joinToString(". ")
    Stage.FAILED -> one.trouble ?: "It didn't work."
    Stage.DONE -> one.trouble ?: "Saved, ${listOf(one.label, size(one.held)).filter { it.isNotEmpty() }.joinToString(", ")}"
  }
  Column(
    Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Remove", onLongClick = onRemove, onClick = onOpen).padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.s),
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Row(Modifier.fillMaxWidth().heightIn(min = Size.touch), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f).padding(end = Space.s)) {
        Text(remember(one.name) { Names.of(one.name).label }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(said, style = Type.caption, color = if (one.stage == Stage.FAILED) colours.error else colours.muted)
      }
      when (one.stage) {
        Stage.PAUSED -> Tap(Glyphs.Download, "Resume") { App.app.downloads.goOn(one.id) }
        Stage.FAILED -> Tap(Glyphs.Replay, "Try again") { App.app.downloads.goOn(one.id) }
        Stage.DONE -> Tap(Glyphs.Play, "Play", onClick = onOpen)
        Stage.WAITING -> if (waits) Tap(Glyphs.Download, "Download now anyway") { App.app.downloads.goAnyway(one.id) } else Tap(Glyphs.Pause, "Pause") { App.app.downloads.pause(one.id) }
        else -> Tap(Glyphs.Pause, "Pause") { App.app.downloads.pause(one.id) }
      }
      Tap(Glyphs.Close, if (one.stage == Stage.DONE) "Clear from the list" else "Stop", tint = colours.muted, onClick = onRemove)
    }
    if (going || one.stage == Stage.PAUSED) Progress(part, Modifier.padding(end = Space.m))
  }
}

private fun left(now: Downloads.Now): String? {
  if (now.speed < 1000 || now.size <= now.held) return null
  val seconds = (now.size - now.held) / now.speed
  return if (seconds < 60) "less than a minute" else if (seconds < 5400) "${seconds / 60 + 1} min left" else "${seconds / 3600 + 1} h left"
}
