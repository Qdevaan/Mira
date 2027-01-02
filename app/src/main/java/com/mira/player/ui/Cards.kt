package com.mira.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.tr
import kotlinx.coroutines.flow.MutableStateFlow

private const val WIDE_PICTURE = 16f / 9f
private const val FOLDER_PICTURE = 4f / 3f
private val NOTHING = MutableStateFlow<Video?>(null)

/** The video that plays right now, in the small window or as sound only. Never starts the engine only to ask. */
@Composable
fun playing(): Video? {
  val player by App.app.running.collectAsStateWithLifecycle()
  val video by (player?.video ?: NOTHING).collectAsStateWithLifecycle()
  return video?.takeIf { !it.hidden }
}

/** Its address, asked for once for the whole page and not by each of its cards. */
internal val LocalPlaying = compositionLocalOf<String?> { null }

/** Which videos are chosen, where one can choose several. Null while one doesn't. */
@Immutable
class Chosen(val keys: Set<String>, val turn: (Video) -> Unit)

internal val LocalChosen = compositionLocalOf<Chosen?> { null }

private fun about(video: Video, seen: Seen?, playing: Boolean, upNext: Boolean): String = when {
  playing -> tr("Playing")
  seen?.begun == true -> left(seen.durationMs - seen.positionMs)
  seen?.done == true -> tr("Watched")
  upNext -> tr("Up next")
  video.size > 0 -> size(video.size)
  else -> ""
}

/** How long is left, in as few letters as a picture has room for. */
private fun rest(seen: Seen?): String = if (seen?.begun == true) brief(seen.durationMs - seen.positionMs) else ""

/** Gets smaller when it is chosen, and carries a mark that says whether it is. */
@Composable
private fun Modifier.chosen(video: Video): Modifier {
  val chosen = LocalChosen.current ?: return this
  val on = video.key in chosen.keys
  return this.semantics { selected = on }.graphicsLayer {
    scaleX = if (on) SHRUNK else 1f
    scaleY = scaleX
  }
}

@Composable
internal fun BoxScope.ChosenMark(video: Video) {
  val chosen = LocalChosen.current ?: return
  val on = video.key in chosen.keys
  val palette = colours
  Box(
    Modifier.align(Alignment.TopEnd).padding(Space.s).size(Size.tick).drawBehind {
      if (on) return@drawBehind drawCircle(palette.accent)
      drawCircle(Over.button)
      drawCircle(Over.text, size.minDimension / 2 - Size.ring.toPx() / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(Size.ring.toPx()))
    },
    contentAlignment = Alignment.Center,
  ) { if (on) Icon(Glyphs.Check, null, Modifier.size(Size.inButton), tint = palette.onAccent) }
}

/** What a tap and a long press do: choose, while one chooses, and open otherwise. */
@Composable
private fun Modifier.opens(video: Video, row: Boolean, onHold: (() -> Unit)?, onPlay: () -> Unit): Modifier {
  val chosen = LocalChosen.current
  val tap = if (chosen != null) ({ chosen.turn(video) }) else onPlay
  val hold = if (chosen != null) null else onHold
  val label = tr("Options").takeIf { hold != null }
  return if (row) inRow(holdLabel = label, onHold = hold, onClick = tap) else gives(holdLabel = label, onHold = hold, onClick = tap)
}

/** A video in any list. [detail] is for those of which there is nothing else to say. */
@Composable
fun VideoRow(video: Video, seen: Seen?, title: String = video.title, upNext: Boolean = false, detail: String = "", onHold: (() -> Unit)?, onPlay: () -> Unit) {
  val now = LocalPlaying.current == video.address
  Row(
    Modifier.fillMaxWidth().opens(video, true, onHold, onPlay).padding(start = Space.l, end = if (onHold != null) Space.xs else Space.l, top = Space.s, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Box(Modifier.width(Size.thumb).aspectRatio(WIDE_PICTURE).chosen(video)) {
      Still(video, Modifier.fillMaxSize(), seen, corner = Corner.small, marks = Marks.ALL)
      ChosenMark(video)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(title, style = if (now || upNext) Type.body.strong else Type.body, color = if (now) colours.word else colours.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
      val about = about(video, seen, now, upNext).ifEmpty { detail }
      if (about.isNotEmpty()) Text(about, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onHold != null && LocalChosen.current == null) Tap(Glyphs.Options, tr("Options"), tint = colours.muted, onClick = onHold)
  }
}

/** In a wall of cards, or on a shelf that goes sideways. [detail] is what stands below its name. */
@Composable
fun VideoCard(video: Video, seen: Seen?, modifier: Modifier = Modifier, detail: String = "", onHold: (() -> Unit)? = null, onPlay: () -> Unit) {
  val now = LocalPlaying.current == video.address
  Column(modifier.opens(video, false, onHold, onPlay)) {
    Box(Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).chosen(video)) {
      Still(video, Modifier.fillMaxSize(), seen, marks = Marks.ALL, words = rest(seen))
      ChosenMark(video)
    }
    Text(video.title, Modifier.padding(top = Space.s), style = if (now) Type.label.strong else Type.label, color = if (now) colours.word else colours.text, maxLines = linesOfNames(), overflow = TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(if (now) tr("Playing") else detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** One of a wall: only the picture, edge to edge. Its name is read out, because those of a camera say nothing. */
@Composable
fun WallCell(video: Video, seen: Seen?, modifier: Modifier = Modifier, large: Boolean = false, onHold: () -> Unit, onPlay: () -> Unit) {
  val name = video.title
  Box(modifier.opens(video, false, onHold, onPlay).semantics { contentDescription = name }.chosen(video)) {
    val chosen = LocalChosen.current?.let { video.key in it.keys } == true
    Still(video, Modifier.fillMaxSize(), seen, if (large) Cut.TALL else Cut.SMALL, if (chosen) Corner.art else Dp.Hairline, Marks.TIME, rest(seen))
    ChosenMark(video)
  }
}

/** In large letters, one line below a picture is too short for most names. */
@Composable
private fun linesOfNames(): Int = if (LocalDensity.current.fontScale >= 1.3f) 2 else 1

private const val SHRUNK = 0.88f

/** What is in a folder, a collection or a PC: its first picture, with two more behind it, as if they lay on each other. [menu] stands in the same box as its button. */
@Composable
fun FolderTile(name: String, detail: String, videos: List<Video>, modifier: Modifier = Modifier, icon: ImageVector = Glyphs.Folder, menu: (@Composable BoxScope.(Boolean, () -> Unit) -> Unit)? = null, onOpen: () -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  val palette = colours
  Column(modifier.gives(holdLabel = tr("Options").takeIf { menu != null }, onHold = { choosing = true }.takeIf { menu != null }, onClick = onOpen)) {
    Box {
      // The ones behind are only edges, in the colours of their own pictures
      videos.getOrNull(2)?.let { Still(it, Modifier.fillMaxWidth().padding(horizontal = Space.xl).height(Size.track).graphicsLayer { alpha = 0.45f }, corner = Corner.small) }
      videos.getOrNull(1)?.let { Still(it, Modifier.fillMaxWidth().padding(start = Space.m, end = Space.m, top = Space.xs * 1.5f).height(Size.track).graphicsLayer { alpha = 0.75f }, corner = Corner.small) }
      Box(Modifier.fillMaxWidth().padding(top = Space.m).aspectRatio(FOLDER_PICTURE)) {
        // So that the ones behind don't shine through its round corners
        val first = videos.firstOrNull()
        if (first != null) Still(first, Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize().drawBehind { drawRoundRect(palette.high, cornerRadius = CornerRadius(Corner.art.toPx())) }, contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.iconLarge), tint = palette.muted) }
        menu?.invoke(this, choosing) { choosing = false }
      }
    }
    Text(name, Modifier.padding(top = Space.s), style = Type.label, maxLines = linesOfNames(), overflow = TextOverflow.Ellipsis)
    Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** A folder by its first picture, in a list. */
@Composable
internal fun FolderStill(video: Video) = Still(video, Modifier.size(Size.square), corner = Corner.small)

/** The sign of a folder, by what it is for. */
fun signOf(key: String): ImageVector {
  val name = key.lowercase()
  return when {
    "whatsapp" in name -> Logos.of("WhatsApp") ?: Glyphs.Chat
    "telegram" in name -> Logos.of("Telegram") ?: Glyphs.Chat
    "messenger" in name || "signal" in name -> Glyphs.Messages
    "screen" in name -> Glyphs.Screen
    "instagram" in name -> Logos.of("Instagram") ?: Glyphs.Poster
    "facebook" in name -> Logos.of("Facebook") ?: Glyphs.Poster
    "bluetooth" in name || "share" in name -> Glyphs.Share
    "camera" in name || name.startsWith("dcim") -> Glyphs.Camcorder
    else -> Glyphs.Folder
  }
}

/** A folder on a PC, or the PC itself, one below the other. */
@Composable
fun PlaceRow(name: String, icon: ImageVector = Glyphs.Folder, onOpen: () -> Unit) = Goes(name, icon = icon, onClick = onOpen)
