package com.mira.player.player

import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.data.PictureLook
import com.mira.player.data.Settings
import com.mira.player.data.Shortcut
import com.mira.player.data.Skip
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Video
import com.mira.player.tr
import com.mira.player.trn
import com.mira.player.ui.Beginnings
import com.mira.player.ui.EqualizerSettings
import com.mira.player.ui.GestureSketch
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Hold
import com.mira.player.ui.Instead
import com.mira.player.ui.MOST_SHORTCUTS
import com.mira.player.ui.Motion
import com.mira.player.ui.Name
import com.mira.player.ui.Over
import com.mira.player.ui.PictureColours
import com.mira.player.ui.PlayButton
import com.mira.player.ui.PlayerHabits
import com.mira.player.ui.Quiet
import com.mira.player.ui.Radius
import com.mira.player.ui.Size
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.SubtitleLanguages
import com.mira.player.ui.SubtitleLetters
import com.mira.player.ui.Tap
import com.mira.player.ui.Thumb
import com.mira.player.ui.Type
import com.mira.player.ui.allFilesPage
import com.mira.player.ui.appPage
import com.mira.player.ui.atMost
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.iconOf
import com.mira.player.ui.magnetic
import com.mira.player.ui.nameOf
import com.mira.player.ui.strong
import com.mira.player.ui.times
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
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

  /** From a keyboard. While [typing], keys belong to what is open over the video. */
  val pressed: SharedFlow<Pair<Press, Int>>
  var typing: Boolean
}

/** What is shown for a moment because of a gesture. */
private sealed interface Sign {
  data class Level(val icon: ImageVector, val part: Float) : Sign
  data class Skipped(val side: Int, val seconds: Int) : Sign
  data class Zoomed(val zoom: Float) : Sign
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

  /** From where one came to a panel, so that its arrow leads back there. */
  val ways = remember { mutableStateMapOf<Panel, Panel>() }
  fun open(one: Panel) {
    panel.let { from -> if (from != null) ways[one] = from else ways.remove(one) }
    panel = one
  }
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

  /** The video has all of it, always. Panels lie on top: a picture that changes its size would stutter each time. */
  var screen by remember { mutableStateOf(IntSize.Zero) }

  /** How high what stands at the bottom is: the timeline, its times and its buttons. */
  var foot by remember { mutableIntStateOf(0) }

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
  // The phone was turned
  LaunchedEffect(filling) { if (fills) zoomTo(filling) }

  // When the phone stands and the picture leaves room for it, the player is a page: the picture is a card on it, and the buttons are below
  val density = LocalDensity.current
  val cut = WindowInsets.displayCutout.getTop(density)
  val stands = screen.height > screen.width && !frame.small
  val changed by player.shape.collectAsState()
  val proper = aspect?.toFloat() ?: video?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toFloat() / it.height } ?: (16f / 9f)
  val high = if (screen.width == 0) 0f else minOf(screen.height.toFloat(), screen.width / proper)
  val page = with(density) { stands && !learning && !changed.stretched && maxOf(cut + Size.button.toPx(), (screen.height * (1f - SHEET) - high) / 2f) + high + Size.deck.toPx() <= screen.height }

  // A panel comes up from below when the phone stands. The picture goes up into what is left, so that one sees what one changes. On a page
  // it is there from the beginning, and nothing has to move
  val lifted = panel != null && stands
  val lift by animateFloatAsState(
    if (!lifted && !page) 0f else {
      val spare = screen.height - high
      val least = if (page) cut + with(density) { Size.button.toPx() } else cut.toFloat()
      if (spare < 2f) 0f else (maxOf(least, (screen.height * (1f - SHEET) - high) / 2f) * 2f / spare - 1f).coerceIn(-1f, 0f)
    },
    if (page) snap() else tween(Motion.SLOW), label = "lift",
  )
  LaunchedEffect(lift) { player.lift(lift) }
  /** Where the picture is on the page. */
  val top = (screen.height - high) / 2f * (1f + lift)
  val paged = page && zoom == 1f

  // Subtitles stay clear of the buttons, and of the panel
  val inBars = !settings.glow && settings.subtitleLook.inBars
  val highest = when {
    page -> if (!inBars) 100 else ((top + high) / screen.height * 100).roundToInt() + if (controls && !locked || panel != null) -1 else 9
    lifted -> if (inBars) 42 else 100
    controls && !locked && panel == null -> 72
    else -> 100
  }
  LaunchedEffect(highest) { player.raiseSubtitles(highest) }

  /** How it was before a finger came down, in case it was the first of two. */
  var before by remember { mutableStateOf<Triple<Float, Float, Float>?>(null) }
  fun remembered() {
    if (before == null) before = Triple(frame.brightness, frame.volume, player.boost.value)
  }

  fun fill() {
    fills = zoom <= 1.01f
    zoomTo(if (fills) filling else 1f)
  }

  fun skipBy(side: Int) {
    val seconds = App.app.settings.now.skipSeconds
    player.skip(side * seconds)
    val before = (sign as? Sign.Skipped)?.takeIf { it.side == side }?.seconds ?: 0
    sign = Sign.Skipped(side, before + seconds)
  }

  var hovered by remember { mutableLongStateOf(0L) }
  val touches = object : Touches {
    override val zoomed get() = zoom > 1.02f && !fills && !locked

    override fun undo() {
      hold(false)
      before?.let { (brightness, volume, boost) ->
        if (frame.brightness != brightness) frame.brightness = brightness
        if (player.boost.value != boost) player.setBoost(boost)
        if (frame.volume != volume) frame.volume = volume
      }
      before = null
      sign = null
      swiped = 0f
      if (target != null) {
        target = null
        player.preview.show(null)
      }
    }

    override fun tap(mouse: Boolean) {
      if (mouse && !locked) {
        player.toggle()
        look()
      } else if (controls) {
        controls = false
      } else {
        look()
      }
    }

    override fun hover() {
      // Not for each step of it
      if (!controls || System.currentTimeMillis() - hovered > 500) {
        hovered = System.currentTimeMillis()
        look()
      }
    }

    override fun wheel(by: Float) {
      if (!locked) volumeBy(by * 0.04f)
    }

    override fun menu() {
      if (!locked) open(Panel.MORE)
    }

    override fun doubleTap(side: Int, mouse: Boolean) {
      if (locked) return
      if (mouse) return fill()
      if (!settings.doubleTap) return tap(false)
      haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
      if (side == 0) player.toggle() else skipBy(side)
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
      remembered()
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
      val was = zoom
      zoomTo(zoom * by, shift)
      if (zoom == was) return
      // One feels where the black bars are gone
      if (filling > 1.02f && (was < filling) != (zoom < filling)) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
      sign = Sign.Zoomed(zoom)
    }

    override fun lifted() {
      full = false
      before = null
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

  LaunchedEffect(panel, movingSubtitles) { frame.typing = panel != null || movingSubtitles }
  LaunchedEffect(Unit) {
    frame.pressed.collect { (press, tenth) ->
      if (locked) return@collect look()
      look()
      when (press) {
        Press.TOGGLE -> player.toggle()
        Press.BACK -> skipBy(-1)
        Press.ON -> skipBy(1)
        Press.LOUDER -> on.wheel(1f)
        Press.QUIETER -> on.wheel(-1f)
        Press.FILL -> fill()
        Press.SUBTITLES -> {
          val all = player.tracks.value.filter { it.kind == TrackKind.SUBTITLES }
          player.chooseSubtitles(if (all.any { it.selected }) null else all.firstOrNull()?.id)
        }
        Press.NEXT -> if (player.next != null) player.playNext()
        Press.PREVIOUS -> if (player.previous != null) player.playPrevious()
        Press.SLOWER -> player.setSpeed((player.speed.value - 0.25).coerceAtLeast(0.25))
        Press.FASTER -> player.setSpeed((player.speed.value + 0.25).coerceAtMost(4.0))
        Press.TENTH -> player.durationMs.value.takeIf { it > 0 }?.let { player.seekTo(it * tenth / 10) }
        Press.CLOSE -> frame.close()
      }
    }
  }

  val context = LocalContext.current
  val doings = Doings(
    filled = fills,
    lock = {
      panel = null
      locked = true
      look()
    },
    rotate = {
      panel = null
      frame.rotate()
    },
    float = frame.float?.let { float ->
      {
        panel = null
        float()
      }
    },
    fill = ::fill,
  )

  Box(Modifier.fillMaxSize().background(Over.ground).onSizeChanged { screen = it }) {
    picture()
    if (frame.small) return@Box
    aspect?.let { shape ->
      if (settings.glow && zoom == 1f && loaded && !soundOnly && (page || !lifted && lift == 0f)) Glow(shape.toFloat(), screen, lift, !paused, frame::copy)
      if (settings.cutBars && crop == null && zoom == 1f && loaded && !soundOnly && panel == null) FindBars(video?.address, shape.toFloat(), screen, lift, !paused, frame::copy, player::cut)
    }

    if (movingSubtitles) {
      MoveSubtitles(settings.subtitleLook, { look -> player.settings { it.copy(subtitleLook = look) } }) { movingSubtitles = false }
      return@Box
    }

    val showing = controls && !locked && panel == null
    val onlyHeard = soundOnly && !pictureless && loaded && trouble == null && !locked && panel == null && !ended
    val steering = (showing || target != null) && !locked && trouble == null
    val line = if (learning && paused && !locked && panel == null && !ended && target == null) player.lineAt(position.value) else null
    LaunchedEffect(line != null) { player.showSubtitles(line == null) }

    // Everything on the video lies in what listens to the fingers. So a pinch is a pinch even where one of them lands on a button
    Box(Modifier.fillMaxSize().pointerInput(Unit) { videoTouches { on } }.pointerInput(Unit) { mouse { on } }) {
      // On a page all but the picture is covered, in the colours of the film. Else the whole video gets darker
      AnimatedVisibility(showing || target != null, enter = appear, exit = vanish) { if (paged) Page(top, high) else Box(Modifier.fillMaxSize().background(Over.dim)) }

      // What belongs onto the picture stays there, wherever that is
      Box(if (paged) Modifier.offset { IntOffset(0, top.roundToInt()) }.fillMaxWidth().height(with(density) { high.toDp() }) else Modifier.fillMaxSize()) {
        if (paged && loaded && trouble == null && (pictureless || soundOnly)) video?.let { Thumb(it, Modifier.fillMaxSize(), large = true) }
        if (waiting || (!loaded && trouble == null)) Waiting(video, Modifier.align(Alignment.Center))
        if (paged && onlyHeard && sign == null) OnlySound(Modifier.align(Alignment.TopCenter).padding(top = Space.l)) { player.setSoundOnly(false) }
        Signs(sign, if (faster) settings.holdSpeed else null, help != null && settings.helpWhenSkippingBack, paged)
      }

      AnimatedVisibility(controls && locked, Modifier.align(Alignment.BottomCenter), enter = appear, exit = vanish) {
        Unlock {
          locked = false
          look()
        }
      }

      // Without the pictures' place there would be no pictures: this is there all the time, seen or not. Only the start is left to the video
      if (previews) Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(evenCutout()).padding(horizontal = Space.xl).padding(bottom = with(density) { foot.toDp() } + Space.s)) {
        PreviewCard(
          player.preview, target != null && trouble == null, previewReady, aspect?.toFloat() ?: (16f / 9f),
          target ?: 0L, duration, target?.let { Chapter.at(chapters, it) }?.takeIf { chapters.size > 1 }?.title,
        )
      }

      val chapter = Chapter.at(chapters, position.value)?.takeIf { chapters.size > 1 }?.title
      AnimatedVisibility(
        showing && target == null, Modifier.align(Alignment.TopCenter),
        enter = appear + slideInVertically(tween(Motion.NORMAL)) { -it / 2 }, exit = vanish + slideOutVertically(tween(Motion.NORMAL)) { -it / 2 },
      ) {
        TopBar(video.takeIf { !paged }, chapter, frame::close, { open(Panel.CHAPTERS) }) {
          if (settings.clock) ClockAndBattery()
          if (stands) Tap(Glyphs.Rotate, tr("Rotate"), tint = Over.text, onClick = frame::rotate) else Tap(Glyphs.Fill, tr("Fill"), tint = if (fills) colours.accent else Over.text, onClick = ::fill)
        }
      }

      val keys: @Composable () -> Unit = {
        Keys(
          paused, ended, loaded, settings.skipSeconds, player.previous?.let { { player.playPrevious() } }, player.next?.let { { player.playNext() } }, player.previous != null || player.next != null,
          {
            touched++
            player.skip(it * settings.skipSeconds)
          },
        ) {
          player.toggle()
          touched++
        }
      }
      if (paged) {
        AnimatedVisibility(showing && target == null && trouble == null, Modifier.align(Alignment.BottomCenter), enter = appear, exit = vanish) {
          Column(Modifier.fillMaxWidth().height(with(density) { (screen.height - top - high).toDp() }).padding(bottom = with(density) { foot.toDp() }), horizontalAlignment = Alignment.CenterHorizontally) {
            Title(video, chapter, Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.l), large = true) { open(Panel.CHAPTERS) }
            Box(Modifier.weight(1f).solid(), contentAlignment = Alignment.Center) { keys() }
          }
        }
      } else {
        // Above the words one can tap, when there are any
        AnimatedVisibility(showing && steering && target == null, Modifier.align(BiasAlignment(0f, if (line != null) -0.55f else 0f)), enter = appear + scaleIn(Motion.spring(), 0.85f), exit = vanish) { keys() }
      }
      AnimatedVisibility(
        steering, Modifier.align(Alignment.BottomCenter),
        enter = appear + slideInVertically(tween(Motion.NORMAL)) { it / 2 }, exit = vanish + slideOutVertically(tween(Motion.NORMAL)) { it / 2 },
      ) {
        // Words beside the buttons where there is room for them
        val wide = screen.width > screen.height && with(density) { screen.width.toDp() } >= Size.words
        Below(
          paged,
          now = clock(target ?: position.value),
          whole = if (settings.remaining) "−" + clock((duration - (target ?: position.value)).coerceAtLeast(0)) else clock(duration),
          onWhole = {
            touched++
            player.settings { it.copy(remaining = !it.remaining) }
          },
          Modifier.onSizeChanged { foot = it.height },
          timeline = {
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
              rest = if (paged) colours.high else Over.rest,
            )
          },
          buttons = if (settings.kids.on) null else {
            {
              val how = if (paged) Way.BELOW else if (wide) Way.BESIDE else Way.ALONE
              Act(Glyphs.Subtitles, tr("Subtitles"), how) { open(Panel.SUBTITLES) }
              Act(Glyphs.Volume, tr("Sound"), how) { open(Panel.SOUND) }
              Shortcuts(player, doings, how, ::open) { touched++ }
              Act(Glyphs.Options, tr("More"), how) { open(Panel.MORE) }
            }
          },
        )
      }

      if (showing && zoom > 1.02f && !fills && target == null && sign == null) {
        Brief(Modifier.align(Alignment.TopCenter).windowInsetsPadding(evenCutout()).padding(top = Size.play), { zoomTo(1f) }) {
          Icon(Glyphs.Fill, null, Modifier.size(Size.icon), tint = Over.text)
          Text(tr("Show the whole picture"), color = Over.text, style = Type.label.strong)
        }
      }

      if (loaded && trouble == null && !locked && panel == null && target == null && !ended) {
        Box(if (paged) Modifier.fillMaxWidth().height(with(density) { (top + high).toDp() }) else Modifier.fillMaxSize()) { Offers(away, recap, skip, position, controls, if (paged) Space.l else if (controls) with(density) { foot.toDp() } else Space.xxl, player) }
      }

      if (line != null) {
        LineCard(line, player, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(evenCutout()).padding(horizontal = Space.xl).padding(bottom = if (controls) with(density) { foot.toDp() } + Space.s else Space.xl))
      }

      if (paged) {
        // The page shows its picture
      } else if (pictureless && trouble == null && panel == null) {
        // The buttons are in the same place, and then the name is at the top
        if (!showing) Column(Modifier.align(Alignment.Center).padding(horizontal = Space.xxl).padding(bottom = Space.xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
          Icon(Glyphs.Headphones, null, Modifier.size(Size.play), tint = Over.muted)
          Text(video?.title.orEmpty(), color = Over.text, style = Type.title, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
      } else if (onlyHeard) {
        OnlySound(Modifier.align(Alignment.TopCenter).windowInsetsPadding(evenCutout()).padding(top = Size.play + Space.s)) { player.setSoundOnly(false) }
      }

      trouble?.let { Trouble(video, it, barred, if (video?.streamed == true) player::again else null, player.next, player::playNext, frame::close) }

      val following = if (ended) player.followUp() else null
      if (following != null) UpNext(following, with(density) { foot.toDp() } + Space.s, player::playNext, frame::close)
    }

    if (!settings.guided && loaded && trouble == null && panel == null) Guide(settings, player) { player.settings { it.copy(guided = true) } }

    PanelHost(
      panel,
      onClose = {
        panel = null
        touched++
      },
      onBack = panel?.let(ways::get)?.let { behind -> { panel = behind } },
      behind = { it?.let(ways::get) },
    ) { which ->
      when (which) {
        Panel.SUBTITLES -> SubtitleChoice(player, ::open)
        Panel.SOUND -> SoundChoice(player, ::open)
        Panel.MORE -> More(player, doings, ::open)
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
        Panel.HEARD -> HeardPanel(player)
        Panel.TOGETHER -> TogetherPanel()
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

/** Everything around the picture. The picture's corners get round by it, and it loses a hair at its edges, which nobody sees. */
@Composable
private fun Page(top: Float, high: Float) {
  val ground = colours.background
  val side = Space.s
  val round = Space.xl + Space.xs
  Canvas(Modifier.fillMaxSize()) {
    val x = side.toPx()
    // As much lost above and below as at the sides, for its shape
    val y = x * high / size.width
    val whole = Path().apply {
      fillType = PathFillType.EvenOdd
      addRect(Rect(Offset.Zero, size))
      addRoundRect(RoundRect(Rect(x, top + y, size.width - x, top + high - y), CornerRadius(round.toPx())))
    }
    drawPath(whole, ground)
  }
}

/** So much of a standing screen a page from below takes at most. */
internal const val SHEET = 0.55f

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
  // Around the play button, which may be there or not
  Box(modifier, contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.size(Size.playRing), color = Over.text, trackColor = Over.rest, strokeWidth = Size.progress)
    if (video?.streamed == true) {
      Text(tr("Loading"), Modifier.padding(top = Size.playRing * 1.6f).background(Over.bar, Radius.mark).padding(horizontal = Space.s, vertical = Space.xs), color = Over.text, style = Type.label)
    }
  }
}

/** Keeps a finger that misses a button from hiding all of them. */
private fun Modifier.solid() = pointerInput(Unit) { detectTapGestures { } }

@Composable
private fun ClockAndBattery() {
  val context = LocalContext.current
  val life = LocalLifecycleOwner.current.lifecycle
  val now by produceState("") {
    life.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        val battery = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        value = DateFormat.getTimeFormat(context).format(Date()) + if (battery in 0..100) " · $battery%" else ""
        delay(10_000)
      }
    }
  }
  Text(now, Modifier.padding(horizontal = Space.s), color = Over.muted, style = Type.label, maxLines = 1)
}

/** The way out, and where one is. */
@Composable
private fun TopBar(video: Video?, chapter: String?, onClose: () -> Unit, onChapter: () -> Unit, end: @Composable () -> Unit) {
  Row(
    Modifier.fillMaxWidth().solid().windowInsetsPadding(evenCutout()).padding(horizontal = Space.m, vertical = Space.xs),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Tap(Glyphs.Down, tr("Back"), tint = Over.text, onClick = onClose)
    if (video != null) Title(video, chapter, Modifier.weight(1f), large = false, onChapter) else Spacer(Modifier.weight(1f))
    end()
  }
}

/** The film, or the episode and the chapter. A tap on it shows all chapters. */
@Composable
private fun Title(video: Video?, chapter: String?, modifier: Modifier, large: Boolean, onChapter: () -> Unit) {
  val tidy = video?.tidy
  val episode = tidy?.isEpisode == true && tidy.title.isNotEmpty()
  Column(
    modifier.clip(Radius.art).then(if (chapter != null) Modifier.clickable(onClickLabel = tr("All chapters"), role = Role.Button, onClick = onChapter) else Modifier)
      .heightIn(min = Size.touch).padding(horizontal = Space.s),
    verticalArrangement = Arrangement.Center,
  ) {
    Text((if (episode) tidy?.title else video?.title).orEmpty(), color = Over.text, style = if (large) Type.title else Type.body.strong, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
    val where = listOfNotNull(tidy?.number?.takeIf { episode }, chapter).joinToString(" · ").ifEmpty { video?.folder.orEmpty() }
    if (where.isNotEmpty()) Text(where, color = if (large) colours.muted else Over.muted, style = Type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** What everybody looks for first: back a little, play, on a little, and at the sides the videos before and after. */
@Composable
private fun Keys(paused: Boolean, ended: Boolean, loaded: Boolean, seconds: Int, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, several: Boolean, onSkip: (Int) -> Unit, onToggle: () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
    if (several) Beside(Glyphs.Previous, tr("Previous video"), onPrevious)
    Jump(Glyphs.back(seconds), seconds, tr("Back {0} seconds", seconds)) { onSkip(-1) }
    if (loaded) {
      PlayButton(
        if (ended) Glyphs.Replay else if (paused) Glyphs.Play else Glyphs.Pause, if (ended) tr("Play again") else if (paused) tr("Play") else tr("Pause"), size = Size.playLarge, runs = !paused && !ended, onClick = onToggle,
      )
    } else {
      Spacer(Modifier.size(Size.playLarge))
    }
    Jump(Glyphs.on(seconds), seconds, tr("On {0} seconds", seconds)) { onSkip(1) }
    if (several) Beside(Glyphs.Next, tr("Next video"), onNext)
  }
}

@Composable
private fun Jump(icon: ImageVector, seconds: Int, text: String, onClick: () -> Unit) {
  Column(
    Modifier.magnetic().size(Size.play).clip(Radius.play).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = text },
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
  ) {
    Icon(icon, null, Modifier.size(Size.iconLarge), tint = Over.text)
    // Most icons have the number in them
    if (icon == Glyphs.Rewind || icon == Glyphs.Forward) Text("$seconds s", color = Over.text, style = Type.caption.atMost(1.3f).strong)
  }
}

/** The timeline with its times, and what one may want while watching: below it on a page, and above it on a video. Everything else is under “More”. */
@Composable
private fun Below(paged: Boolean, now: String, whole: String, onWhole: () -> Unit, modifier: Modifier, timeline: @Composable () -> Unit, buttons: (@Composable RowScope.() -> Unit)?) {
  Column(modifier.fillMaxWidth().solid().windowInsetsPadding(evenCutout()).padding(bottom = if (paged) Space.l else Space.xs)) {
    if (!paged && buttons != null) Row(Modifier.fillMaxWidth().padding(horizontal = Space.m), Arrangement.End, Alignment.CenterVertically, buttons)
    Box(Modifier.padding(horizontal = Space.xl)) { timeline() }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl).heightIn(min = Space.xxl), verticalAlignment = Alignment.CenterVertically) {
      Text(now, Modifier.weight(1f), color = Over.text, style = Type.label.strong)
      Box(
        Modifier.clip(Radius.play).clickable(onClickLabel = tr("Switch between remaining time and length"), role = Role.Button, onClick = onWhole).widthIn(min = Size.time).heightIn(min = Space.xxl),
        contentAlignment = Alignment.CenterEnd,
      ) { Text(whole, color = Over.text, style = Type.label.strong, textAlign = TextAlign.End, maxLines = 1) }
    }
    if (paged && buttons != null) Row(Modifier.padding(start = Space.m, end = Space.m, top = Space.s).fillMaxWidth().clip(Radius.control).background(colours.raised).padding(horizontal = Space.s, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically, content = buttons)
  }
}

/** Where a button has its name. */
private enum class Way { ALONE, BESIDE, BELOW }

@Composable
private fun RowScope.Act(icon: ImageVector, text: String, how: Way, on: Boolean = false, says: String = text, onClick: () -> Unit) {
  val ink = if (on) colours.accent else Over.text
  when (how) {
    Way.ALONE -> Tap(icon, says, tint = ink, onClick = onClick)
    Way.BESIDE -> Row(
      Modifier.magnetic().heightIn(min = Size.touch).clip(Radius.play).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = says }.padding(horizontal = Space.m),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
      Icon(icon, null, Modifier.size(Size.icon), tint = ink)
      Text(text, color = ink, style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Way.BELOW -> Column(
      Modifier.weight(1f).magnetic().heightIn(min = Size.play).clip(Radius.art).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = says },
      Arrangement.spacedBy(Space.xs, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
      Icon(icon, null, Modifier.size(Size.icon), tint = ink)
      Name(text, ink, style = Type.caption.atMost(1.2f))
    }
  }
}

/** Those that one picked in the settings. */
@Composable
private fun RowScope.Shortcuts(player: Player, doings: Doings, how: Way, onOpen: (Panel) -> Unit, onTouch: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsState()
  val video by player.video.collectAsState()
  val soundOnly by player.soundOnly.collectAsState()
  val speed by player.speed.collectAsState()
  val sleep by player.sleep.collectAsState()
  val loop by player.loop.collectAsState()
  val hearts by App.app.hearts.flow.collectAsState()
  val offered = settings.shortcuts.filter { it != Shortcut.FLOAT || doings.float != null }.filter { it != Shortcut.SNAPSHOT || (video?.hidden != true && !soundOnly) }
    // The list of favourites isn't locked
    .filter { it != Shortcut.FAVOURITE || video?.hidden != true }
  offered.take(MOST_SHORTCUTS).forEach { one ->
    val on = when (one) {
      Shortcut.SPEED -> speed != 1.0
      Shortcut.FILL -> doings.filled
      Shortcut.SOUND_ONLY -> soundOnly
      Shortcut.SLEEP -> sleep != null
      Shortcut.REPEAT -> loop != Player.Loop()
      Shortcut.PICTURE -> settings.picture != PictureLook()
      Shortcut.EQUALIZER -> settings.equalizer.any { it != 0 }
      Shortcut.FAVOURITE -> video?.key in hearts
      else -> false
    }
    Act(iconOf(one), if (one == Shortcut.SPEED && on) times(speed) else nameOf(one), how, on, nameOf(one)) {
      onTouch()
      when (one) {
        Shortcut.SPEED -> onOpen(Panel.SPEED)
        Shortcut.FILL -> doings.fill()
        Shortcut.LOCK -> doings.lock()
        Shortcut.ROTATE -> doings.rotate()
        Shortcut.FLOAT -> doings.float?.invoke()
        Shortcut.SNAPSHOT -> snapshot(context, player)
        Shortcut.SOUND_ONLY -> player.setSoundOnly(!soundOnly)
        Shortcut.SLEEP -> onOpen(Panel.SLEEP)
        Shortcut.REPEAT -> onOpen(Panel.REPEAT)
        Shortcut.BOOKMARKS -> onOpen(Panel.MARKS)
        Shortcut.PICTURE -> onOpen(Panel.COLOURS)
        Shortcut.EQUALIZER -> onOpen(Panel.EQUALIZER)
        Shortcut.FAVOURITE -> video?.let(App.app::heart)
      }
    }
  }
}

/** Its place stays when there is nothing before or after, so that the play button stays in the middle. */
@Composable
private fun Beside(icon: ImageVector, text: String, onClick: (() -> Unit)?) {
  if (onClick != null) Tap(icon, text, tint = Over.text, onClick = onClick) else Spacer(Modifier.size(Size.touch))
}

/** Something short on top of the video. */
@Composable
private fun Brief(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
  Row(
    modifier.clip(Radius.play).background(Over.bar).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
      .heightIn(min = Size.touch).padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) { content() }
}

@Composable
private fun OnlySound(modifier: Modifier, onClick: () -> Unit) = Brief(modifier, onClick) {
  Icon(Glyphs.Headphones, null, Modifier.size(Size.icon), tint = Over.text)
  Text(tr("Sound only. Tap for the picture"), color = Over.text, style = Type.label.strong)
}

@Composable
private fun BoxScope.Signs(sign: Sign?, faster: Double?, helping: Boolean, paged: Boolean) {
  val above = Modifier.align(Alignment.TopCenter).then(if (paged) Modifier.padding(top = Space.l) else Modifier.windowInsetsPadding(evenCutout()).padding(top = Size.play))
  when (sign) {
    is Sign.Level -> Brief(above) {
      Icon(sign.icon, null, Modifier.size(Size.icon), tint = Over.text)
      Box(Modifier.width(Size.level).height(Size.progressHeld).clip(Radius.play).background(Over.rest)) {
        Box(Modifier.fillMaxWidth(sign.part.coerceAtMost(1f)).height(Size.progressHeld).clip(Radius.play).background(Over.text))
        // Louder than the phone goes by itself
        if (sign.part > 1f) Box(Modifier.fillMaxWidth(sign.part - 1f).height(Size.progressHeld).clip(Radius.play).background(colours.error))
      }
      Text("${(sign.part * 100).roundToInt()}", Modifier.widthIn(min = Space.xxl), color = Over.text, style = Type.label.strong, textAlign = TextAlign.End)
    }
    is Sign.Skipped -> Brief(Modifier.align(if (sign.side < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = Size.touch)) {
      Icon(if (sign.side < 0) Glyphs.Rewind else Glyphs.Forward, null, Modifier.size(Size.icon), tint = Over.text)
      Text("${sign.seconds} s", color = Over.text, style = Type.title)
    }
    is Sign.Zoomed -> Brief(above) {
      Icon(Glyphs.Fill, null, Modifier.size(Size.icon), tint = Over.text)
      Text(times((sign.zoom * 10).roundToInt() / 10.0), color = Over.text, style = Type.label.strong)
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
private fun BoxScope.Offers(away: Player.Away?, recap: Long?, skippable: Skip?, position: State<Long>, raised: Boolean, above: Dp, player: Player) {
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
    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(evenCutout()).padding(end = Space.l, bottom = above).height(Size.touch),
    if (recap == null && away != null) Glyphs.Replay else Glyphs.Next,
  ) {
    if (recap != null) player.endRecap() else if (away != null) player.replayLastMinute() else if (skip != null) player.skip(skip)
  }
}

@Composable
private fun Unlock(onUnlock: () -> Unit) = Hold(
  tr("Hold to unlock"), Modifier.windowInsetsPadding(evenCutout()).padding(bottom = Space.xxl).widthIn(max = Size.menu), Glyphs.Lock, Over.bar, Over.text, onAsk = onUnlock, onDone = onUnlock,
)

/** Shown once, before the first video goes on: what fingers can do here. Later it is in the settings of the player. */
@Composable
private fun BoxScope.Guide(settings: Settings, player: Player, onDone: () -> Unit) {
  LaunchedEffect(Unit) { player.setPaused(true) }
  fun done() {
    onDone()
    player.setPaused(false)
  }
  androidx.activity.compose.BackHandler(onBack = ::done)
  Box(Modifier.fillMaxSize().background(Over.bar).pointerInput(Unit) { detectTapGestures { } })
  Column(
    Modifier.align(Alignment.Center).windowInsetsPadding(evenCutout()).widthIn(max = Size.wide).verticalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.s),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Text(tr("What your fingers can do"), Modifier.semantics { heading() }, color = Over.text, style = Type.title, textAlign = TextAlign.Center)
    GestureSketch(settings)
    Solid(tr("Got it"), plays = true, onClick = ::done)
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
private fun BoxScope.UpNext(next: Video, above: Dp, onPlay: () -> Unit, onClose: () -> Unit) {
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
    Modifier.align(Alignment.BottomEnd).windowInsetsPadding(evenCutout()).padding(end = Space.m, start = Space.m, bottom = above)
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
    Solid(tr("Done"), plays = true, onClick = onDone)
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
