package com.mira.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.data.Poster
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.Video
import com.mira.player.tr
import kotlinx.coroutines.flow.MutableStateFlow

private const val WIDE_PICTURE = 16f / 9f
private val NOTHING = MutableStateFlow<Video?>(null)

/** The video that plays right now, in the small window or as sound only. Never starts the engine only to ask. */
@Composable
fun playing(): Video? {
  val player by App.app.running.collectAsState()
  val video by (player?.video ?: NOTHING).collectAsState()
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

/** How long it is, on its picture. */
@Composable
private fun BoxScope.Length(video: Video, seen: Seen?) {
  val duration = video.durationMs.takeIf { it > 0 } ?: seen?.durationMs ?: 0
  if (duration <= 0) return
  Text(
    clock(duration), Modifier.align(Alignment.BottomEnd).padding(Space.xs).background(Over.bar, Radius.mark).padding(horizontal = Space.xs + Space.xs / 2),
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
    Column(Modifier.width(Size.thumb), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Box(Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).clip(Radius.art)) {
        Thumb(video, Modifier.matchParentSize())
        Length(video, seen)
      }
      if (seen?.begun == true) Progress(seen.part)
    }
    Column(Modifier.weight(1f)) {
      Text(
        title, style = if (now || upNext) Type.body.strong else Type.body, color = if (now || upNext) colours.accent else colours.text,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
      )
      val about = about(video, seen, now, upNext)
      if (about.isNotEmpty()) Text(about, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onHold != null) Tap(Glyphs.Options, tr("Options"), tint = colours.muted, onClick = onHold)
  }
}

/** On a shelf that goes sideways. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: Video, seen: Seen?, modifier: Modifier = Modifier, title: String = video.title, width: Dp = Size.card, upNext: Boolean = false, onHold: (() -> Unit)? = null, onPlay: () -> Unit) {
  val now = playing()?.address == video.address
  Column(
    modifier.width(width).combinedClickable(onLongClickLabel = tr("Options").takeIf { onHold != null }, onLongClick = onHold, onClick = onPlay),
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Box(Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).clip(Radius.art)) {
      Thumb(video, Modifier.matchParentSize())
      Length(video, seen)
    }
    if (seen?.begun == true) Progress(seen.part)
    Text(title, Modifier.padding(top = Space.xs), style = Type.label.strong, color = if (now || upNext) colours.accent else colours.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(about(video, seen, now, upNext), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/**
 * One row of a mosaic: each picture as wide or as tall as its video is, and all of them equally high. A last row that isn't full
 * stays as high as the others, up to [target]. Without [named], the names are only read out.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MosaicRow(row: List<Video>, target: Float, seen: Map<String, Seen>, named: Boolean, onHold: (Video) -> Unit, onPlay: (Video) -> Unit) {
  val now = playing()?.address
  val gap = if (named) Space.s else Size.seam
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(bottom = if (named) Space.m else gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
    row.forEach { video ->
      val shape = shapeOf(video)
      Column(
        Modifier.weight(shape).combinedClickable(onLongClickLabel = tr("Options"), onLongClick = { onHold(video) }) { onPlay(video) }
          .then(if (named) Modifier else Modifier.semantics { contentDescription = video.title }),
      ) {
        Box(Modifier.fillMaxWidth().aspectRatio(shape).clip(if (named) Radius.art else Radius.mark)) {
          Thumb(video, Modifier.matchParentSize())
          Length(video, seen[video.key])
        }
        if (named) {
          Text(video.title, Modifier.padding(top = Space.s), style = Type.label.strong, color = if (video.address == now) colours.accent else colours.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(about(video, seen[video.key], video.address == now, false), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
    val rest = target - row.sumOf { shapeOf(it).toDouble() }.toFloat()
    if (rest > 0.1f) Spacer(Modifier.weight(rest))
  }
}

/** A show with its episodes in a row, beginning at the one to watch next. */
@Composable
fun ShowStrip(show: Show, poster: Poster?, seen: Map<String, Seen>, onOpen: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video) -> Unit) {
  val next = Shows.upNext(show, seen)
  val state = rememberLazyListState(show.episodes.indexOfFirst { it.address == next.address }.coerceAtLeast(0))
  val lean = rememberLean(state)
  Column(Modifier.fillMaxWidth().padding(top = Space.m)) {
    Row(
      Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = Size.touch).padding(horizontal = Space.l, vertical = Space.s),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      if (poster != null) PosterPicture(poster, next, Modifier.width(Size.play))
      Column(Modifier.weight(1f)) {
        Text(show.title, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(tr("{0}, next is {1}", episodes(show.episodes.size), next.tidy.inside), style = Type.label, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Icon(Glyphs.Chevron, null, Modifier.size(Size.icon), tint = colours.muted)
    }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      items(show.episodes, { it.address }) { video ->
        VideoCard(video, seen[video.key], Modifier.leans(lean), tr("Episode {0}", video.tidy.episode), Size.episode, video.address == next.address, { onHold(video) }) { onPlay(video) }
      }
    }
  }
}

/** What one was watching last, as large as the screen is wide. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Hero(video: Video, seen: Seen?, wide: Boolean, onHold: () -> Unit, onPlay: () -> Unit) {
  val live = playing()?.address == video.address
  val press = Modifier.combinedClickable(onLongClickLabel = tr("Options"), onLongClick = onHold, onClick = onPlay)
  val words: @Composable (Modifier) -> Unit = { modifier ->
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      val tidy = video.tidy
      Text(if (tidy.isEpisode && tidy.title.isNotEmpty()) tidy.title else video.title, style = Type.display, maxLines = 2, overflow = TextOverflow.Ellipsis)
      val rest = if (live) tr("Playing") else seen?.let { left(it.durationMs - it.positionMs) }.orEmpty()
      Text(listOf(if (tidy.isEpisode && tidy.title.isNotEmpty()) tidy.number else "", rest).filter { it.isNotEmpty() }.joinToString(", "), style = Type.label, color = colours.muted)
    }
  }
  // There is no picture of what is on the internet, and an empty one says nothing
  if (video.address.startsWith("http")) {
    Column(Modifier.fillMaxWidth().then(press).padding(horizontal = Space.l, vertical = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.l)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        words(Modifier.weight(1f))
        PlayButton(Glyphs.Play, tr("Continue"), onClick = onPlay)
      }
      if (seen != null) Progress(seen.part)
    }
    return
  }
  if (wide) {
    Row(Modifier.fillMaxWidth().then(press).padding(Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
      Column(Modifier.weight(1f)) {
        Thumb(video, Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).clip(Radius.control), large = true)
        if (seen != null) Progress(seen.part, Modifier.padding(top = Space.s))
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.l)) {
        words(Modifier)
        PlayButton(Glyphs.Play, tr("Continue"), onClick = onPlay)
      }
    }
    return
  }
  Column(Modifier.fillMaxWidth().then(press).padding(horizontal = Space.l)) {
    Box {
      Thumb(video, Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).clip(Radius.control), large = true)
      // Half on the picture, half below
      PlayButton(Glyphs.Play, tr("Continue"), Modifier.align(Alignment.BottomEnd).padding(end = Space.l).offset(y = Size.play / 2), onClick = onPlay)
    }
    words(Modifier.fillMaxWidth().padding(top = Space.l, end = Size.play + Space.xl))
    if (seen != null) Progress(seen.part, Modifier.padding(top = Space.m))
  }
}

/** What is in a folder, a collection or a PC, by up to three of its pictures. [menu] stands in the same box as its button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderTile(name: String, detail: String, videos: List<Video>, modifier: Modifier = Modifier, icon: ImageVector = Glyphs.Folder, menu: (@Composable BoxScope.(Boolean, () -> Unit) -> Unit)? = null, onOpen: () -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Column(modifier.combinedClickable(onLongClickLabel = tr("Options").takeIf { menu != null }, onLongClick = { choosing = true }.takeIf { menu != null }, onClick = onOpen)) {
    Row(Modifier.fillMaxWidth().aspectRatio(COLLAGE).clip(Radius.art).background(colours.high), horizontalArrangement = Arrangement.spacedBy(Size.seam)) {
      if (videos.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.iconLarge), tint = colours.muted) }
      videos.firstOrNull()?.let { Thumb(it, Modifier.weight(2f).fillMaxHeight()) }
      if (videos.size > 1) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Size.seam)) { videos.subList(1, minOf(3, videos.size)).forEach { Thumb(it, Modifier.fillMaxWidth().weight(1f)) } }
      }
    }
    Row(Modifier.fillMaxWidth().padding(top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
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

private const val COLLAGE = 1.5f

/** A folder on a PC, one below the other. */
@Composable
fun PlaceRow(name: String, icon: ImageVector = Glyphs.Folder, onOpen: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Box(Modifier.size(Size.touch), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.icon), tint = colours.muted) }
    Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
