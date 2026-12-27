package com.mira.player.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.Tongue
import com.mira.player.data.Codec
import com.mira.player.data.Names
import com.mira.player.data.Offering
import com.mira.player.data.Pages
import com.mira.player.data.Rendition
import com.mira.player.data.Video
import com.mira.player.loading.Download
import com.mira.player.loading.Downloads
import com.mira.player.loading.Stage
import com.mira.player.said
import com.mira.player.tr
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun about(bytes: Long) = if (bytes > 0) tr("about {0}", size(bytes)) else ""

/** The best that a phone's screen can show. More only takes longer. */
private fun usual(pictures: List<Rendition>): Rendition? = pictures.firstOrNull { it.height in 1..1080 } ?: pictures.firstOrNull()

private fun usual(sounds: List<Rendition>, own: String): List<Rendition> =
  listOfNotNull(sounds.firstOrNull { it.language?.substringBefore('-') == own } ?: sounds.firstOrNull { it.standard } ?: sounds.firstOrNull())

/** What of a link one wants to have: which quality, which languages, which subtitles. */
@Composable
internal fun ChoosePage(offering: Offering, onBack: () -> Unit, onLoad: (String, Rendition?, List<Rendition>, List<Rendition>, String?, Boolean) -> Unit) {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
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

  /** Of a file, which has everything in it otherwise. */
  var alone by remember { mutableStateOf(false) }
  val metered by App.app.downloads.metered.collectAsStateWithLifecycle()
  var asking by remember { mutableStateOf(false) }

  fun load(anywhere: Boolean) =
    onLoad(name, picture, if (offering.file != null && !alone) emptyList() else chosenSounds, subtitles.filter { it.label !in without }, subtitleLanguage(settings).takeIf { online && key.isNotEmpty() }, anywhere)

  fun take(one: Rendition?) {
    picture = one
    // The same languages as before, in the group that belongs to this quality
    val now = offering.soundsOf(one)
    chosenSounds = now.filter { new -> chosenSounds.any { it.label == new.label } }.ifEmpty { usual(now, own) }
  }

  Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(spacing())) {
      PageTitle(tr("Download"), onBack)
      Grouped {
      Field(name, tr("Name"), Modifier.padding(horizontal = Space.l), label = true) { name = it }

      if (offering.file != null) {
        val file = offering.file
        Heading(tr("Quality"))
        Choice(tr("Original"), listOf(file.extension.uppercase(), size(file.size).takeIf { file.size > 0 }.orEmpty()).filter { it.isNotEmpty() }.joinToString(", "), !alone) { alone = false }
        if (offering.sounds.isNotEmpty()) Choice(tr("Only the sound"), tr("Goes into your music"), alone) { alone = true }
        Note(if (file.sound) tr("This is only sound. It goes into your music.") else tr("This link is a single file, so there is one quality. All its sound and subtitles come along."))
      }
      if (offering.pictures.isNotEmpty()) {
        Heading(tr("Quality"))
        offering.pictures.forEach { one ->
          val detail = listOf(about(offering.size(one, emptyList())), Codec.name(one.codecs).orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
          Choice(one.label, detail, one == picture) { take(one) }
        }
        // Whatever is not in the picture can be had without it
        if (offering.soundsOf(null).any { it.pieces != null }) Choice(tr("Only the sound"), tr("Goes into your music"), picture == null) { take(null) }
      }
      val heard = sounds.filter { picture != null || it.pieces != null }
      if (heard.size > 1 || heard.isNotEmpty() && picture != null) {
        Heading(tr("Sound"))
        heard.forEach { one ->
          OnOff(one.label, on = one in chosenSounds) { on -> chosenSounds = if (on) chosenSounds + one else (chosenSounds - one).ifEmpty { chosenSounds } }
        }
      }
      if (picture != null || offering.file?.sound == false) {
        Heading(tr("Subtitles"))
        subtitles.forEach { one -> OnOff(one.label, on = one.label !in without) { on -> without = if (on) without - one.label else without + one.label } }
        if (subtitles.isEmpty() && offering.file == null) Note(tr("This stream has none of its own."))
        OnOff(tr("From OpenSubtitles.com"), if (key.isEmpty()) tr("Needs a free key, once") else tr("In {0}, looked up by the name above", languageName(subtitleLanguage(settings))), online && key.isNotEmpty()) { on ->
          if (key.isEmpty()) writing = true
          online = on
        }
      }
      }
    }
    val bytes = offering.size(picture, chosenSounds)
    Box(Modifier.aboveTheEdge().padding(horizontal = Space.l, vertical = Space.m)) {
      Solid(if (bytes > 0) tr("Download, {0}", if (offering.file != null) size(bytes) else about(bytes)) else tr("Download"), Modifier.fillMaxWidth(), Glyphs.Download, enabled = name.isNotBlank(), plays = true) {
        if (metered && !settings.loadAnywhere) asking = true else load(false)
      }
    }
  }
  if (asking) {
    val bytes = offering.size(picture, chosenSounds)
    Question(tr("You aren't on Wi-Fi"), { asking = false }, tr("Wait for Wi-Fi"), {
      asking = false
      load(false)
    }, tr("Cancel")) {
      Text(if (bytes > 0) tr("This download uses about {0} of your mobile data.", size(bytes)) else tr("This download uses your mobile data, and nobody knows how much."))
      Quiet(tr("Download now anyway")) {
        asking = false
        load(true)
      }
    }
  }
  if (writing) Question("OpenSubtitles.com", { writing = false }, tr("Close"), { writing = false }) { SubtitleKey { writing = false } }
}

/** Asks what of the video one wants, and for what Android needs to be asked before it can begin. */
@Composable
internal fun ChooseAndLoad(offering: Offering, onBack: () -> Unit, onDone: () -> Unit) {
  val context = LocalContext.current
  // Without it, downloads go on, but nobody sees how far they are
  val tell = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onDone() }
  ChoosePage(offering, onBack) { name, picture, sounds, subtitles, online, anywhere ->
    App.app.downloads.add(offering, name, picture, sounds, subtitles, online, anywhere)
    fun without(permission: String) = context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED
    when {
      Build.VERSION.SDK_INT >= 33 && without(Manifest.permission.POST_NOTIFICATIONS) -> tell.launch(Manifest.permission.POST_NOTIFICATIONS)
      Build.VERSION.SDK_INT < 29 && without(Manifest.permission.WRITE_EXTERNAL_STORAGE) -> tell.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
      else -> onDone()
    }
  }
}

/** From which app a video came, by its sign. Nothing for all other pages. */
@Composable
private fun From(name: String?, modifier: Modifier = Modifier, size: Dp = Size.from) {
  val sign = name?.let(Logos::of) ?: return
  val (ground, ink) = doorOf(name)
  Box(modifier.size(size).background(ground, if (size == Size.from) Radius.mark else Radius.small), contentAlignment = Alignment.Center) { Icon(sign, null, Modifier.size(size * 0.6f), tint = ink) }
}

/** One that is finished, for as long as nobody clears the list. The file may be gone in the meantime. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DoneRow(one: Download, video: Video?, onPage: (() -> Unit)?, onAgain: () -> Unit, onRemove: () -> Unit, onPlay: () -> Unit) {
  val context = LocalContext.current
  var choosing by remember { mutableStateOf(false) }
  val gone by produceState(false, one.saved, video) {
    value = video == null && withContext(Dispatchers.IO) { runCatching { context.contentResolver.openAssetFileDescriptor(Uri.parse(one.saved), "r")!!.close() }.isFailure }
  }
  val day = remember(one.at) { DateFormat.getDateInstance(DateFormat.MEDIUM, Tongue.locale).format(Date(one.at)) }
  val from = one.page?.let(Pages::nameOf)
  val about = listOfNotNull(one.label, size(one.held), from, day).filter { it.isNotEmpty() }.joinToString(", ")
  val open = if (gone) onAgain else onPlay
  Row(
    Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = tr("Options"), onLongClick = { choosing = true }, onClick = open).padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Box(Modifier.width(Size.thumb).aspectRatio(16f / 10f).clip(Radius.art).background(colours.raised), contentAlignment = Alignment.Center) {
      if (video != null) Thumb(video, Modifier.matchParentSize())
      if (video != null && !gone) {
        Box(Modifier.size(Size.sign).background(Over.bar, Radius.play), contentAlignment = Alignment.Center) { Icon(Glyphs.Play, null, Modifier.size(Size.icon), tint = Over.text) }
      } else {
        Icon(if (gone) Glyphs.Download else if (one.sound) Glyphs.Headphones else Glyphs.Movie, null, Modifier.size(Size.icon), tint = colours.muted)
      }
      From(from, Modifier.align(Alignment.BottomStart).padding(Space.s))
    }
    Column(Modifier.weight(1f)) {
      Text(remember(one.name) { Names.of(one.name).label }, style = Type.body.strong, color = if (gone) colours.muted else colours.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text(if (gone) tr("No longer on your phone. Tap to download it again.") else one.trouble ?: tr("Saved, {0}", about), style = Type.caption, color = colours.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Box {
      Tap(Glyphs.Options, tr("Options"), tint = colours.muted) { choosing = true }
      Menu(choosing, { choosing = false }) {
        @Composable
        fun line(text: String, icon: ImageVector, does: () -> Unit) = MenuRow(text, icon) {
          choosing = false
          does()
        }
        if (!gone) {
          line(tr("Play"), Glyphs.Play, onPlay)
          line(tr("Share"), Glyphs.Share) {
            val send = Intent(Intent.ACTION_SEND).setType(if (one.sound) "audio/*" else "video/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(one.saved)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(Intent.createChooser(send, null)) }
          }
        }
        if (onPage != null) line(tr("Open the page"), Glyphs.Link, onPage)
        if (onPage == null || gone) line(tr("Download again"), Glyphs.Download, onAgain)
        line(tr("Clear or delete"), Glyphs.Delete, onRemove)
      }
    }
  }
}

/** One that is going on, waits, or didn't work. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GoingRow(one: Download, now: Downloads.Now?, onOpen: () -> Unit, onRemove: () -> Unit) {
  val here = now
  // Read, so that the row changes with the network
  val metered by App.app.downloads.metered.collectAsStateWithLifecycle()
  val waits = one.stage == Stage.WAITING && metered && !App.app.downloads.mayLoad(one)
  val part = here?.part ?: one.part
  val going = one.stage == Stage.WAITING || one.stage == Stage.LOADING || one.stage == Stage.JOINING
  val held = here?.held ?: one.held
  val amount = if (one.size > 0) tr(if (one.single) said("{0} of {1}") else said("{0} of about {1}"), size(held), size(maxOf(one.size, held))) else size(held)
  val said = when (one.stage) {
    Stage.WAITING -> if (waits) tr("Waits for Wi-Fi") else tr("Waiting")
    Stage.LOADING -> if (here == null) tr("Starting") else listOfNotNull(amount, "${size(here.speed)}/s", left(here)).joinToString(", ")
    Stage.JOINING -> tr("Joining video and sound")
    Stage.PAUSED -> listOfNotNull(tr("Paused"), one.trouble, amount.takeIf { held > 0 }).joinToString(". ")
    Stage.FAILED -> one.trouble ?: tr("It didn't work.")
    Stage.DONE -> ""
  }
  Row(
    Modifier.padding(horizontal = Space.l).padding(bottom = Space.s).fillMaxWidth().clip(Radius.control).background(colours.raised)
      .combinedClickable(onLongClickLabel = tr("Remove"), onLongClick = onRemove, onClick = onOpen).padding(start = Space.m, end = Space.s, top = Space.m, bottom = Space.m),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    val from = one.page?.let(Pages::nameOf)?.takeIf { Logos.of(it) != null }
    if (from != null) From(from, size = Size.sign) else Sign(if (one.sound) Glyphs.Music else Glyphs.Download, Hue.BLUE)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(remember(one.name) { Names.of(one.name).label }, style = Type.body.strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (going || one.stage == Stage.PAUSED) Progress(part)
      Text(said, style = Type.caption, color = if (one.stage == Stage.FAILED) colours.error else colours.muted)
    }
    when (one.stage) {
      Stage.PAUSED -> Round(Glyphs.Download, tr("Resume")) { App.app.downloads.goOn(one.id) }
      Stage.FAILED -> Round(Glyphs.Replay, tr("Try again")) { App.app.downloads.goOn(one.id) }
      Stage.WAITING -> if (waits) Round(Glyphs.Download, tr("Download now anyway")) { App.app.downloads.goAnyway(one.id) } else Round(Glyphs.Pause, tr("Pause")) { App.app.downloads.pause(one.id) }
      else -> Round(Glyphs.Pause, tr("Pause")) { App.app.downloads.pause(one.id) }
    }
    Tap(Glyphs.Close, tr("Stop"), tint = colours.muted, onClick = onRemove)
  }
}

private fun left(now: Downloads.Now): String? {
  if (now.speed < 1000 || now.size <= now.held) return null
  val seconds = (now.size - now.held) / now.speed
  return if (seconds < 60) tr("less than a minute") else if (seconds < 5400) tr("{0} min left", seconds / 60 + 1) else tr("{0} h left", seconds / 3600 + 1)
}
