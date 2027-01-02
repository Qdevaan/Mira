package com.mira.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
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
  // One is here for the room, and that only comes once they are gone
  val delete = rememberDelete(forGood = true) { gone -> if (gone) picked = emptySet() }

  Box(Modifier.fillMaxSize()) {
    Rows(title = tr("Clean up"), onBack = onBack) {
      whole("kinds") { OneOf(Kind.entries.map { it to it.text }, kind, Modifier.padding(bottom = Space.s)) { kind = it } }
      if (kind == Kind.COPIES && copies == null) {
        whole("comparing") {
          Column {
            Note(tr("Comparing your videos"))
            RowBones(4)
          }
        }
      } else if (shown.isEmpty()) {
        whole("nothing") {
          Middle {
            Instead(
              Glyphs.Clean,
              when (kind) {
                Kind.WATCHED -> tr("You haven't finished any videos yet.")
                Kind.COPIES -> tr("There are no duplicate videos.")
                Kind.LARGE -> tr("No video is larger than 1 GB.")
              },
            )
          }
        }
      } else if (kind == Kind.COPIES) {
        whole("pick") { Quiet(tr("Select all but one of each"), Modifier.wrapContentWidth(Alignment.Start)) { picked = copies.orEmpty().flatMap { it.drop(1) }.map { it.address }.toSet() } }
      }
      items(shown, { it.address }) { video -> PickRow(video, video.title, tr("{0}, in {1}", size(video.size), video.folder), video.address in picked) { on -> picked = if (on) picked + video.address else picked - video.address } }
      // What lies over the end of the list
      if (going.isNotEmpty()) whole("room") { Spacer(Modifier.height(Size.dock)) }
    }
    AnimatedVisibility(going.isNotEmpty(), Modifier.align(Alignment.BottomCenter), enter = slideInVertically(Motion.settle()) { it } + fadeIn(tween(Motion.NORMAL)), exit = slideOutVertically(Motion.settle()) { it } + fadeOut(tween(Motion.QUICK))) {
      // Every copy of the same one may be picked by hand. That is worth a word
      val all = kind == Kind.COPIES && copies.orEmpty().any { same -> same.all { it.address in picked } }
      Hold(
        tr("Delete {0}, {1}", videos(going.size), size(going.sumOf { it.size })) + if (all) " " + tr("(every copy)") else "",
        Modifier.aboveTheEdge().padding(Space.l).widthIn(max = Size.dockWide).fillMaxWidth().lifted(Radius.play), Glyphs.Delete, ground = colours.sheet, onAsk = { delete(going) },
      ) { delete(going) }
    }
  }
}

/** Something one can pick, with its picture. */
@Composable
internal fun PickRow(picture: Video, title: String, detail: String, picked: Boolean, onPick: (Boolean) -> Unit) {
  Row(
    Modifier.fillMaxWidth().inRow(onClick = { onPick(!picked) }).semantics {
      role = Role.Checkbox
      toggleableState = ToggleableState(picked)
    }.padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Still(picture, Modifier.width(Size.thumbSmall).aspectRatio(16f / 9f), corner = Corner.small)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs / 2)) {
      Text(title, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Tick(picked)
  }
}
