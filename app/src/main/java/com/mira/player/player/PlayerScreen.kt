package com.mira.player.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.Skip
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Video
import com.mira.player.ui.clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the screen asks of the window it is in. */
interface Frame {
  val small: Boolean
  var brightness: Float
  var volume: Float
  fun close()
  fun rotate()

  /** Puts this part of the picture into the small one. False if there is none right now. */
  suspend fun copy(from: android.graphics.Rect, into: android.graphics.Bitmap): Boolean

  /** Null when the phone has no floating windows. */
  val float: (() -> Unit)?
}

private const val HIDE_AFTER_MS = 3_500L
private const val FASTER = 2.0

/** What is shown for a moment because of a gesture. */
private sealed interface Sign {
  data class Level(val icon: ImageVector, val part: Float) : Sign
  data class Skipped(val side: Int, val seconds: Int) : Sign
}

@Composable
fun PlayerScreen(player: Player, frame: Frame, picture: @Composable () -> Unit) {
  val video by player.video.collectAsState()
  val loaded by player.loaded.collectAsState()
  val paused by player.paused.collectAsState()
  val waiting by player.waiting.collectAsState()
  val ended by player.ended.collectAsState()
  val trouble by player.trouble.collectAsState()
  // Only read where it is shown, so that nothing is drawn anew while just the video is on the screen
  val position = player.positionMs.collectAsState()
  val duration by player.durationMs.collectAsState()
  val chapters by player.chapters.collectAsState()
  val aspect by player.aspect.collectAsState()
  val help by player.helpUntilMs.collectAsState()
  val previewReady by player.preview.ready.collectAsState()
  var previews by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    player.started.first { it }
    previews = true
  }
  val settings by App.app.settings.flow.collectAsState()
  val away by player.away.collectAsState()
  val recap by player.recapUntilMs.collectAsState()
  val skip by player.skip.collectAsState()
  val soundOnly by player.soundOnly.collectAsState()
  val crop by player.crop.collectAsState()

  var controls by remember { mutableStateOf(true) }
  var touched by remember { mutableIntStateOf(0) }
  var locked by remember { mutableStateOf(false) }
  var panel by remember { mutableStateOf<Panel?>(null) }
  var sign by remember { mutableStateOf<Sign?>(null) }
  var faster by remember { mutableStateOf(false) }
  var speedBefore by remember { mutableStateOf(1.0) }
  var movingSubtitles by remember { mutableStateOf(false) }

  /** Learning, and there are lines to go to. */
  val script by player.script.state.collectAsState()
  val learning = settings.learn && script is Script.State.Read
  var swiped by remember { mutableFloatStateOf(0f) }

  /** Where the finger is on its way, while it is. */
  var target by remember { mutableStateOf<Long?>(null) }
  var zoom by remember { mutableFloatStateOf(1f) }
  var shift by remember { mutableStateOf(Offset.Zero) }
  var screen by remember { mutableStateOf(IntSize.Zero) }

  fun look() {
    controls = true
    touched++
  }

  LaunchedEffect(controls, touched, paused, panel, target != null, ended, trouble, soundOnly) {
    if (controls && !soundOnly && !paused && panel == null && target == null && !ended && trouble == null) {
      delay(HIDE_AFTER_MS)
      controls = false
    }
  }
  LaunchedEffect(sign) {
    if (sign != null) {
      delay(800)
      sign = null
    }
  }
  LaunchedEffect(controls && !locked && panel == null) { player.raiseSubtitles(controls && !locked && panel == null) }
  LaunchedEffect(away, loaded, paused) {
    if (away != null && loaded && !paused) {
      delay(12_000)
      player.forgetAway()
    }
  }
  LaunchedEffect(video?.address) {
    zoom = 1f
    shift = Offset.Zero
    panel = null
    look()
  }

  fun zoomTo(new: Float, by: Offset = Offset.Zero) {
    zoom = new.coerceIn(1f, 5f)
    val most = (zoom - 1f) / 2f / zoom + 0.0001f
    shift = if (zoom == 1f) Offset.Zero else Offset((shift.x + by.x / zoom).coerceIn(-most, most), (shift.y + by.y / zoom).coerceIn(-most, most))
    player.setZoom(zoom, shift.x, shift.y)
  }

  /** So large that no black bars are left. */
  val filling: Float = run {
    val shape = aspect?.toFloat() ?: return@run 1f
    if (screen.height == 0) return@run 1f
    val own = screen.width.toFloat() / screen.height
    if (shape > own) shape / own else own / shape
  }

  val touches = object : Touches {
    override fun tap() {
      if (controls) controls = false else look()
    }

    override fun doubleTap(side: Int) {
      if (locked) return
      if (side == 0) return player.toggle()
      val seconds = App.app.settings.now.skipSeconds
      player.skip(side * seconds)
      val before = (sign as? Sign.Skipped)?.takeIf { it.side == side }?.seconds ?: 0
      sign = Sign.Skipped(side, before + seconds)
    }

    override fun hold(on: Boolean) {
      if (locked || !loaded) return
      if (on && !paused) {
        speedBefore = player.speed.value
        faster = true
        player.setSpeed(FASTER)
      } else if (!on && faster) {
        faster = false
        player.setSpeed(speedBefore)
      }
    }

    override fun brighter(by: Float) {
      if (locked) return
      frame.brightness = (frame.brightness + by * 1.4f).coerceIn(0.01f, 1f)
      sign = Sign.Level(Icons.Rounded.BrightnessMedium, frame.brightness)
    }

    override fun louder(by: Float) {
      if (locked) return
      val boost = player.boost.value
      // Where the phone's own volume ends, the player makes it louder still
      if (boost > 1f || (by > 0 && frame.volume >= 1f)) {
        player.setBoost(boost + by * 1.4f)
        sign = Sign.Level(Icons.AutoMirrored.Rounded.VolumeUp, player.boost.value)
      } else {
        frame.volume = (frame.volume + by * 1.4f).coerceIn(0f, 1f)
        sign = Sign.Level(Icons.AutoMirrored.Rounded.VolumeUp, frame.volume)
      }
    }

    override fun move(by: Float) {
      if (locked || duration <= 0) return
      if (learning) {
        swiped += by
        return
      }
      // From one side to the other is a minute and a half, or all of a short video
      val whole = minOf(duration, 90_000L)
      target = ((target ?: position.value) + (by * whole).toLong()).coerceIn(0, duration)
      player.preview.show(target)
    }

    override fun moved() {
      if (learning) {
        // As pages are turned: to the left is on
        if (abs(swiped) > 0.05f) player.line(if (swiped < 0) 1 else -1)
        swiped = 0f
        return
      }
      target?.let(player::seekTo)
      target = null
      player.preview.show(null)
    }

    override fun zoom(by: Float, shift: Offset) {
      if (!locked) zoomTo(zoom * by, shift)
    }

    override fun lifted() {
      // Nearly there is meant to be there
      if (zoom < 1.05f) zoomTo(1f) else if (abs(zoom - filling) < 0.06f) zoomTo(filling)
    }
  }
  val on by rememberUpdatedState(touches)

  Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { screen = it }) {
    picture()
    if (frame.small) return@Box
    aspect?.let { shape -> if (settings.glow && zoom == 1f && loaded && !soundOnly) Glow(shape.toFloat(), screen, !paused, frame::copy) }

    aspect?.let { shape ->
      if (settings.cutBars && crop == null && zoom == 1f && loaded && !soundOnly) FindBars(video?.address, shape.toFloat(), screen, !paused, frame::copy, player::cut)
    }

    if (movingSubtitles) {
      MoveSubtitles(settings.subtitleLook, { look -> player.settings { it.copy(subtitleLook = look) } }) { movingSubtitles = false }
      return@Box
    }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { videoTouches { on } })

    if (waiting || (!loaded && trouble == null)) Waiting(Modifier.align(Alignment.Center))

    Signs(sign, faster, help != null && settings.helpWhenSkippingBack)

    AnimatedVisibility(controls && locked, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
      Unlock {
        locked = false
        look()
      }
    }

    val showing = controls && !locked && panel == null
    AnimatedVisibility((showing || target != null) && !locked, enter = fadeIn(), exit = fadeOut()) {
      Box(
        Modifier.fillMaxSize().background(
          Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.6f), 0.3f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f),
          ),
        ),
      )
    }

    // Without the pictures' place there would be no pictures: this is there all the time, seen or not. Only the start is left to the video
    if (previews) Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 24.dp).padding(bottom = 104.dp)) {
      PreviewCard(
        player.preview, target != null && trouble == null, previewReady, aspect?.toFloat() ?: (16f / 9f),
        target ?: 0L, duration, target?.let { Chapter.at(chapters, it) }?.takeIf { chapters.size > 1 }?.title,
      )
    }

    AnimatedVisibility((showing || target != null) && !locked, enter = fadeIn(), exit = fadeOut()) {
      Controls(
        video = video, only = target != null, paused = paused, ended = ended, loaded = loaded, frame = frame,
        hasPrevious = player.previous != null, hasNext = player.next != null,
        onToggle = {
          player.toggle()
          touched++
        },
        onPrevious = player::playPrevious, onNext = player::playNext,
        onSubtitles = { panel = Panel.SUBTITLES }, onMore = { panel = Panel.MORE },
        time = "${clock(target ?: position.value)} / ${clock(duration)}",
        chapter = Chapter.at(chapters, target ?: position.value)?.takeIf { chapters.size > 1 }?.title,
        onChapter = { panel = Panel.CHAPTERS },
      ) {
        Timeline(
          positionMs = target ?: position.value, durationMs = duration, chapters = chapters, dragging = target != null,
          onDrag = {
            target = it
            player.preview.show(it)
          },
          onDrop = {
            player.seekTo(it)
            target = null
            player.preview.show(null)
            touched++
          },
        )
      }
    }

    if (loaded && trouble == null && !locked && panel == null && target == null && !ended) {
      Offers(away, recap, skip, position, controls, player)
    }

    val line = if (learning && paused && !locked && panel == null && !ended && target == null) player.lineAt(position.value) else null
    LaunchedEffect(line != null) { player.showSubtitles(line == null) }
    if (line != null) {
      LineCard(line, player, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 24.dp).padding(bottom = if (controls) 112.dp else 28.dp))
    }

    if (soundOnly && loaded && trouble == null && !locked && panel == null && !ended) {
      Pill(Modifier.align(Alignment.TopCenter).padding(top = 84.dp).clip(CircleShape).clickable(role = Role.Button) { player.setSoundOnly(false) }) {
        Icon(Icons.Rounded.Headphones, null, tint = Color.White)
        Text("Sound only. Tap for the picture", color = Color.White, style = MaterialTheme.typography.labelLarge)
      }
    }

    trouble?.let { Trouble(it, if (video?.streamed == true) player::again else null, player.next, player::playNext, frame::close) }

    val following = if (ended) player.followUp() else null
    if (following != null) UpNext(following, player::playNext, frame::close)

    PanelHost(
      panel,
      onClose = {
        panel = null
        touched++
      },
      onBack = panel?.behind?.let { behind -> { panel = behind } },
    ) { which ->
      when (which) {
        Panel.SUBTITLES -> SubtitlesAndSound(
          player,
          onMoveSubtitles = {
            panel = null
            movingSubtitles = true
            player.findSubtitles()
          },
          onOpen = { panel = it },
        )
        Panel.MORE -> More(
          player, filled = zoom > 1.01f && abs(zoom - filling) < 0.02f,
          onLock = {
            panel = null
            locked = true
            look()
          },
          onRotate = frame::rotate,
          onFloat = frame.float?.let { float ->
            {
              panel = null
              float()
            }
          },
          onFill = { if (zoom > 1.01f) zoomTo(1f) else zoomTo(filling) },
          onOpen = { panel = it },
        )
        Panel.CHAPTERS -> ChapterList(player) { panel = null }
        Panel.DETAILS -> Details(player)
        Panel.SAID -> WhatWasSaid(player) { panel = null }
        Panel.ONLINE -> FindOnline(player) { panel = null }
        Panel.INTRO -> IntroPanel(player)
        Panel.LOOKS -> LooksPanel(player)
        Panel.SLEEP -> SleepPanel(player) { panel = null }
        Panel.REPEAT -> RepeatPanel(player)
        Panel.SECOND -> SecondPanel(player)
        Panel.MARKS -> MarksPanel(player) { panel = null }
      }
    }
  }
}

/** Only shown for what takes long. Most videos are there before one would notice it. */
@Composable
private fun Waiting(modifier: Modifier) {
  var long by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(500)
    long = true
  }
  if (long) CircularProgressIndicator(modifier.size(64.dp), color = Color.White)
}

@Composable
private fun Controls(
  video: Video?, only: Boolean, paused: Boolean, ended: Boolean, loaded: Boolean, frame: Frame, hasPrevious: Boolean, hasNext: Boolean,
  onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onSubtitles: () -> Unit, onMore: () -> Unit,
  time: String, chapter: String?, onChapter: () -> Unit, timeline: @Composable () -> Unit,
) {
  // In the middle of the picture, wherever the camera is
  if (!only && loaded) {
    Box(Modifier.fillMaxSize()) {
      Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        if (hasPrevious) RoundButton(Icons.Rounded.SkipPrevious, "Previous video", 54.dp, onClick = onPrevious) else if (hasNext) Spacer(Modifier.size(54.dp))
        RoundButton(
          if (ended) Icons.Rounded.Replay else if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
          if (ended) "Play again" else if (paused) "Play" else "Pause", 78.dp, onClick = onToggle,
        )
        if (hasNext) RoundButton(Icons.Rounded.SkipNext, "Next video", 54.dp, onClick = onNext) else if (hasPrevious) Spacer(Modifier.size(54.dp))
      }
    }
  }
  Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 20.dp, vertical = 14.dp)) {
    if (!only) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = frame::close)
        Column(Modifier.weight(1f)) {
          val tidy = video?.tidy
          Text(
            (if (tidy?.isEpisode == true && tidy.title.isNotEmpty()) tidy.title else video?.title).orEmpty(),
            color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
          )
          if (tidy?.isEpisode == true && tidy.title.isNotEmpty()) {
            Text(tidy.number, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 4.dp)) {
      Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(time, color = Color.White, style = MaterialTheme.typography.labelLarge)
        // All that is left, so that the buttons stand at the edge
        Box(Modifier.weight(1f)) {
          if (chapter != null) Text(
            "·  $chapter", Modifier.clip(CircleShape).clickable(onClick = onChapter).padding(horizontal = 6.dp, vertical = 6.dp),
            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
          )
        }
        if (!only) {
          RoundButton(Icons.Rounded.Subtitles, "Subtitles and sound", onClick = onSubtitles)
          RoundButton(Icons.Rounded.MoreHoriz, "More", onClick = onMore)
        }
      }
      timeline()
    }
  }
}

@Composable
private fun RoundButton(icon: ImageVector, text: String, size: Dp = 46.dp, onClick: () -> Unit) {
  Box(
    Modifier.size(size).clip(CircleShape).background(Color(0xFF1C1A1C).copy(alpha = 0.55f)).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(size * 0.52f), tint = Color.White) }
}

@Composable
private fun Pill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Row(
    modifier.clip(CircleShape).background(Color(0xFF1C1A1C).copy(alpha = 0.75f)).padding(horizontal = 18.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) { content() }
}

@Composable
private fun BoxScope.Signs(sign: Sign?, faster: Boolean, helping: Boolean) {
  when (sign) {
    is Sign.Level -> Pill(Modifier.align(Alignment.TopCenter).padding(top = 26.dp)) {
      Icon(sign.icon, null, tint = Color.White)
      Box(Modifier.size(150.dp, 6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f))) {
        Box(Modifier.fillMaxWidth(sign.part.coerceAtMost(1f)).height(6.dp).background(Color.White))
        // Louder than the phone goes by itself
        if (sign.part > 1f) Box(Modifier.fillMaxWidth(sign.part - 1f).height(6.dp).background(MaterialTheme.colorScheme.primary))
      }
      Text("${(sign.part * 100).roundToInt()}", Modifier.widthIn(min = 28.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
    is Sign.Skipped -> Pill(Modifier.align(if (sign.side < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 56.dp)) {
      Icon(if (sign.side < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null, tint = Color.White)
      Text("${sign.seconds} s", color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
    null -> if (faster) {
      Pill(Modifier.align(Alignment.TopCenter).padding(top = 26.dp)) {
        Icon(Icons.Rounded.FastForward, null, tint = Color.White)
        Text("2× while you hold", color = Color.White, style = MaterialTheme.typography.labelLarge)
      }
    } else if (helping) {
      Pill(Modifier.align(Alignment.TopCenter).padding(top = 26.dp)) {
        Icon(Icons.Rounded.Subtitles, null, tint = Color.White)
        Text("Subtitles for this part", color = Color.White, style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

/** One button in the corner, for what may be wanted right now. Never two. */
@Composable
private fun BoxScope.Offers(away: Player.Away?, recap: Long?, skippable: Skip?, position: State<Long>, raised: Boolean, player: Player) {
  val fresh by remember(skippable) { derivedStateOf { skippable != null && position.value - skippable.startMs < 10_000 } }
  val skip = skippable?.takeIf { raised || fresh }
  val icon = if (recap == null && away != null) Icons.Rounded.Replay else Icons.Rounded.SkipNext
  val text = when {
    recap != null -> "Back to where I was"
    away != null -> "${away.days} days ago. Where was I?"
    skip != null -> skip.label
    else -> return
  }
  val act = {
    if (recap != null) player.endRecap() else if (away != null) player.replayLastMinute() else if (skip != null) player.skip(skip)
  }
  Row(
    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.displayCutout).padding(end = 24.dp, bottom = if (raised) 112.dp else 32.dp)
      .clip(CircleShape).background(Color.White).clickable(role = Role.Button, onClick = act).padding(horizontal = 20.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(icon, null, Modifier.size(20.dp), tint = Color.Black)
    Text(text, color = Color.Black, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
private fun Unlock(onUnlock: () -> Unit) {
  Pill(
    Modifier.padding(bottom = 36.dp).clip(CircleShape)
      .combinedClickable(onLongClickLabel = "Unlock the screen", onLongClick = onUnlock, onClick = {}),
  ) {
    Icon(Icons.Rounded.Lock, null, tint = Color.White)
    Text("Hold to unlock", color = Color.White, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun BoxScope.Trouble(text: String, onAgain: (() -> Unit)?, next: Video?, onNext: () -> Unit, onClose: () -> Unit) {
  Column(
    Modifier.align(Alignment.Center).widthIn(max = 380.dp).padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text(text, color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      if (onAgain != null) {
        Button(onAgain) { Text("Try again") }
        TextButton(onClose) { Text("Go back") }
      } else {
        Button(onClose) { Text("Go back") }
        if (next != null) TextButton(onNext) { Text("Play the next one") }
      }
    }
  }
}

@Composable
private fun BoxScope.UpNext(next: Video, onPlay: () -> Unit, onClose: () -> Unit) {
  var left by remember(next.address) { mutableIntStateOf(5) }
  var wait by remember(next.address) { mutableStateOf(true) }
  LaunchedEffect(next.address, wait) {
    while (wait) {
      delay(1_000)
      if (--left <= 0) {
        onPlay()
        break
      }
    }
  }
  if (!wait) return
  Column(
    Modifier.align(Alignment.Center).widthIn(max = 380.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF1C1A1C).copy(alpha = 0.94f)).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text("Next in $left", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge)
    Text(next.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(onPlay) { Text("Play now") }
      TextButton({ wait = false }) { Text("Stay here") }
      TextButton(onClose) { Text("Go back") }
    }
  }
}

/** One finger moves the subtitles up and down, two make them larger or smaller. */
@Composable
private fun BoxScope.MoveSubtitles(look: SubtitleLook, onChange: (SubtitleLook) -> Unit, onDone: () -> Unit) {
  val now by rememberUpdatedState(look)
  val change by rememberUpdatedState(onChange)
  var place by remember { mutableFloatStateOf(look.position.toFloat()) }
  androidx.activity.compose.BackHandler(onBack = onDone)
  Box(
    Modifier.fillMaxSize().pointerInput(Unit) {
      detectTransformGestures { _, pan, zoom, _ ->
        place = (place + pan.y / size.height * 100).coerceIn(5f, 100f)
        change(now.copy(position = place.roundToInt(), scale = (now.scale * zoom).coerceIn(0.4, 3.0)))
      }
    },
  )
  Column(Modifier.align(Alignment.TopCenter).padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Pill { Text("Drag them up or down. Pinch to resize.", color = Color.White, style = MaterialTheme.typography.labelLarge) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Button(onDone) { Text("Done") }
      TextButton({
        place = 100f
        onChange(look.copy(position = 100, scale = 1.0))
      }) { Text("As it was") }
    }
  }
}
