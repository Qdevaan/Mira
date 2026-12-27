package com.mira.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mira.player.data.Folder
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Video

private val CARD = RoundedCornerShape(18.dp)

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
  Text(
    text, modifier.background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
    color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
  )
}

@Composable
private fun Progress(part: Float, modifier: Modifier = Modifier) {
  Box(modifier.fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.35f))) {
    Box(Modifier.fillMaxWidth(part).height(4.dp).background(MaterialTheme.colorScheme.primary))
  }
}

/** The picture with how long it is and how far one got. */
@Composable
fun VideoPicture(video: Video, seen: Seen?, modifier: Modifier = Modifier) {
  Box(modifier.aspectRatio(16f / 9f).clip(CARD)) {
    Thumb(video, Modifier.matchParentSize())
    if (video.durationMs > 0) Label(clock(video.durationMs), Modifier.align(Alignment.BottomEnd).padding(8.dp).padding(bottom = if (seen?.begun == true) 4.dp else 0.dp))
    if (seen?.done == true) {
      Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, "Watched", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onPrimary)
      }
    }
    if (seen?.begun == true) Progress(seen.part, Modifier.align(Alignment.BottomStart))
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: Video, seen: Seen?, title: String = video.title, detail: String? = null, onHold: () -> Unit, onPlay: () -> Unit) {
  Column(Modifier.clip(CARD).combinedClickable(onLongClickLabel = "Options", onLongClick = onHold, onClick = onPlay)) {
    VideoPicture(video, seen, Modifier.fillMaxWidth())
    Text(title, Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(
      detail ?: if (seen?.begun == true) left(seen.durationMs - seen.positionMs) else size(video.size),
      Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
    )
  }
}

/** Large, because it is what one most likely came for. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContinueCard(video: Video, seen: Seen, width: Dp, onHold: () -> Unit, onPlay: () -> Unit) {
  Column(Modifier.width(width).clip(RoundedCornerShape(22.dp)).combinedClickable(onLongClickLabel = "Options", onLongClick = onHold, onClick = onPlay)) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp))) {
      Thumb(video, Modifier.matchParentSize())
      Box(Modifier.align(Alignment.Center).size(52.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(30.dp), tint = Color.White)
      }
      Progress(seen.part, Modifier.align(Alignment.BottomStart))
    }
    Text(video.title, Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(if (seen.begun) left(seen.durationMs - seen.positionMs) else "Watch later", Modifier.padding(start = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
fun ShowCard(show: Show, next: Video, onOpen: () -> Unit) {
  Column(Modifier.width(210.dp).clip(CARD).clickable(onClick = onOpen)) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(CARD)) {
      Thumb(next, Modifier.matchParentSize())
      Label(episodes(show.episodes.size), Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
    Text(show.title, Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text("Up next: ${next.tidy.number.lowercase()}", Modifier.padding(start = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
fun FolderRow(folder: Folder, onOpen: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(CARD).clickable(onClick = onOpen).padding(vertical = 6.dp, horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Thumb(folder.videos.first(), Modifier.width(104.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)))
    Column(Modifier.weight(1f)) {
      Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(videos(folder.videos.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeRow(video: Video, seen: Seen?, upNext: Boolean, onHold: () -> Unit, onPlay: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(CARD).combinedClickable(onLongClickLabel = "Options", onLongClick = onHold, onClick = onPlay)
      .background(if (upNext) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent).padding(8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    VideoPicture(video, seen, Modifier.width(136.dp))
    Column(Modifier.weight(1f)) {
      Text("Episode ${video.tidy.episode}", style = MaterialTheme.typography.titleSmall)
      Text(
        when {
          seen?.begun == true -> left(seen.durationMs - seen.positionMs)
          seen?.done == true -> "Watched"
          upNext -> "Up next"
          else -> size(video.size)
        },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
