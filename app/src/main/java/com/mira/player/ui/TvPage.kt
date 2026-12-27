package com.mira.player.ui

import androidx.compose.foundation.layout.wrapContentWidth
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.mira.player.App
import com.mira.player.data.Tv
import com.mira.player.data.Video
import com.mira.player.player.OnTv
import com.mira.player.player.Timeline
import com.mira.player.tr

/** Which TV, and after that the remote control for it. */
@Composable
internal fun TvPage(onBack: () -> Unit, onPlay: (Video) -> Unit) {
  val tv = App.app.tv
  val showing by tv.showing.collectAsState()
  val asked by tv.asked.collectAsState()
  val trouble by tv.trouble.collectAsState()
  val seen by App.app.seen.flow.collectAsState()

  /** Goes on where one is. Whoever watches on the TV doesn't watch here. */
  fun begin(on: Tv, video: Video) {
    val player = App.app.running.value
    val here = player?.video?.value?.address == video.address
    val from = if (here) player.positionMs.value else seen[video.key]?.takeIf { it.begun }?.positionMs ?: 0
    player?.stop()
    tv.show(on, video, from)
  }

  val now = showing
  val video = asked
  // The TV is known already, it only gets something else to show
  LaunchedEffect(now, video) { if (now != null && video != null) if (video.address == now.video.address) tv.asked.value = null else begin(now.tv, video) }
  var was by remember { mutableStateOf<OnTv.Showing?>(null) }
  LaunchedEffect(now) {
    // It is over
    val before = was
    if (before != null && now == null && asked == null) if (trouble == null) onBack() else tv.asked.value = before.video
    was = now
  }
  if (now != null) {
    Remote(now, onBack) {
      tv.stop()
      onPlay(now.video)
    }
  } else if (video != null) {
    Which(video, trouble, onBack) { begin(it, video) }
  } else if (was == null) {
    LaunchedEffect(Unit) { onBack() }
  }
}

@Composable
private fun Which(video: Video, trouble: String?, onBack: () -> Unit, onChoose: (Tv) -> Unit) {
  val tv = App.app.tv
  val found by tv.found.collectAsState()
  val looking by tv.looking.collectAsState()
  var address by rememberSaveable { mutableStateOf("") }
  LaunchedEffect(Unit) { tv.look() }
  val there = { if (address.isNotBlank()) tv.look(address.trim()) }
  Rows {
    whole("title") { PageTitle(tr("Play on a TV"), onBack) }
    whole("video") { Note(video.title) }
    if (trouble != null) whole("trouble") { Text(trouble, Modifier.padding(horizontal = Space.l, vertical = Space.s), color = colours.error) }
    found.forEach { one -> whole(one.id) { Goes(one.name, icon = Glyphs.Tv) { onChoose(one) } } }
    if (looking) {
      whole("looking") { if (found.isEmpty()) RowBones(2, picture = false) }
    } else {
      if (found.isEmpty()) {
        whole("none") { Instead(Glyphs.Tv, tr("No TV answers."), detail = tr("It has to be on, and in the same Wi-Fi as this phone. Most TVs have to allow it once."), action = tr("Look again")) { tv.look() } }
      } else {
        whole("again") { Quiet(tr("Look again"), Modifier.wrapContentWidth(Alignment.Start)) { tv.look() } }
      }
      whole("by hand") {
        Column(Modifier.padding(horizontal = Space.l, vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
          Field(
            address, tr("The TV's address, such as 192.168.1.20"), label = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), actions = KeyboardActions(onGo = { there() }),
          ) { address = it }
          Quiet(tr("Look there"), Modifier.flush(), enabled = address.isNotBlank(), onClick = there)
        }
      }
    }
    whole("note") { Note(tr("The TV plays it with its own player, without the subtitles and colours that you set here. It may not know rare formats.")) }
  }
}

@Composable
private fun Remote(now: OnTv.Showing, onBack: () -> Unit, onHere: () -> Unit) {
  val tv = App.app.tv
  val context = LocalContext.current
  val paused by tv.paused.collectAsState()
  val waiting by tv.waiting.collectAsState()
  val position by tv.positionMs.collectAsState()
  val duration by tv.durationMs.collectAsState()
  val loudness by tv.loudness.collectAsState()
  val settings by App.app.settings.flow.collectAsState()
  var dragged by remember { mutableStateOf<Long?>(null) }
  val seconds = settings.skipSeconds
  Rows {
    whole("title") { PageTitle(tr("On {0}", now.tv.name), onBack) }
    whole("remote") {
      Column(Modifier.fillMaxWidth().padding(horizontal = Space.l), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.l)) {
        Thumb(now.video, Modifier.widthIn(max = Size.reading).fillMaxWidth().aspectRatio(16f / 9f).clip(Radius.control), large = true)
        Text(now.video.title, style = Type.title, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val at = dragged ?: position
        Row(Modifier.widthIn(max = Size.words).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
          Text(clock(at), Modifier.widthIn(min = Size.time), style = Type.label.strong)
          Timeline(
            at, duration, emptyList(), dragged != null, null, { dragged = it },
            {
              dragged = null
              tv.seekTo(it)
            },
            Modifier.weight(1f), rest = colours.high,
          )
          Text(clock(duration), Modifier.widthIn(min = Size.time), style = Type.label, textAlign = TextAlign.End)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
          Tap(Glyphs.Rewind, tr("Back {0} seconds", seconds)) { tv.skip(-seconds) }
          Box(Modifier.size(Size.playRing), contentAlignment = Alignment.Center) {
            if (waiting) CircularProgressIndicator(Modifier.size(Size.playRing), color = colours.accent, strokeWidth = Size.progress)
            PlayButton(if (paused) Glyphs.Play else Glyphs.Pause, if (paused) tr("Play") else tr("Pause"), size = Size.playLarge) { tv.toggle() }
          }
          Tap(Glyphs.Forward, tr("On {0} seconds", seconds)) { tv.skip(seconds) }
        }
      }
    }
    loudness?.let { now -> whole("loudness") { Slide(tr("Volume of the TV"), now, 0..100, "$now%") { tv.setLoudness(it) } } }
    whole("here") { Goes(tr("Go on watching on this phone"), icon = Glyphs.Videos, onClick = onHere) }
    whole("stop") {
      Goes(tr("Stop"), icon = Glyphs.Close) {
        tv.stop()
        Toast.makeText(context, tr("Mira remembers where you stopped."), Toast.LENGTH_SHORT).show()
      }
    }
  }
}

/** What is on the TV, wherever one is in the app. */
@Composable
internal fun TvBar(now: OnTv.Showing, modifier: Modifier, onOpen: () -> Unit) {
  val tv = App.app.tv
  val paused by tv.paused.collectAsState()
  val position by tv.positionMs.collectAsState()
  val duration by tv.durationMs.collectAsState()
  Column(modifier.fillMaxWidth().clip(Radius.control).background(colours.raised)) {
    Row(
      Modifier.fillMaxWidth().clickable(onClickLabel = tr("Open the remote control"), onClick = onOpen).heightIn(min = Size.play).padding(start = Space.l, end = Space.xs),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Icon(Glyphs.Tv, null, Modifier.size(Size.icon), tint = colours.accent)
      Column(Modifier.weight(1f)) {
        Text(now.video.title, style = Type.label.strong, color = colours.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tr("On {0}", now.tv.name), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      Tap(if (paused) Glyphs.Play else Glyphs.Pause, if (paused) tr("Play") else tr("Pause")) { tv.toggle() }
      Tap(Glyphs.Close, tr("Stop")) { tv.stop() }
    }
    Progress(if (duration > 0) position.toFloat() / duration else 0f)
  }
}
