package com.mira.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
  val showing by tv.showing.collectAsStateWithLifecycle()
  val asked by tv.asked.collectAsStateWithLifecycle()
  val trouble by tv.trouble.collectAsStateWithLifecycle()
  val seen by App.app.seen.flow.collectAsStateWithLifecycle()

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
  val found by tv.found.collectAsStateWithLifecycle()
  val looking by tv.looking.collectAsStateWithLifecycle()
  val alone by tv.alone.collectAsStateWithLifecycle()
  var address by rememberSaveable { mutableStateOf("") }
  LaunchedEffect(Unit) { tv.look() }
  val there = { if (address.isNotBlank()) tv.look(address.trim()) }
  Rows(title = tr("Play on a TV"), onBack = onBack) {
    whole("video") { About(video) }
    if (trouble != null) whole("trouble") { Text(trouble, Modifier.padding(horizontal = Space.l, vertical = Space.s), style = Type.label, color = colours.error) }
    if (found.isNotEmpty()) whole("found") { Grouped { found.forEach { one -> Goes(one.name, icon = Glyphs.Tv) { onChoose(one) } } } }
    if (looking) {
      whole("looking") { if (found.isEmpty()) RowBones(2, picture = false) }
    } else {
      if (found.isEmpty()) {
        whole("none") {
          if (alone) Instead(Glyphs.Error, tr("This phone isn't in a Wi-Fi."), detail = tr("Connect it to the same Wi-Fi as your TV."), action = tr("Look again")) { tv.look() }
          else Instead(Glyphs.Tv, tr("No TV answers."), detail = tr("It has to be on, and in the same Wi-Fi as this phone. Most TVs have to allow it once."), action = tr("Look again")) { tv.look() }
        }
      } else {
        whole("again") { Soft(tr("Look again"), Modifier.alone()) { tv.look() } }
      }
      whole("by hand") {
        Column(Modifier.padding(horizontal = Space.l, vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
          Field(
            address, tr("The TV's address, such as 192.168.1.20"), label = true, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), actions = KeyboardActions(onGo = { there() }),
            // The button too
            below = Size.touch + Space.xl,
          ) { address = it }
          Soft(tr("Look there"), enabled = address.isNotBlank(), onClick = there)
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
  val paused by tv.paused.collectAsStateWithLifecycle()
  val waiting by tv.waiting.collectAsStateWithLifecycle()
  val position by tv.positionMs.collectAsStateWithLifecycle()
  val duration by tv.durationMs.collectAsStateWithLifecycle()
  val loudness by tv.loudness.collectAsStateWithLifecycle()
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  var dragged by remember { mutableStateOf<Long?>(null) }
  val seconds = settings.skipSeconds
  Rows(title = tr("On {0}", now.tv.name), onBack = onBack) {
    whole("remote") {
      Column(Modifier.fillMaxWidth().padding(horizontal = Space.l), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xl)) {
        Still(now.video, Modifier.widthIn(max = Size.reading).fillMaxWidth().aspectRatio(16f / 9f), cut = Cut.FULL, corner = Corner.control)
        Text(now.video.title, Modifier.widthIn(max = Size.reading).fillMaxWidth(), style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val at = dragged ?: position
        Column(Modifier.widthIn(max = Size.reading).fillMaxWidth()) {
          Timeline(
            { dragged ?: position }, duration, emptyList(), dragged != null, { null }, { dragged = it },
            {
              dragged = null
              tv.seekTo(it)
            },
            ink = colours.text, rest = colours.track, high = Size.lineUp,
          )
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(at), style = Type.label)
            Text(clock(duration), style = Type.label, color = colours.muted)
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xxl)) {
          Round(Glyphs.back(seconds), tr("Back {0} seconds", seconds), size = Size.orb) { tv.skip(-seconds) }
          Box(Modifier.size(Size.playRing), contentAlignment = Alignment.Center) {
            if (waiting) CircularProgressIndicator(Modifier.size(Size.playRing), color = colours.accent, strokeWidth = Size.circleLine)
            PlayButton(if (paused) Glyphs.Play else Glyphs.Pause, if (paused) tr("Play") else tr("Pause"), size = Size.playUp) { tv.toggle() }
          }
          Round(Glyphs.on(seconds), tr("On {0} seconds", seconds), size = Size.orb) { tv.skip(seconds) }
        }
      }
    }
    whole("more") {
      Grouped(Modifier.padding(top = Space.l)) {
        loudness?.let { now -> Slide(tr("Volume of the TV"), now, 0..100, "$now%") { tv.setLoudness(it) } }
        Goes(tr("Go on watching on this phone"), icon = Glyphs.Phone, onClick = onHere)
        Does(tr("Stop"), Glyphs.Close) {
          tv.stop()
          Notices.say(tr("Mira remembers where you stopped."))
        }
      }
    }
  }
}

/** What is on the TV, wherever one is in the app. */
@Composable
internal fun TvBar(now: OnTv.Showing, onOpen: () -> Unit) {
  val tv = App.app.tv
  val paused by tv.paused.collectAsStateWithLifecycle()
  DockRow(now.video.title, tr("On {0}", now.tv.name), paused, tr("Open the remote control"), onOpen, { tv.toggle() }, { tv.stop() }) { Still(now.video, Modifier.height(Size.mini).aspectRatio(16f / 9f)) }
}
