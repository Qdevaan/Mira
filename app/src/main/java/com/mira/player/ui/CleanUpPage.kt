package com.mira.player.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import com.mira.player.data.CleanUp
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.said
import com.mira.player.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Kind(private val english: String) {
  WATCHED(said("Watched")), COPIES(said("Duplicates")), LARGE(said("Large"));

  val text: String get() = tr(english)
}

/** What takes up room and may not be needed. Only what one picks goes. */
@Composable
fun CleanUpPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit) {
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

  Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f), contentPadding = spacing()) {
      item("title") { PageTitle(tr("Clean up"), onBack) }
      item("kinds") { OneOf(Kind.entries.map { it to it.text }, kind, Modifier.padding(vertical = Space.s)) { kind = it } }
      if (kind == Kind.COPIES && copies == null) {
        item("comparing") {
          Note(tr("Comparing your videos"))
          RowBones(4)
        }
      } else if (shown.isEmpty()) {
        item("nothing") {
          Middle {
            Instead(
              Glyphs.Check,
              when (kind) {
                Kind.WATCHED -> tr("You haven't finished any videos yet.")
                Kind.COPIES -> tr("There are no duplicate videos.")
                Kind.LARGE -> tr("No video is larger than 1 GB.")
              },
              action = tr("Go back"), onAction = onBack,
            )
          }
        }
      } else if (kind == Kind.COPIES) {
        item("pick") { Quiet(tr("Select all but one of each"), Modifier.padding(start = Space.s)) { picked = copies.orEmpty().flatMap { it.drop(1) }.map { it.address }.toSet() } }
      }
      items(shown, { it.address }) { video -> PickRow(video, video.address in picked) { on -> picked = if (on) picked + video.address else picked - video.address } }
    }
    if (going.isNotEmpty()) {
      // Every copy of the same one may be picked by hand. That is worth a word
      val all = kind == Kind.COPIES && copies.orEmpty().any { same -> same.all { it.address in picked } }
      Hold(
        tr("Delete {0}, {1}", videos(going.size), size(going.sumOf { it.size })) + if (all) " " + tr("(every copy)") else "",
        Modifier.aboveTheEdge().padding(Space.l).fillMaxWidth(), Glyphs.Delete, onAsk = { delete(going) },
      ) { delete(going) }
    }
  }
}

@Composable
private fun PickRow(video: Video, picked: Boolean, onPick: (Boolean) -> Unit) {
  Row(
    Modifier.fillMaxWidth().toggleable(picked, role = Role.Checkbox, onValueChange = onPick).padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Thumb(video, Modifier.width(Size.thumbSmall).aspectRatio(16f / 10f).clip(Radius.small))
    Column(Modifier.weight(1f)) {
      Text(video.title, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text("${size(video.size)}, in ${video.folder}", style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Box(
      Modifier.size(Size.icon).clip(Radius.play).background(if (picked) colours.accent else colours.high), contentAlignment = Alignment.Center,
    ) { if (picked) Icon(Glyphs.Check, null, Modifier.size(Size.iconSmall), tint = colours.onAccent) }
  }
}
