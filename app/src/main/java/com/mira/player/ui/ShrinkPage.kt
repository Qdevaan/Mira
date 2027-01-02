package com.mira.player.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Shrink
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.listed
import com.mira.player.loading.Shrinking
import com.mira.player.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A smaller copy, for when space runs out or a video is too large to send. */
@Composable
internal fun ShrinkPage(video: Video, onBack: () -> Unit) {
  val shrinking = App.app.shrinking
  val state by shrinking.state.collectAsStateWithLifecycle()
  var known by remember(video) { mutableStateOf<List<Shrink>?>(null) }
  var side by remember(video) { mutableStateOf<Int?>(null) }
  LaunchedEffect(video) {
    val found = withContext(Dispatchers.Default) { Shrinking.of(video) }
    side = (found.getOrNull(1) ?: found.firstOrNull())?.side
    known = found
  }
  val wide = Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m)
  // Otherwise nothing would be won by it for a month
  val delete = rememberDelete(forGood = true) { gone ->
    if (gone) {
      shrinking.forget()
      onBack()
    }
  }
  Rows(title = tr("Make it smaller"), onBack = onBack) {
    whole("video") { About(video) }
    val now = state?.takeIf { it.video.address == video.address }
    when {
      now is Shrinking.State.Works && !now.sound -> stack("works") {
        Text(if (now.part == 0f) tr("Getting smaller") else tr("Getting smaller: {0}", held("${(now.part * 100).roundToInt()} %")), Modifier.padding(horizontal = Space.l, vertical = Space.s), style = Type.title)
        Progress(now.part, Modifier.padding(horizontal = Space.l))
        Note(tr("You can leave this page or turn off the screen. It goes on."))
        Soft(tr("Stop"), wide) { shrinking.stop() }
      }
      now is Shrinking.State.Done && !now.sound -> stack("done") {
        Instead(Glyphs.Check, tr("{0} instead of {1}", size(now.bytes), size(video.size)), detail = tr("The smaller one is in “Movies”, in the folder “Mira”: {0}", now.name), action = tr("Done")) {
          shrinking.forget()
          onBack()
        }
        Note(tr("Look at it before you delete the large one."))
        Hold(tr("Delete the large one"), wide, Glyphs.Delete, onAsk = { delete(listOf(video)) }) { delete(listOf(video)) }
      }
      // Another one is being made
      state is Shrinking.State.Works -> stack("busy") { Note(tr("Another video is being converted. This one can follow when it is done.")) }
      known == null -> Unit
      known?.isEmpty() == true -> stack("none") {
        val small = Shrink.of(video).isEmpty()
        Instead(if (small) Glyphs.Check else Glyphs.Error, if (small) tr("This video is already small for what it shows.") else tr("Your phone can't convert this video."), action = tr("Go back"), onAction = onBack)
      }
      else -> stack("choices") {
        val choices = known.orEmpty()
        if (now is Shrinking.State.Failed && !now.sound) Note(now.why)
        choices.forEach { one ->
          val same = one.side >= minOf(video.width, video.height) && video.height > 0
          val large = tr("about {0}", size(one.bytes))
          Choice(held("${one.side}p"), if (same) listOf(tr("As sharp as now"), large).listed() else large.replaceFirstChar { it.titlecase() }, one.side == side) { side = one.side }
        }
        Note(tr("Keeps the first sound of the video, but no subtitles that are inside. The large one stays until you delete it."))
        Solid(tr("Make it smaller"), wide) { choices.firstOrNull { it.side == side }?.let { shrinking.start(video, it) } }
      }
    }
  }
}

/** What one hears in a video, as a file of its own: a song, or a lecture for on the way. Nothing has to be chosen for it. */
@Composable
internal fun SoundSheet(video: Video, onClose: () -> Unit) {
  val context = LocalContext.current
  val shrinking = App.app.shrinking
  val state by shrinking.state.collectAsStateWithLifecycle()
  var begun by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    if (!begun) shrinking.sound(video)
    begun = true
  }
  val now = state?.takeIf { it.sound && it.video.address == video.address }
  val busy = state is Shrinking.State.Works && now == null
  val close = {
    if (now != null && now !is Shrinking.State.Works) shrinking.forget()
    onClose()
  }
  Sheet(tr("Save only the sound"), close, foot = { leave ->
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      when (now) {
        is Shrinking.State.Works -> Soft(tr("Stop"), Modifier.fillMaxWidth(), high = Size.button) { leave { shrinking.stop(); onClose() } }
        is Shrinking.State.Done -> {
          Solid(tr("Listen"), Modifier.fillMaxWidth(), Glyphs.Headphones) { leave { now.place?.let { listen(context, it) }; close() } }
          Quiet(tr("Done"), Modifier.fillMaxWidth()) { leave(close) }
        }
        else -> Solid("OK", Modifier.fillMaxWidth()) { leave(close) }
      }
    }
  }) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.l).animateContentSize(Motion.settle()), verticalArrangement = Arrangement.spacedBy(Space.m)) {
      Text(video.title, style = Type.label, color = colours.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
      when {
        now is Shrinking.State.Works -> {
          if (now.part == 0f) Runs() else Progress(now.part)
          Text(tr("You can close this. It goes on, and the video stays as it is."), style = Type.label, color = colours.muted)
        }
        now is Shrinking.State.Done -> Text(tr("In “Music”, in the folder “Mira”: {0}, {1}", now.name, size(now.bytes)))
        now is Shrinking.State.Failed -> Text(now.why)
        busy -> Text(tr("Another video is being converted. This one can follow when it is done."))
      }
    }
  }
}

private fun listen(context: Context, place: Uri) {
  val open = Intent(Intent.ACTION_VIEW).setDataAndType(place, "audio/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  runCatching { context.startActivity(open) }.onFailure { Notices.wrong(tr("No app on your phone opens this kind of file")) }
}

/** Says that the sound is saved, for who didn't wait for it. */
@Composable
internal fun SoundSaid(waits: Boolean) {
  val context = LocalContext.current
  val state by App.app.shrinking.state.collectAsStateWithLifecycle()
  LaunchedEffect(state, waits) {
    val now = state?.takeIf { it.sound && !waits } ?: return@LaunchedEffect
    when (now) {
      is Shrinking.State.Works -> return@LaunchedEffect
      is Shrinking.State.Done -> Notices.say(tr("The sound is saved"), Glyphs.Music, tr("Listen")) { now.place?.let { listen(context, it) } }
      is Shrinking.State.Failed -> Notices.wrong(now.why)
    }
    App.app.shrinking.forget()
  }
}

/** Several things, one below the other. */
private fun LazyGridScope.stack(key: String, content: @Composable () -> Unit) = whole(key) { Grouped { content() } }
