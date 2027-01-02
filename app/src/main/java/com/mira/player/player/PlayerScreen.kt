package com.mira.player.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.data.Settings
import com.mira.player.data.Skip
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Video
import com.mira.player.tr
import com.mira.player.trn
import com.mira.player.ui.Beginnings
import com.mira.player.ui.Corner
import com.mira.player.ui.Cut
import com.mira.player.ui.EqualizerSettings
import com.mira.player.ui.Fade
import com.mira.player.ui.GestureSketch
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Hold
import com.mira.player.ui.Instead
import com.mira.player.ui.Motion
import com.mira.player.ui.NoticePlace
import com.mira.player.ui.Notices
import com.mira.player.ui.Over
import com.mira.player.ui.PictureColours
import com.mira.player.ui.PlayerHabits
import com.mira.player.ui.Quiet
import com.mira.player.ui.Radius
import com.mira.player.ui.Size
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.Still
import com.mira.player.ui.SubtitleLanguages
import com.mira.player.ui.SubtitleLetters
import com.mira.player.ui.Tap
import com.mira.player.ui.Type
import com.mira.player.ui.allFilesPage
import com.mira.player.ui.appPage
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.fluid
import com.mira.player.ui.pane
import com.mira.player.ui.rememberReadOut
import com.mira.player.ui.rim
import com.mira.player.ui.scrolls
import com.mira.player.ui.strong
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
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
  val started by player.started.collectAsState()
  val ended by player.ended.collectAsState()
  val trouble by player.trouble.collectAsState()
  // Only read where it is shown, so that nothing is drawn anew while just the video is on the screen
  val ahead = player.ahead.collectAsState()
  val reached = player.positionMs.collectAsState()
  val position = remember { derivedStateOf { ahead.value?.atMs ?: reached.value } }
  val length by player.durationMs.collectAsState()
  val duration = ahead.value?.ofMs?.takeIf { it > 0 } ?: length
  val tracks by player.tracks.collectAsState()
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
  val loadedMs = player.loadedMs.collectAsState()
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

  /** How high what stands at the bottom is: the name, the buttons and the line. */
  var foot by remember { mutableIntStateOf(0) }

  /** Where the line itself is. What stands above the finger asks for it while it is placed, and not before. */
  var line by remember { mutableStateOf(Rect.Zero) }

  /** These change with every step of a finger, and nearly everything here only has to know this much of them. */
  val seeking by remember { derivedStateOf { target != null } }
  val signed by remember { derivedStateOf { sign != null } }
  val zoomed by remember { derivedStateOf { zoom != 1f } }
  val larger by remember { derivedStateOf { zoom > 1.02f } }

  /** At the end of a video, one wants to stay with it. */
  var stays by remember(video?.address) { mutableStateOf(false) }

  /** The volume has just come to where the phone's own ends. One has to begin anew to go beyond it. */
  var full by remember { mutableStateOf(false) }

  fun look() {
    controls = true
    touched++
  }

  val readOut by rememberReadOut()
  val helped = LocalAccessibilityManager.current
  LaunchedEffect(controls, touched, paused, panel, seeking, ended, trouble, soundOnly, readOut) {
    if (controls && !readOut && !soundOnly && !paused && panel == null && !seeking && !ended && trouble == null) {
      val usual = settings.hideAfter * 1000L
      delay(helped?.calculateRecommendedTimeoutMillis(usual, containsIcons = true, containsText = true, containsControls = true) ?: usual)
      controls = false
    }
  }
  LaunchedEffect(readOut) { if (readOut) look() }
  LaunchedEffect(Unit) {
    snapshotFlow { sign }.collectLatest {
      if (it == null) return@collectLatest
      delay(800)
      sign = null
    }
  }
  // At the end there is something to choose
  LaunchedEffect(ended) { if (ended) look() }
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

  // When the phone stands and the picture leaves room for it, the player is a page in the light of the film. Its picture ends where what comes
  // from below would begin, and everything else is under it. So none of it ever has to move
  val density = LocalDensity.current
  val cut = WindowInsets.displayCutout.getTop(density)
  val stands = screen.height > screen.width && !frame.small
  val changed by player.shape.collectAsState()
  val proper = aspect?.toFloat() ?: video?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toFloat() / it.height } ?: (16f / 9f)
  val high = if (screen.width == 0) 0f else minOf(screen.height.toFloat(), screen.width / proper)
  val top = maxOf(cut + with(density) { (Size.touch + Space.xl).toPx() }, screen.height * (1f - SHEET) - high)
  val under = with(density) { (if (fontScale > 1.1f) Size.under + Space.xl else Size.under).toPx() }
  val page = stands && !learning && trouble == null && !changed.stretched && top + high + under <= screen.height
  val paged = page && !zoomed

  // On a page the picture is above every panel already. A tall one goes up into what is left, so that one sees what one changes
  val lifted = panel != null && stands
  val goal = if (!lifted && !page) 0f else {
    val spare = screen.height - high
    if (spare < 2f) 0f else ((if (page) top else maxOf(cut.toFloat(), (screen.height * (1f - SHEET) - high) / 2f)) * 2f / spare - 1f).coerceIn(-1f, 0f)
  }
  val lift = animateFloatAsState(goal, if (page) snap() else tween(Motion.SLOW), label = "lift")
  LaunchedEffect(Unit) { snapshotFlow { lift.value }.collect { player.lift(it) } }
  val aim by rememberUpdatedState(goal)
  val settled by remember { derivedStateOf { lift.value == aim } }

  // Subtitles stay clear of the buttons, and of the panel
  val inBars = !settings.glow && settings.subtitleLook.inBars
  val highest = when {
    page -> if (!inBars) 100 else ((top + high) / screen.height * 100).roundToInt() + if (controls && !locked || panel != null) -1 else 9
    lifted -> if (inBars) 42 else 100
    // They keep away a little by themselves
    controls && !locked && panel == null && screen.height > 0 -> (102 - foot * 100 / screen.height).coerceIn(50, 100)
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
      } else if (controls && !readOut) {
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
        faster = true
        player.hurry(settings.holdSpeed)
      } else if (!on && faster) {
        faster = false
        player.hurry(null)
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
      if (locked || !loaded || duration <= 0) return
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

  Box(Modifier.fillMaxSize().fluid().background(Over.ground).onSizeChanged { screen = it }) {
    picture()
    if (frame.small) return@Box
    aspect?.let { shape ->
      val calm = !zoomed && loaded && !soundOnly && settled && (page || !lifted)
      if (settings.glow && calm) Glow(shape.toFloat(), screen, goal, !paused, frame::copy)
      if (settings.cutBars && crop == null && calm && panel == null) FindBars(video?.address, shape.toFloat(), screen, goal, !paused, frame::copy, player::cut)
    }

    if (movingSubtitles) {
      MoveSubtitles(settings.subtitleLook, { look -> player.settings { it.copy(subtitleLook = look) } }) { movingSubtitles = false }
      return@Box
    }

    val showing = controls && !locked && panel == null
    val steering = (showing || seeking) && !locked && trouble == null
    val blind = (pictureless || soundOnly) && loaded && trouble == null
    val said = if (learning && paused && !locked && panel == null && !ended && !seeking) player.lineAt(position.value) else null
    LaunchedEffect(said != null) { player.showSubtitles(said == null) }
    val following = if (ended && !stays && panel == null) player.followUp() else null
    val chapter by remember(chapters) { derivedStateOf { if (chapters.size > 1) Chapter.at(chapters, position.value)?.title else null } }
    val wide = with(density) { screen.width.toDp() }
    val footHigh = with(density) { foot.toDp() }
    // In one line with the buttons at the top where there is room for it between them, and otherwise below
    val told = if (stands || wide < Size.wide) Space.l + Size.touch + Space.l else Space.l
    // Subtitles make room for what is at the bottom. On a low screen they would then be behind the play button, so that makes room for them
    val worded = !soundOnly && !settings.subtitleLook.atTop && tracks.any { it.kind == TrackKind.SUBTITLES && it.selected }
    val up: Density.() -> IntOffset = {
      val half = Size.orbLarge.toPx() / 2
      val middle = screen.height / 2f
      val most = (middle - half - (Space.l + Size.touch + Space.s).toPx()).coerceAtLeast(0f)
      val needs = half + Space.s.toPx() + screen.height * WORDS * settings.subtitleLook.scale.toFloat() + foot - middle
      IntOffset(0, if (worded && foot > 0) -needs.coerceIn(0f, most).roundToInt() else 0)
    }

    // Everything on the video lies in what listens to the fingers. So a pinch is a pinch even where one of them lands on a button
    Box(Modifier.fillMaxSize().pointerInput(Unit) { videoTouches { on } }.pointerInput(Unit) { mouse { on } }) {
      if (trouble != null) Ground() else if (blind && !paged) video?.let { OnlyHeard(it, !showing && !seeking) }

      // On a page the light of the film is all around the picture. Else the video gets a little darker where the buttons are
      AnimatedVisibility((showing || seeking || (paged && panel != null)) && trouble == null, enter = appear, exit = vanish) { if (paged) Page(top, high) else Box(Modifier.fillMaxSize().background(Fade.video)) }

      // What belongs onto the picture stays there, wherever that is
      val onPicture = if (paged) Modifier.offset { IntOffset(0, top.roundToInt()) }.fillMaxWidth().height(with(density) { high.toDp() }) else Modifier.fillMaxSize()
      Box(onPicture) {
        if (paged && blind) video?.let { Still(it, Modifier.fillMaxSize(), cut = Cut.FULL, corner = Dp.Hairline) }
        if (waiting || (!started && trouble == null)) Waiting(video, Modifier.align(Alignment.Center).then(if (paged) Modifier else Modifier.offset(up)))
        Signs({ sign }, if (faster) settings.holdSpeed else null, help != null && settings.helpWhenSkippingBack, paged)
      }

      AnimatedVisibility(controls && locked, Modifier.align(Alignment.BottomCenter), enter = appear, exit = vanish) {
        Unlock {
          locked = false
          look()
        }
      }

      AnimatedVisibility(
        showing && (paged || !seeking), Modifier.align(Alignment.TopCenter),
        enter = appear + slideInVertically(tween(Motion.NORMAL)) { -it / 2 }, exit = vanish + slideOutVertically(tween(Motion.NORMAL)) { -it / 2 },
      ) { TopRow(stands, video.takeIf { trouble == null }, doings.float.takeIf { trouble == null }, settings.clock, settings.kids.on, frame::close, doings.rotate) }

      // In the same line, and above it, as that keeps every touch to itself
      if (soundOnly && !pictureless && loaded && trouble == null && !locked && panel == null && !ended && !signed) {
        Box(onPicture) { OnlySound(Modifier.align(Alignment.TopCenter).then(if (paged) Modifier.padding(top = Space.l) else Modifier.keepsClear(Space.l).padding(top = told))) { player.setSoundOnly(false) } }
      }

      val goings = Goings(
        paused, ended, loaded, settings.skipSeconds, player.previous?.let { { player.playPrevious() } }, player.next?.let { { player.playNext() } }, player.previous != null || player.next != null,
        {
          touched++
          player.skip(it * settings.skipSeconds)
        },
      ) {
        player.toggle()
        touched++
      }
      val timeline: @Composable (Modifier) -> Unit = { place ->
        Timeline(
          { target ?: position.value }, duration, chapters, seeking, { loadedMs.value },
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
          place.onGloballyPositioned { line = it.boundsInRoot() }, rest = if (paged) colours.track else Over.rest, high = if (paged) Size.lineUp else Size.line,
        )
      }
      val longest = clock(duration)
      val now = { clock(target ?: position.value) }
      val rest = { if (settings.remaining) "-" + clock((duration - (target ?: position.value)).coerceAtLeast(0)) else longest }
      val turns = {
        touched++
        player.settings { it.copy(remaining = !it.remaining) }
      }

      if (paged) {
        AnimatedVisibility(steering, Modifier.align(Alignment.BottomCenter), enter = appear, exit = vanish) {
          Under(
            with(density) { (screen.height - top - high).toDp() }, seeking, Modifier,
            title = {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                Title(video, chapter, true, Modifier.weight(1f)) { open(Panel.CHAPTERS) }
                if (!settings.kids.on) Likes(video)
              }
            },
            line = {
              timeline(Modifier)
              Ends {
                Time(longest, false, ink = colours.muted, now = now)
                Whole("-$longest", ink = colours.muted, onSwitch = turns, now = rest)
              }
            },
            keys = { Keys(goings) },
            tools = if (settings.kids.on) null else ({ Tools(player, doings, minOf(wide, Size.sheet) - Space.l * 2, ::open) { touched++ } }),
          )
        }
      } else {
        // Above the words one can tap, when there are any
        AnimatedVisibility(
          showing && !seeking && trouble == null && following == null, if (said != null) Modifier.align(BiasAlignment(0f, -0.55f)) else Modifier.align(Alignment.Center).offset(up),
          enter = appear + scaleIn(Motion.settle(), 0.9f), exit = vanish,
        ) { Orbs(goings, wide) }
        AnimatedVisibility(
          steering, Modifier.align(Alignment.BottomCenter),
          enter = appear + slideInVertically(tween(Motion.NORMAL)) { it / 2 }, exit = vanish + slideOutVertically(tween(Motion.NORMAL)) { it / 2 },
        ) {
          Foot(
            stands, seeking || !showing, Modifier.onSizeChanged { foot = it.height },
            title = { place -> Title(video, chapter, false, place) { open(Panel.CHAPTERS) } },
            // On a narrow video they have a line of their own, and else the name needs half of it
            tools = if (settings.kids.on) null else ({ Tools(player, doings, if (stands) wide - Space.l * 2 else wide / 2, ::open) { touched++ } }),
          ) {
            Time(longest, false, now = now)
            timeline(Modifier.weight(1f))
            Whole("-$longest", onSwitch = turns, now = rest)
          }
        }
      }

      // Without the pictures' place there would be no pictures: this is there all the time, seen or not. Only the start is left to the video
      if (previews) PreviewCard(player.preview, seeking && trouble == null, previewReady, aspect?.toFloat() ?: (16f / 9f), { target ?: 0L }, duration, { line }, if (stands) Space.l else Space.xl, { if (chapters.size > 1) target?.let { Chapter.at(chapters, it)?.title } else null })

      val notice by Notices.now.collectAsState()
      if (showing && larger && !fills && !soundOnly && !seeking && !signed && notice == null) {
        Brief(Modifier.align(Alignment.TopCenter).keepsClear(Space.l).padding(top = told), { zoomTo(1f) }) {
          Icon(Glyphs.Shrink, null, Modifier.size(Size.icon), tint = Over.text)
          Text(tr("Show the whole picture"), color = Over.text, style = Type.label.strong)
        }
      }

      if (loaded && trouble == null && !locked && panel == null && !seeking && !ended) {
        Box(if (paged) Modifier.fillMaxWidth().height(with(density) { (top + high).toDp() }) else Modifier.fillMaxSize()) { Offers(away, recap, skip, position, controls, if (paged) Space.l else if (controls) footHigh + Space.s else Space.xxl, player) }
      }

      if (said != null) {
        LineCard(said, player, Modifier.align(Alignment.BottomCenter).keepsClear(Space.xl).padding(bottom = if (controls) footHigh + Space.s else Space.xl))
      }

      trouble?.let { Trouble(video, it, barred, if (video?.streamed == true) player::again else null, player.next, player::playNext, frame::close) }

      following?.let { next ->
        UpNext(next, if (readOut) 20 else 5, if (paged) with(density) { (screen.height - top - high).toDp() } + Space.m else footHigh + Space.s, player::playNext) { stays = true }
      }
    }

    val panelled = animateDpAsState(if (panel != null && screen.width > screen.height) Size.panel + Space.m * 2 else Dp.Hairline, Motion.settle(), label = "panelled")
    NoticePlace(Modifier.align(Alignment.TopCenter).beside { panelled.value }.keepsClear(Space.l).padding(top = told)) { Modifier.pane(Over.panel) }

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
        Panel.COLOURS -> PictureColours(named = false)
        Panel.SHAPE -> ShapePanel(player, doings.filled, doings.fill)
        Panel.SPEED -> SpeedSettings(player)
        Panel.HABITS -> {
          PlayerHabits()
          Beginnings()
        }
        Panel.CHAPTERS -> ChapterList(player) { panel = null }
        Panel.QUEUE -> QueuePanel(player) { panel = null }
        Panel.PLACE -> PlacePanel(player) { panel = null }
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

/** So much of a standing screen a page from below takes at most. */
internal const val SHEET = 0.55f

/** And so much of any screen two lines of subtitles need, with the room that they keep below them. */
private const val WORDS = 0.17f

/** In the middle of what is left of the screen when something on the right takes [wide] of it. It makes room while that comes. */
private fun Modifier.beside(wide: () -> Dp): Modifier = layout { one, room ->
  val off = wide().roundToPx()
  val part = one.measure(room.offset(horizontal = -off))
  layout(part.width + off, part.height) { part.place(0, 0) }
}

@Composable
private fun OnlySound(modifier: Modifier, onClick: () -> Unit) = Brief(modifier, onClick) {
  Icon(Glyphs.Headphones, null, Modifier.size(Size.icon), tint = Over.text)
  Text(tr("Sound only. Tap for the picture"), color = Over.text, style = Type.label.strong)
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
  Solid(text, Modifier.align(Alignment.BottomEnd).keepsClear(Space.l).padding(bottom = above), if (recap == null && away != null) Glyphs.Replay else Glyphs.Next, high = Size.touch) {
    if (recap != null) player.endRecap() else if (away != null) player.replayLastMinute() else if (skip != null) player.skip(skip)
  }
}

@Composable
private fun Unlock(onUnlock: () -> Unit) = Hold(
  tr("Hold to unlock"), Modifier.windowInsetsPadding(evenCutout()).padding(bottom = Space.xxl).widthIn(max = Size.menu).rim(Over.edge, Over.rim, Size.orbLarge), Glyphs.Lock, Over.glass, Over.text, onAsk = onUnlock, onDone = onUnlock,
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
  Box(Modifier.fillMaxSize().background(Over.bar).solid())
  Column(
    Modifier.align(Alignment.Center).windowInsetsPadding(evenCutout()).widthIn(max = Size.wide).scrolls().padding(horizontal = Space.l, vertical = Space.s),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Text(tr("What your fingers can do"), Modifier.semantics { heading() }, color = Over.text, style = Type.title, textAlign = TextAlign.Center)
    GestureSketch(settings)
    Solid(tr("Got it"), onClick = ::done)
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

/** What comes next, and when. */
@Composable
private fun BoxScope.UpNext(next: Video, seconds: Int, above: Dp, onPlay: () -> Unit, onStay: () -> Unit) {
  var left by remember(next.address) { mutableIntStateOf(seconds) }
  LaunchedEffect(next.address) {
    while (true) {
      delay(1_000)
      if (--left <= 0) {
        onPlay()
        break
      }
    }
  }
  Column(
    Modifier.align(Alignment.BottomEnd).keepsClear(Space.l).padding(bottom = above).widthIn(max = Size.panel).solid().pane(Over.panel, Radius.panel, Corner.sheet).padding(Space.l),
    verticalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
      Still(next, Modifier.width(Size.thumb).aspectRatio(16f / 9f), corner = Corner.small)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(tr("Next in {0}", left), color = Over.muted, style = Type.label)
        Text(next.title, color = Over.text, style = Type.body.strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
      Solid(tr("Play now"), Modifier.weight(1f), Glyphs.Play, high = Size.touch, onClick = onPlay)
      Quiet(tr("Stay here"), onClick = onStay)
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
    Modifier.align(Alignment.TopCenter).keepsClear(Space.l).padding(top = Space.l).widthIn(max = Size.sheet).fillMaxWidth().solid().pane(corner = Corner.sheet, shape = Radius.panel).padding(start = Space.l + Space.xs, end = Space.xs, top = Space.xs, bottom = Space.xs),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Text(tr("Drag them up or down. Pinch to resize."), Modifier.weight(1f), color = Over.text, style = Type.label)
    Quiet(tr("Reset")) {
      place = 100f
      onChange(look.copy(position = 100, scale = 1.0))
    }
    Solid(tr("Done"), high = Size.touch, onClick = onDone)
  }
}
