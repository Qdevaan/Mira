package com.mira.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.data.Seen
import com.mira.player.data.Show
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

/** Large letters need the room that the time would take. */
@Composable
private fun roomForTimes(): Boolean = LocalDensity.current.fontScale < 1.3f

private fun about(video: Video, seen: Seen?, playing: Boolean, upNext: Boolean): String = when {
  playing -> tr("Playing")
  seen?.begun == true -> left(seen.durationMs - seen.positionMs)
  seen?.done == true -> tr("Watched")
  upNext -> tr("Up next")
  video.size > 0 -> size(video.size)
  else -> ""
}

/** A video in any list. The time stands at the right, one below the other. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(video: Video, seen: Seen?, title: String = video.title, upNext: Boolean = false, onHold: (() -> Unit)?, onPlay: () -> Unit) {
  val now = playing()?.address == video.address
  val room = roomForTimes()
  val duration = video.durationMs.takeIf { it > 0 } ?: seen?.durationMs ?: 0
  Row(
    Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = tr("Options").takeIf { onHold != null }, onLongClick = onHold, onClick = onPlay)
      .padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Column(Modifier.width(Size.thumb), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Thumb(video, Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).clip(Radius.art))
      if (seen?.begun == true) Progress(seen.part)
    }
    Column(Modifier.weight(1f)) {
      Text(
        title, style = if (now || upNext) Type.body.strong else Type.body, color = if (now || upNext) colours.accent else colours.text,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
      )
      val about = about(video, seen, now, upNext)
      val whole = if (room || duration == 0L) about else listOf(clock(duration), about).filter { it.isNotEmpty() }.joinToString(", ")
      if (whole.isNotEmpty()) Text(whole, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (room && duration > 0) Text(clock(duration), style = Type.label, color = colours.muted)
  }
}

/** On a shelf that goes sideways. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: Video, seen: Seen?, title: String = video.title, detail: String? = null, width: Dp = Size.card, onHold: (() -> Unit)? = null, onPlay: () -> Unit) {
  val now = playing()?.address == video.address
  Column(
    Modifier.width(width).combinedClickable(onLongClickLabel = tr("Options").takeIf { onHold != null }, onLongClick = onHold, onClick = onPlay),
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Thumb(video, Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE).clip(Radius.art))
    if (seen?.begun == true) Progress(seen.part)
    Text(title, Modifier.padding(top = Space.xs), style = Type.label.strong, color = if (now) colours.accent else colours.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(detail ?: about(video, seen, now, false), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
fun ShowCard(show: Show, next: Video, onOpen: () -> Unit) =
  VideoCard(next, null, show.title, tr("{0}, next is {1}", episodes(show.episodes.size), next.tidy.inside), onPlay = onOpen)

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
        Thumb(video, Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE), large = true)
        if (seen != null) Progress(seen.part)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.l)) {
        words(Modifier)
        PlayButton(Glyphs.Play, tr("Continue"), onClick = onPlay)
      }
    }
    return
  }
  Column(Modifier.fillMaxWidth().then(press)) {
    Box {
      Column {
        Thumb(video, Modifier.fillMaxWidth().aspectRatio(WIDE_PICTURE), large = true)
        if (seen != null) Progress(seen.part)
      }
      // Half on the picture, half below
      PlayButton(Glyphs.Play, tr("Continue"), Modifier.align(Alignment.BottomEnd).padding(end = Space.l).offset(y = Size.play / 2), onClick = onPlay)
    }
    words(Modifier.fillMaxWidth().padding(start = Space.l, top = Space.l, end = Size.play + Space.xxl))
  }
}

/** A folder, a collection, or a PC. */
@Composable
fun PlaceRow(name: String, count: Int? = null, first: Video? = null, icon: ImageVector = Glyphs.Folder, onOpen: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    if (first != null) {
      Thumb(first, Modifier.width(Size.thumbSmall).aspectRatio(WIDE_PICTURE).clip(Radius.art))
    } else {
      Box(Modifier.size(Size.touch), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.icon), tint = colours.muted) }
    }
    Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (count != null) Text(videos(count), style = Type.label, color = colours.muted)
  }
}

