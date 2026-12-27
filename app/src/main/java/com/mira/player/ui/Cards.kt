package com.mira.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Poster
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.Video
import com.mira.player.tr
import kotlinx.coroutines.flow.MutableStateFlow

private const val WIDE_PICTURE = 16f / 9f

/** Of the cards on the pages. A little of both sides is lost, and the middle, where people are, is larger. */
private const val CARD_PICTURE = 4f / 3f
private val NOTHING = MutableStateFlow<Video?>(null)

/** The video that plays right now, in the small window or as sound only. Never starts the engine only to ask. */
@Composable
fun playing(): Video? {
  val player by App.app.running.collectAsStateWithLifecycle()
  val video by (player?.video ?: NOTHING).collectAsStateWithLifecycle()
  return video?.takeIf { !it.hidden }
}

private fun about(video: Video, seen: Seen?, playing: Boolean, upNext: Boolean): String = when {
  playing -> tr("Playing")
  seen?.begun == true -> left(seen.durationMs - seen.positionMs)
  seen?.done == true -> tr("Watched")
  upNext -> tr("Up next")
  video.size > 0 -> size(video.size)
  else -> ""
}

/** On a picture: how long the video is, or how far one has come. */
@Composable
private fun BoxScope.Mark(video: Video, seen: Seen?) {
  if (seen?.begun == true) {
    Progress(seen.part, Modifier.align(Alignment.BottomCenter).padding(Space.s + Space.xs / 2), Over.bar)
    return
  }
  val duration = video.durationMs.takeIf { it > 0 } ?: seen?.durationMs ?: 0
  if (duration <= 0) return
  Text(
    clock(duration), Modifier.align(Alignment.BottomEnd).padding(Space.s).background(Over.bar, Radius.mark).padding(horizontal = Space.xs + Space.xs / 2),
    style = Type.caption.strong.atMost(1.3f), color = Over.text,
  )
}

/** A video in any list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(video: Video, seen: Seen?, title: String = video.title, upNext: Boolean = false, onHold: (() -> Unit)?, onPlay: () -> Unit) {
  val now = playing()?.address == video.address
  Row(
    Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = tr("Options").takeIf { onHold != null }, onLongClick = onHold, onClick = onPlay)
      .padding(start = Space.l, end = if (onHold != null) Space.xs else Space.l, top = Space.s, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Box(Modifier.width(Size.thumb).aspectRatio(WIDE_PICTURE).clip(Radius.art)) {
      Thumb(video, Modifier.matchParentSize())
      Mark(video, seen)
    }
    Column(Modifier.weight(1f)) {
      Text(title, style = Type.body.strong, color = if (now || upNext) colours.accent else colours.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
      val about = about(video, seen, now, upNext)
      if (about.isNotEmpty()) Text(about, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onHold != null) Tap(Glyphs.Options, tr("Options"), tint = colours.muted, onClick = onHold)
  }
}

/** In a wall of cards, or on a shelf that goes sideways. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: Video, seen: Seen?, modifier: Modifier = Modifier.width(Size.card), title: String = video.title, upNext: Boolean = false, onHold: (() -> Unit)? = null, onPlay: () -> Unit) {
  val now = playing()?.address == video.address
  Column(modifier.presses().clip(Radius.art).combinedClickable(onLongClickLabel = tr("Options").takeIf { onHold != null }, onLongClick = onHold, onClick = onPlay)) {
    Box(Modifier.fillMaxWidth().aspectRatio(CARD_PICTURE).clip(Radius.art)) {
      Thumb(video, Modifier.matchParentSize())
      Mark(video, seen)
    }
    Column(Modifier.padding(start = Space.xs, end = Space.xs, top = Space.s, bottom = Space.xs)) {
      Text(title, style = Type.body.strong, color = if (now || upNext) colours.accent else colours.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(about(video, seen, now, upNext), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/**
 * One row of a mosaic: each picture as wide or as tall as its video is, and all of them equally high. A last row that isn't full
 * stays as high as the others, up to [target]. The names are only read out: those of a camera say nothing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MosaicRow(row: List<Video>, target: Float, seen: Map<String, Seen>, onHold: (Video) -> Unit, onPlay: (Video) -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(bottom = Size.seam), horizontalArrangement = Arrangement.spacedBy(Size.seam)) {
    row.forEach { video ->
      val shape = shapeOf(video)
      Box(
        Modifier.weight(shape).aspectRatio(shape).clip(Radius.small).combinedClickable(onLongClickLabel = tr("Options"), onLongClick = { onHold(video) }) { onPlay(video) }
          .semantics { contentDescription = video.title },
      ) {
        Thumb(video, Modifier.matchParentSize())
        Mark(video, seen[video.key])
      }
    }
    val rest = target - row.sumOf { shapeOf(it).toDouble() }.toFloat()
    if (rest > 0.1f) Spacer(Modifier.weight(rest))
  }
}

/** A show by three of its pictures, and the episode to watch next, which begins with the button. */
@Composable
fun ShowCard(show: Show, poster: Poster?, seen: Map<String, Seen>, modifier: Modifier = Modifier, onOpen: () -> Unit, onPlay: (Video) -> Unit) {
  val next = Shows.upNext(show, seen)
  val from = show.episodes.indexOfFirst { it.address == next.address }.coerceAtLeast(0)
  val three = (show.episodes.drop(from) + show.episodes.take(from)).take(3)
  Column(modifier.fillMaxWidth().clip(Radius.control).background(colours.raised).clickable(role = Role.Button, onClick = onOpen).padding(Space.m)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs + Space.xs / 2)) {
      three.forEachIndexed { n, video ->
        Box(Modifier.weight(1f).aspectRatio(3f / three.size).clip(Radius.art)) {
          if (n == 0 && poster != null) PosterPicture(poster, video, Modifier.matchParentSize()) else Thumb(video, Modifier.matchParentSize())
          if (n == 0 && seen[video.key]?.begun == true) Mark(video, seen[video.key])
        }
      }
    }
    Row(Modifier.fillMaxWidth().padding(top = Space.s, start = Space.xs), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(show.title, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tr("{0}, next is {1}", episodes(show.episodes.size), next.tidy.inside), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Round(Glyphs.Play, if (seen[next.key]?.begun == true) tr("Continue {0}", next.tidy.inside) else tr("Play {0}", next.tidy.inside)) { onPlay(next) }
    }
  }
}

/** Begins a film or goes on with it. How far one has come is the button itself: so much of it is filled. */
@Composable
fun GoOn(text: String, end: String, part: Float, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val far by animateFloatAsState(part.coerceIn(0f, 1f), Motion.settle(), label = "far")
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  Box(
    modifier.presses().height(Size.door).clip(Radius.play).background(colours.high).clickable(role = Role.Button, onClick = onClick)
      .semantics(mergeDescendants = true) { contentDescription = if (end.isEmpty()) text else "$text, $end" },
  ) {
    GoOnWords(text, end, colours.text, Modifier.clearAndSetSemantics { })
    val filled = Modifier.clearAndSetSemantics { }.drawWithContent {
      val wide = size.width * far
      clipRect(left = if (turned) size.width - wide else 0f, right = if (turned) size.width else wide) { this@drawWithContent.drawContent() }
    }.background(colours.accent)
    GoOnWords(text, end, colours.onAccent, filled)
  }
}

@Composable
private fun GoOnWords(text: String, end: String, ink: Color, modifier: Modifier) {
  Row(modifier.fillMaxSize().padding(horizontal = Space.xl), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    Icon(Glyphs.Play, null, Modifier.size(Size.icon), tint = ink)
    Box(Modifier.weight(1f)) { Name(text, ink) }
    if (end.isNotEmpty()) Text(end, color = ink, style = Type.body.strong.atMost(1.3f), maxLines = 1)
  }
}

/** What is in a folder, a collection or a PC, by up to three of its pictures. [menu] stands in the same box as its button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderTile(name: String, detail: String, videos: List<Video>, modifier: Modifier = Modifier, icon: ImageVector = Glyphs.Folder, menu: (@Composable BoxScope.(Boolean, () -> Unit) -> Unit)? = null, onOpen: () -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Column(modifier.presses().clip(Radius.art).combinedClickable(onLongClickLabel = tr("Options").takeIf { menu != null }, onLongClick = { choosing = true }.takeIf { menu != null }, onClick = onOpen)) {
    Row(Modifier.fillMaxWidth().aspectRatio(CARD_PICTURE).clip(Radius.art).background(colours.raised), horizontalArrangement = Arrangement.spacedBy(Size.seam)) {
      if (videos.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.iconLarge), tint = colours.muted) }
      videos.firstOrNull()?.let { Thumb(it, Modifier.weight(2f).fillMaxHeight()) }
      if (videos.size > 1) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Size.seam)) { videos.subList(1, minOf(3, videos.size)).forEach { Thumb(it, Modifier.fillMaxWidth().weight(1f)) } }
      }
    }
    Row(Modifier.fillMaxWidth().padding(start = Space.xs), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f).heightIn(min = Size.touch), verticalArrangement = Arrangement.Center) {
        Text(name, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (menu != null) {
        Box {
          Tap(Glyphs.Options, tr("Where to show “{0}”", name), tint = colours.muted) { choosing = true }
          menu(choosing) { choosing = false }
        }
      }
    }
  }
}

/** A folder of what is personal: a coloured place with a sign, and nothing of what is in it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Square(name: String, detail: String, icon: ImageVector, hue: Hue, modifier: Modifier = Modifier, menu: @Composable BoxScope.(Boolean, () -> Unit) -> Unit = { _, _ -> }, onOpen: () -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Box(
    modifier.presses().aspectRatio(1f).clip(Radius.control).background(hue.deep).combinedClickable(onLongClickLabel = tr("Options"), onLongClick = { choosing = true }, onClick = onOpen).padding(Space.l),
  ) {
    Icon(icon, null, Modifier.align(Alignment.TopEnd).size(Size.emblem), tint = Hue.ink)
    Column(Modifier.align(Alignment.BottomStart)) {
      Text(name, color = Hue.ink, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(detail, color = Hue.ink, style = Type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    menu(choosing) { choosing = false }
  }
}

/** The sign and the colour of a folder, by what it is for. */
fun signOf(key: String): Pair<ImageVector, Hue> {
  val name = key.lowercase()
  return when {
    "whatsapp" in name -> Glyphs.Chat to Hue.GREEN
    "telegram" in name || "messenger" in name || "signal" in name -> Glyphs.Messages to Hue.BLUE
    "screen" in name -> Glyphs.Screen to Hue.VIOLET
    "instagram" in name -> (Logos.of("Instagram") ?: Glyphs.Picture) to Hue.PINK
    "facebook" in name -> (Logos.of("Facebook") ?: Glyphs.Picture) to Hue.BLUE
    "bluetooth" in name || "share" in name -> Glyphs.Share to Hue.TEAL
    "camera" in name || name.startsWith("dcim") -> Glyphs.Films to Hue.ORANGE
    else -> Glyphs.Folder to listOf(Hue.SLATE, Hue.TEAL, Hue.VIOLET, Hue.RED, Hue.PINK)[(name.hashCode() and 0xFFFF) % 5]
  }
}

/** A folder on a PC, or the PC itself, one below the other. */
@Composable
fun PlaceRow(name: String, icon: ImageVector = Glyphs.Folder, onOpen: () -> Unit) = OnItsCard(Modifier.padding(vertical = Space.xs / 2)) { Goes(name, icon = icon, hue = if (icon == Glyphs.Folder) Hue.TEAL else Hue.BLUE, onClick = onOpen) }
