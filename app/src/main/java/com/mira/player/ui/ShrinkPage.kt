package com.mira.player.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mira.player.App
import com.mira.player.data.Shrink
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.loading.Shrinking
import com.mira.player.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A smaller copy, for when space runs out or a video is too large to send. */
@Composable
internal fun ShrinkPage(video: Video, onBack: () -> Unit) {
  val shrinking = App.app.shrinking
  val state by shrinking.state.collectAsState()
  var known by remember(video) { mutableStateOf<List<Shrink>?>(null) }
  var side by remember(video) { mutableStateOf<Int?>(null) }
  LaunchedEffect(video) {
    val found = withContext(Dispatchers.Default) { Shrinking.of(video) }
    side = (found.getOrNull(1) ?: found.firstOrNull())?.side
    known = found
  }
  val wide = Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m)
  val delete = rememberDelete { gone ->
    if (gone) {
      shrinking.forget()
      onBack()
    }
  }
  Rows {
    whole("title") { PageTitle(tr("Make it smaller"), onBack) }
    stack("video") {
      Text(video.title, Modifier.padding(horizontal = Space.l), style = Type.title)
      Note(listOfNotNull(size(video.size), held("${video.width} × ${video.height}").takeIf { video.height > 0 }).joinToString(", "))
    }
    val now = state?.takeIf { it.video.address == video.address }
    when {
      now is Shrinking.State.Works -> stack("works") {
        Note(if (now.part == 0f) tr("Getting smaller") else tr("Getting smaller: {0}", held("${(now.part * 100).roundToInt()} %")))
        Progress(now.part, Modifier.padding(horizontal = Space.l))
        Note(tr("You can leave this page or turn off the screen. It goes on."))
        Quiet(tr("Stop"), wide) { shrinking.stop() }
      }
      now is Shrinking.State.Done -> stack("done") {
        Instead(Glyphs.Check, tr("{0} instead of {1}", size(now.bytes), size(video.size)), detail = tr("The smaller one is in “Movies”, in the folder “Mira”: {0}", now.name), action = tr("Done")) {
          shrinking.forget()
          onBack()
        }
        Note(tr("Look at it before you delete the large one."))
        Hold(tr("Delete the large one"), wide, Glyphs.Delete, onAsk = { delete(listOf(video)) }) { delete(listOf(video)) }
      }
      // Another one is being made
      state is Shrinking.State.Works -> stack("busy") { Note(tr("Another video is getting smaller. This one can follow when it is done.")) }
      known == null -> Unit
      known?.isEmpty() == true -> stack("none") {
        val small = Shrink.of(video).isEmpty()
        Instead(if (small) Glyphs.Check else Glyphs.Error, if (small) tr("This video is already small for what it shows.") else tr("Your phone can't convert this video."), action = tr("Go back"), onAction = onBack)
      }
      else -> stack("choices") {
        val choices = known.orEmpty()
        if (now is Shrinking.State.Failed) Note(now.why)
        choices.forEach { one ->
          val same = one.side >= minOf(video.width, video.height) && video.height > 0
          Choice(held("${one.side}p"), (if (same) tr("As sharp as now") + ", " else "") + tr("about {0}", size(one.bytes)), one.side == side) { side = one.side }
        }
        Note(tr("Keeps the first sound of the video, but no subtitles that are inside. The large one stays until you delete it."))
        Solid(tr("Make it smaller"), wide) { choices.firstOrNull { it.side == side }?.let { shrinking.start(video, it) } }
      }
    }
  }
}

/** Several things, one below the other. */
private fun LazyGridScope.stack(key: String, content: @Composable () -> Unit) = whole(key) { Column { content() } }
