package com.mira.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mira.player.data.CleanUp
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.player.OneOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Kind(val text: String) { WATCHED("Watched"), COPIES("Twice"), LARGE("Large") }

/** What takes up room and may not be needed. Only what one picks goes. */
@Composable
fun CleanUpPage(videos: List<Video>, seen: Map<String, Seen>, padding: PaddingValues, onBack: () -> Unit) {
  val context = LocalContext.current
  var kind by rememberSaveable { mutableStateOf(Kind.WATCHED) }
  var picked by remember { mutableStateOf(emptySet<String>()) }
  val copies by produceState<List<List<Video>>?>(null, videos) {
    value = withContext(Dispatchers.IO) { CleanUp.copies(videos) { video -> CleanUp.fingerprint(video.size) { context.contentResolver.openInputStream(video.uri) } } }
  }
  val shown = remember(kind, videos, seen, copies) {
    when (kind) {
      Kind.WATCHED -> CleanUp.watched(videos, seen)
      Kind.LARGE -> CleanUp.large(videos)
      Kind.COPIES -> copies.orEmpty().flatten()
    }
  }
  val going = videos.filter { it.address in picked }
  val delete = rememberDelete { gone -> if (gone) picked = emptySet() }

  Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(2.dp)) {
      item("title") { PageTitle("Clean up", onBack) }
      item("kinds") { OneOf(Kind.entries.map { it to it.text }, kind, Modifier.padding(vertical = 8.dp)) { kind = it } }
      if (shown.isEmpty()) {
        item("nothing") {
          Nothing(
            when (kind) {
              Kind.WATCHED -> "There is nothing here that you have finished."
              Kind.COPIES -> if (copies == null) "Comparing your videos" else "No video is on your phone twice."
              Kind.LARGE -> "No video is larger than 1 GB."
            },
          )
        }
      } else if (kind == Kind.COPIES) {
        item("pick") { TextButton({ picked = copies.orEmpty().flatMap { it.drop(1) }.map { it.address }.toSet() }) { Text("Pick all but one of each") } }
      }
      items(shown, { it.address }) { video ->
        Row(
          Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .toggleable(video.address in picked, role = Role.Checkbox) { on -> picked = if (on) picked + video.address else picked - video.address }
            .padding(6.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Thumb(video, Modifier.width(92.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
          Column(Modifier.weight(1f)) {
            Text(video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${size(video.size)}, in ${video.folder}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Checkbox(video.address in picked, null, Modifier.padding(end = 8.dp))
        }
      }
      // Room for the button
      item("end") { Box(Modifier.height(72.dp)) }
    }
    if (going.isNotEmpty()) {
      // Every copy of the same one may be picked by hand. That is worth a word
      val all = kind == Kind.COPIES && copies.orEmpty().any { same -> same.all { it.address in picked } }
      Column(Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding()), horizontalAlignment = Alignment.CenterHorizontally) {
        Button({ delete(going) }, Modifier.height(54.dp)) {
          Text("Delete ${videos(going.size)}, ${size(going.sumOf { it.size })}" + if (all) " (every copy)" else "")
        }
      }
    }
  }
}
