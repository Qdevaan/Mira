package com.mira.player.player

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.Rect
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.data.PictureLook
import com.mira.player.data.Shortcut
import com.mira.player.data.Skip
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Video
import com.mira.player.tr
import com.mira.player.trn
import com.mira.player.ui.EqualizerSettings
import com.mira.player.ui.Glyphs
import com.mira.player.ui.MOST_SHORTCUTS
import com.mira.player.ui.PictureColours
import com.mira.player.ui.PlayerHabits
import com.mira.player.ui.SubtitleLanguages
import com.mira.player.ui.SubtitleLetters
import com.mira.player.ui.Beginnings
import com.mira.player.ui.iconOf
import com.mira.player.ui.nameOf
import com.mira.player.ui.times
import com.mira.player.ui.Instead
import com.mira.player.ui.Motion
import com.mira.player.ui.Over
import com.mira.player.ui.PlayButton
import com.mira.player.ui.Quiet
import com.mira.player.ui.Radius
import com.mira.player.ui.Size
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.Tap
import com.mira.player.ui.Type
import com.mira.player.ui.allFilesPage
import com.mira.player.ui.appPage
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.strong
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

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

/** What is shown for a moment because of a gesture. */
private sealed interface Sign {
  data class Level(val icon: ImageVector, val part: Float) : Sign
  data class Skipped(val side: Int, val seconds: Int) : Sign
}

@Composable
fun PlayerScreen(player: Player, frame: Frame, picture: @Composable () -> Unit) =
  // Time runs to the right in every language, and so do the buttons around it
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Player(player, frame, picture) }

@Composable
private fun Player(player: Player, frame: Frame, picture: @Composable () -> Unit) {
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
  val pictureless by player.pictureless.collectAsState()
  val barred by player.barred.collectAsState()
  val crop by player.crop.collectAsState()
  val loadedMs by player.loadedMs.collectAsState()
  val haptic = LocalHapticFeedback.current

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

  /** As large as it can be without any black bars. */
  var fills by remember { mutableStateOf(false) }

  /** All of it, and what of it is left for the video beside a panel. */
  var whole by remember { mutableStateOf(IntSize.Zero) }
  var screen by remember { mutableStateOf(IntSize.Zero) }
  var taken by remember { mutableStateOf(IntSize.Zero) }

  /** The volume has just come to where the phone's own ends. One has to begin anew to go beyond it. */
  var full by remember { mutableStateOf(false) }

  fun look() {
    controls = true
    touched++
  }

  LaunchedEffect(controls, touched, paused, panel, target != null, ended, trouble, soundOnly) {
    if (controls && !soundOnly && !paused && panel == null && target == null && !ended && trouble == null) {
      delay(settings.hideAfter * 1000L)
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
    fills = false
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
  // A panel came or went, or the phone was turned
  LaunchedEffect(filling) { if (fills) zoomTo(filling) }

  val touches = object : Touches {
    override fun tap() {
      if (controls) controls = false else look()
    }

    override fun doubleTap(side: Int) {
      if (locked) return
      if (!settings.doubleTap) return tap()
      haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
      if (side == 0) return player.toggle()
      val seconds = App.app.settings.now.skipSeconds
      player.skip(side * seconds)
      val before = (sign as? Sign.Skipped)?.takeIf { it.side == side }?.seconds ?: 0
      sign = Sign.Skipped(side, before + seconds)
    }

    override fun hold(on: Boolean) {
      if (locked || !loaded) return
      if (on && !paused && settings.holdSpeed > 0) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        speedBefore = player.speed.value
        faster = true
        player.setSpeed(settings.holdSpeed)
      } else if (!on && faster) {
        faster = false
        player.setSpeed(speedBefore)
      }
    }

    override fun brighter(by: Float) = level(by, volume = settings.swapSides)

    override fun louder(by: Float) = level(by, volume = !settings.swapSides)

    private fun level(by: Float, volume: Boolean) {
      if (locked || !settings.swipeLevels) return
      if (volume) volumeBy(by) else brightnessBy(by)
    }

    private fun brightnessBy(by: Float) {
      frame.brightness = (frame.brightness + by * 1.4f).coerceIn(0.01f, 1f)
      sign = Sign.Level(Glyphs.Brightness, frame.brightness)
    }

    private fun volumeBy(by: Float) {
      val boost = player.boost.value
      // Where the phone's own volume ends, the player makes it louder still
      val before = frame.volume
      if (boost > 1f || (by > 0 && before >= 1f && !full)) {
        player.setBoost(boost + by * 1.4f)
        sign = Sign.Level(Glyphs.Volume, player.boost.value)
      } else {
        frame.volume = (before + by * 1.4f).coerceIn(0f, 1f)
        if (before < 1f && frame.volume >= 1f) {
          full = true
          haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        sign = Sign.Level(Glyphs.Volume, frame.volume)
      }
    }

    override fun move(by: Float) {
      if (locked || duration <= 0) return
      if (learning) {
        swiped += by
        return
      }
      if (!settings.swipeSeek) return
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
      if (locked || !settings.pinch) return
      fills = false
      zoomTo(zoom * by, shift)
    }

    override fun lifted() {
      full = false
      // Nearly there is meant to be there
      if (zoom < 1.05f) {
        zoomTo(1f)
      } else if (abs(zoom - filling) < 0.06f) {
        fills = true
        zoomTo(filling)
      }
    }
  }
  val on by rememberUpdatedState(touches)

  val context = LocalContext.current
  val doings = Doings(
    filled = fills,
    lock = {
      panel = null
      locked = true
      look()
    },
    rotate = frame::rotate,
    float = frame.float?.let { float ->
      {
        panel = null
        float()
      }
    },
    fill = {
      fills = zoom <= 1.01f
      zoomTo(if (fills) filling else 1f)
    },
  )

  Box(Modifier.fillMaxSize().background(Over.ground).onSizeChanged { whole = it }) {
    val beside = if (panel == null || frame.small) IntSize.Zero else taken
    Box(with(LocalDensity.current) { Modifier.fillMaxSize().padding(end = beside.width.toDp(), bottom = beside.height.toDp()) }.onSizeChanged { screen = it }) {
      picture()
      if (frame.small) return@Box
      aspect?.let { shape -> if (settings.glow && zoom == 1f && loaded && !soundOnly) Glow(shape.toFloat(), screen, !paused, frame::copy) }

      aspect?.let { shape ->
        if (settings.cutBars && crop == null && zoom == 1f && loaded && !soundOnly && panel == null) FindBars(video?.address, shape.toFloat(), screen, !paused, frame::copy, player::cut)
      }
    }
    if (frame.small) return@Box

    if (movingSubtitles) {
      MoveSubtitles(settings.subtitleLook, { look -> player.settings { it.copy(subtitleLook = look) } }) { movingSubtitles = false }
      return@Box
    }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { videoTouches { on } })

    if (waiting || (!loaded && trouble == null)) Waiting(video, Modifier.align(Alignment.Center))

    Signs(sign, if (faster) settings.holdSpeed else null, help != null && settings.helpWhenSkippingBack)

    AnimatedVisibility(controls && locked, Modifier.align(Alignment.BottomCenter), enter = appear, exit = vanish) {
      Unlock {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        locked = false
        look()
      }
    }

    // Without the pictures' place there would be no pictures: this is there all the time, seen or not. Only the start is left to the video
    if (previews) Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(evenCutout()).padding(horizontal = Space.xl).padding(bottom = Size.controls)) {
      PreviewCard(
        player.preview, target != null && trouble == null, previewReady, aspect?.toFloat() ?: (16f / 9f),
        target ?: 0L, duration, target?.let { Chapter.at(chapters, it) }?.takeIf { chapters.size > 1 }?.title,
      )
    }

    // Like the black bars of a cinema film: the picture between them stays as it is
    val showing = controls && !locked && panel == null
    AnimatedVisibility(
      showing && target == null, Modifier.align(Alignment.TopCenter),
      enter = appear + slideInVertically(tween(Motion.NORMAL)) { -it }, exit = vanish + slideOutVertically(tween(Motion.NORMAL)) { -it },
    ) {
      TopBar(video, Chapter.at(chapters, position.value)?.takeIf { chapters.size > 1 }?.title, frame::close, { panel = Panel.CHAPTERS }) {
        val speed by player.speed.collectAsState()
        val sleep by player.sleep.collectAsState()
        val loop by player.loop.collectAsState()
        // On a narrow screen the title needs its place
        val most = if (whole.width > whole.height) MOST_SHORTCUTS else 2
        settings.shortcuts.filter { it != Shortcut.FLOAT || doings.float != null }.filter { it != Shortcut.SNAPSHOT || (video?.hidden != true && !soundOnly) }.take(most).forEach { one ->
          val on = when (one) {
            Shortcut.SPEED -> speed != 1.0
            Shortcut.FILL -> doings.filled
            Shortcut.SOUND_ONLY -> soundOnly
            Shortcut.SLEEP -> sleep != null
            Shortcut.REPEAT -> loop != Player.Loop()
            Shortcut.PICTURE -> settings.picture != PictureLook()
            Shortcut.EQUALIZER -> settings.equalizer.any { it != 0 }
            else -> false
          }
          Tap(iconOf(one), nameOf(one), tint = if (on) colours.accent else Over.text) {
            touched++
            when (one) {
              Shortcut.SPEED -> panel = Panel.SPEED
              Shortcut.FILL -> doings.fill()
              Shortcut.LOCK -> doings.lock()
              Shortcut.ROTATE -> doings.rotate()
              Shortcut.FLOAT -> doings.float?.invoke()
              Shortcut.SNAPSHOT -> snapshot(context, player)
              Shortcut.SOUND_ONLY -> player.setSoundOnly(!soundOnly)
              Shortcut.SLEEP -> panel = Panel.SLEEP
              Shortcut.REPEAT -> panel = Panel.REPEAT
              Shortcut.BOOKMARKS -> panel = Panel.MARKS
              Shortcut.PICTURE -> panel = Panel.COLOURS
              Shortcut.EQUALIZER -> panel = Panel.EQUALIZER
            }
          }
        }
        if (settings.clock) ClockAndBattery()
      }
    }
    AnimatedVisibility(
      (showing || target != null) && !locked && trouble == null, Modifier.align(Alignment.BottomCenter),
      enter = appear + slideInVertically(tween(Motion.NORMAL)) { it }, exit = vanish + slideOutVertically(tween(Motion.NORMAL)) { it },
    ) {
      Controls(
        paused = paused, ended = ended, loaded = loaded, hasPrevious = player.previous != null, hasNext = player.next != null,
        onToggle = {
          player.toggle()
          touched++
        },
        onPrevious = player::playPrevious, onNext = player::playNext,
        onSubtitles = { panel = Panel.SUBTITLES }, onMore = { panel = Panel.MORE },
        now = clock(target ?: position.value),
        whole = if (settings.remaining) "−" + clock((duration - (target ?: position.value)).coerceAtLeast(0)) else clock(duration),
        onWhole = {
          touched++
          player.settings { it.copy(remaining = !it.remaining) }
        },
      ) { modifier ->
        Timeline(
          positionMs = target ?: position.value, durationMs = duration, chapters = chapters, dragging = target != null, loadedMs = loadedMs,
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
          modifier = modifier,
        )
      }
    }

    if (loaded && trouble == null && !locked && panel == null && target == null && !ended) {
      Offers(away, recap, skip, position, controls, player)
    }

    val line = if (learning && paused && !locked && panel == null && !ended && target == null) player.lineAt(position.value) else null
    LaunchedEffect(line != null) { player.showSubtitles(line == null) }
    if (line != null) {
      LineCard(line, player, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(evenCutout()).padding(horizontal = Space.xl).padding(bottom = if (controls) Size.controls + Space.s else Space.xl))
    }

    if (pictureless && trouble == null && panel == null) {
      Column(Modifier.align(Alignment.Center).padding(horizontal = Space.xxl).padding(bottom = Space.xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Icon(Glyphs.Headphones, null, Modifier.size(Size.play), tint = Over.muted)
        Text(video?.title.orEmpty(), color = Over.text, style = Type.title, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
      }
    } else if (soundOnly && loaded && trouble == null && !locked && panel == null && !ended) {
      Brief(Modifier.align(Alignment.Center), { player.setSoundOnly(false) }) {
        Icon(Glyphs.Headphones, null, Modifier.size(Size.icon), tint = Over.text)
        Text(tr("Sound only. Tap for the picture"), color = Over.text, style = Type.label.strong)
      }
    }

    trouble?.let { Trouble(video, it, barred, if (video?.streamed == true) player::again else null, player.next, player::playNext, frame::close) }

    val following = if (ended) player.followUp() else null
    if (following != null) UpNext(following, player::playNext, frame::close)

    PanelHost(
      panel,
      onClose = {
        panel = null
        touched++
      },
      onBack = panel?.behind?.let { behind -> { panel = behind } },
      onRoom = { taken = it },
    ) { which ->
      when (which) {
        Panel.SUBTITLES -> SubtitlesAndSound(player) { panel = it }
        Panel.MORE -> More(player, doings) { panel = it }
        Panel.LETTERS -> {
          SubtitleLetters {
            panel = null
            movingSubtitles = true
            player.findSubtitles()
          }
          SubtitleLanguages()
        }
        Panel.TIMING -> TimingPanel(player)
        Panel.EQUALIZER -> EqualizerSettings()
        Panel.COLOURS -> PictureColours()
        Panel.SHAPE -> ShapePanel(player, doings.filled, doings.fill)
        Panel.SPEED -> SpeedSettings(player)
        Panel.HABITS -> {
          PlayerHabits()
          Beginnings()
        }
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

private val appear = fadeIn(tween(Motion.NORMAL))
private val vanish = fadeOut(tween(Motion.QUICK))

/** Only shown for what takes long. Most videos are there before one would notice it. */
@Composable
private fun Waiting(video: Video?, modifier: Modifier) {
  var long by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(500)
    long = true
  }
  if (!long) return
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
    CircularProgressIndicator(Modifier.size(Size.touch), color = Over.text, trackColor = Over.rest, strokeWidth = Size.progress)
    if (video?.streamed == true) Text(tr("Loading"), Modifier.background(Over.bar, Radius.art).padding(horizontal = Space.s, vertical = Space.xs), color = Over.text, style = Type.label)
  }
}

/** Keeps a finger that misses a button from reaching the video below. */
private fun Modifier.solid() = background(Over.bar).pointerInput(Unit) { detectTapGestures { } }

@Composable
private fun ClockAndBattery() {
  val context = LocalContext.current
  val now by produceState("") {
    while (true) {
      val battery = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
      value = DateFormat.getTimeFormat(context).format(Date()) + if (battery in 0..100) " · $battery%" else ""
      delay(10_000)
    }
  }
  Text(now, Modifier.padding(horizontal = Space.s), color = Over.muted, style = Type.label, maxLines = 1)
}

/** [end] are the buttons that one picked for it. */
@Composable
private fun TopBar(video: Video?, chapter: String?, onClose: () -> Unit, onChapter: () -> Unit, end: @Composable () -> Unit) {
  val tidy = video?.tidy
  val episode = tidy?.isEpisode == true && tidy.title.isNotEmpty()
  Row(
    Modifier.fillMaxWidth().solid().windowInsetsPadding(evenCutout()).padding(Space.xs),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Tap(Glyphs.Back, tr("Back"), tint = Over.text, onClick = onClose)
    Column(Modifier.weight(1f)) {
      Text((if (episode) tidy?.title else video?.title).orEmpty(), color = Over.text, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (episode) Text(tidy?.number.orEmpty(), color = Over.muted, style = Type.caption, maxLines = 1)
    }
    if (chapter != null) {
      Box(
        Modifier.widthIn(max = Size.level).heightIn(min = Size.touch).clip(Radius.control).clickable(onClickLabel = tr("All chapters"), role = Role.Button, onClick = onChapter)
          .padding(horizontal = Space.m),
        contentAlignment = Alignment.CenterEnd,
      ) { Text(chapter, color = Over.muted, style = Type.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    end()
  }
}

/** Five things at most: subtitles, the video before, play, the next one, and everything else. */
@Composable
private fun Controls(
  paused: Boolean, ended: Boolean, loaded: Boolean, hasPrevious: Boolean, hasNext: Boolean,
  onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onSubtitles: () -> Unit, onMore: () -> Unit,
  now: String, whole: String, onWhole: () -> Unit, timeline: @Composable (Modifier) -> Unit,
) {
  Column(Modifier.fillMaxWidth().solid().windowInsetsPadding(evenCutout()).padding(top = Space.xs, bottom = Space.xs)) {
    Box(Modifier.fillMaxWidth().padding(horizontal = Space.xs)) {
      Tap(Glyphs.Subtitles, tr("Subtitles and sound"), Modifier.align(Alignment.CenterStart), Over.text, onSubtitles)
      Row(Modifier.align(Alignment.Center).heightIn(min = Size.play), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
        if (hasPrevious || hasNext) Beside(Glyphs.Previous, tr("Previous video"), hasPrevious, onPrevious)
        if (loaded) {
          PlayButton(
            if (ended) Glyphs.Replay else if (paused) Glyphs.Play else Glyphs.Pause, if (ended) tr("Play again") else if (paused) tr("Play") else tr("Pause"), onClick = onToggle,
          )
        } else {
          Spacer(Modifier.size(Size.play))
        }
        if (hasPrevious || hasNext) Beside(Glyphs.Next, tr("Next video"), hasNext, onNext)
      }
      Tap(Glyphs.More, tr("More"), Modifier.align(Alignment.CenterEnd), Over.text, onMore)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      Text(now, Modifier.widthIn(min = Size.time), color = Over.text, style = Type.label)
      timeline(Modifier.weight(1f))
      Box(
        Modifier.widthIn(min = Size.time).heightIn(min = Size.touch).clip(Radius.control).clickable(onClickLabel = tr("Switch between remaining time and length"), role = Role.Button, onClick = onWhole),
        contentAlignment = Alignment.CenterEnd,
      ) { Text(whole, color = Over.muted, style = Type.label, textAlign = TextAlign.End, maxLines = 1) }
    }
  }
}

/** Its place stays when there is nothing before or after, so that play stays in the middle. */
@Composable
private fun Beside(icon: ImageVector, text: String, there: Boolean, onClick: () -> Unit) {
  if (there) Tap(icon, text, tint = Over.text, onClick = onClick) else Spacer(Modifier.size(Size.touch))
}

/** Something short on top of the video. */
@Composable
private fun Brief(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
  Row(
    modifier.clip(Radius.control).background(Over.bar).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
      .heightIn(min = Size.touch).padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) { content() }
}

@Composable
private fun BoxScope.Signs(sign: Sign?, faster: Double?, helping: Boolean) {
  val above = Modifier.align(Alignment.TopCenter).padding(top = Space.xl)
  when (sign) {
    is Sign.Level -> Brief(above) {
      Icon(sign.icon, null, Modifier.size(Size.icon), tint = Over.text)
      Box(Modifier.width(Size.level).height(Size.progress).background(Over.rest)) {
        Box(Modifier.fillMaxWidth(sign.part.coerceAtMost(1f)).height(Size.progress).background(Over.text))
        // Louder than the phone goes by itself
        if (sign.part > 1f) Box(Modifier.fillMaxWidth(sign.part - 1f).height(Size.progress).background(colours.error))
      }
      Text("${(sign.part * 100).roundToInt()}", Modifier.widthIn(min = Space.xxl), color = Over.text, style = Type.label.strong, textAlign = TextAlign.End)
    }
    is Sign.Skipped -> Brief(Modifier.align(if (sign.side < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = Size.touch)) {
      Icon(if (sign.side < 0) Glyphs.Rewind else Glyphs.Forward, null, Modifier.size(Size.icon), tint = Over.text)
      Text("${sign.seconds} s", color = Over.text, style = Type.title)
    }
    null -> if (faster != null || helping) {
      Brief(above) {
        Icon(if (faster != null) Glyphs.Forward else Glyphs.Subtitles, null, Modifier.size(Size.icon), tint = Over.text)
        Text(if (faster != null) tr("{0} while you hold", times(faster)) else tr("Subtitles for this part"), color = Over.text, style = Type.label.strong)
      }
    }
  }
}

/** One button in the corner, for what may be wanted right now. Never two. */
@Composable
private fun BoxScope.Offers(away: Player.Away?, recap: Long?, skippable: Skip?, position: State<Long>, raised: Boolean, player: Player) {
  val fresh by remember(skippable) { derivedStateOf { skippable != null && position.value - skippable.startMs < 10_000 } }
  val skip = skippable?.takeIf { raised || fresh }
  val text = when {
    recap != null -> tr("Back to where I was")
    away != null -> trn(away.days, "Yesterday. Where was I?", "{0} days ago. Where was I?")
    skip != null -> tr(skip.label)
    else -> return
  }
  Solid(
    text,
    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(evenCutout()).padding(end = Space.l, bottom = if (raised) Size.controls + Space.l else Space.xxl),
    if (recap == null && away != null) Glyphs.Replay else Glyphs.Next,
  ) {
    if (recap != null) player.endRecap() else if (away != null) player.replayLastMinute() else if (skip != null) player.skip(skip)
  }
}

@Composable
private fun Unlock(onUnlock: () -> Unit) {
  Row(
    Modifier.padding(bottom = Space.xxl).clip(Radius.control).background(Over.bar)
      .combinedClickable(onLongClickLabel = tr("Unlock the screen"), onLongClick = onUnlock, onClick = {}).heightIn(min = Size.touch).padding(horizontal = Space.l),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Icon(Glyphs.Lock, null, Modifier.size(Size.icon), tint = Over.text)
    Text(tr("Hold to unlock"), color = Over.text, style = Type.label.strong)
  }
}

/** Why there is no video, and what one can do. */
@Composable
private fun BoxScope.Trouble(video: Video?, text: String, hidden: Boolean, onAgain: (() -> Unit)?, next: Video?, onNext: () -> Unit, onClose: () -> Unit) {
  val context = LocalContext.current
  // Android took the permission back in the meantime
  val barred = video?.uri?.authority == "media" && !Library.mayRead(context)
  Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
    if (hidden) {
      Instead(
        Glyphs.Lock, tr("Android hides this file from Mira."), detail = tr("Apps only get to see the kinds of video that Android knows itself. Allow “access to all files” once, and Mira plays this one too."),
        action = tr("Allow it"),
      ) { runCatching { context.startActivity(allFilesPage(context.packageName)) } }
    } else if (barred) {
      Instead(Glyphs.Lock, tr("Mira isn't allowed to see your videos."), detail = tr("In the settings, open “Permissions” and allow “Photos and videos”."), action = tr("Open settings")) {
        runCatching { context.startActivity(appPage(context.packageName)) }
      }
    } else {
      Instead(Glyphs.Error, text, action = if (onAgain != null) tr("Try again") else tr("Go back"), onAction = onAgain ?: onClose)
    }
    if (onAgain != null || barred || hidden) Quiet(tr("Go back"), onClick = onClose) else if (next != null) Quiet(tr("Play the next one"), onClick = onNext)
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
    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(evenCutout()).padding(end = Space.l, start = Space.l, bottom = Size.controls + Space.l)
      .widthIn(max = Size.panel).clip(Radius.control).background(colours.raised).padding(Space.l),
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Text(tr("Next in {0}", left), color = colours.muted, style = Type.label)
    Text(next.title, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
    FlowRow(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
      Solid(tr("Play now"), icon = Glyphs.Play, plays = true, onClick = onPlay)
      Quiet(tr("Stay here")) { wait = false }
      Quiet(tr("Go back"), onClick = onClose)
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
        place = (place + pan.y / size.height * 100).coerceIn(SubtitleLook.TOP - 5f, 100f)
        change(now.copy(position = place.roundToInt(), scale = (now.scale * zoom).coerceIn(0.4, 3.0)))
      }
    },
  )
  Row(
    Modifier.align(Alignment.TopCenter).fillMaxWidth().solid().windowInsetsPadding(evenCutout()).padding(horizontal = Space.l, vertical = Space.xs),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
  ) {
    Text(tr("Drag them up or down. Pinch to resize."), Modifier.weight(1f), color = Over.text, style = Type.label)
    Quiet(tr("Reset")) {
      place = 100f
      onChange(look.copy(position = 100, scale = 1.0))
    }
    Solid(tr("Done"), onClick = onDone)
  }
}

/** The camera is only on one side. Kept clear on both, so that the play button stays in the middle of the video. */
@Composable
internal fun evenCutout(): WindowInsets {
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val cut = WindowInsets.displayCutout
  val side = maxOf(cut.getLeft(density, direction), cut.getRight(density, direction))
  return WindowInsets(left = side, top = cut.getTop(density), right = side, bottom = cut.getBottom(density))
}
