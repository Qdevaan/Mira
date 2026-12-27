package com.mira.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mira.player.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/*
 * Everything that moves. Each of these tells something: where a thing came from, that it was understood, or how far it is.
 * Compose leaves out all of it when the phone is set to remove animations. What counts time by itself says so here.
 */

// A finger on it

/** Leans towards the finger while it is held, and swings back. Where one has to hit it doesn't move. */
@Composable
fun Modifier.magnetic(): Modifier {
  val scope = rememberCoroutineScope()
  val pull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
  return pointerInput(Unit) {
    val most = Size.pull.toPx()
    fun towards(finger: Offset): Offset {
      val away = (finger - Offset(size.width / 2f, size.height / 2f)) * 0.3f
      val far = away.getDistance()
      return if (far > most) away * (most / far) else away
    }
    awaitEachGesture {
      // Only watches. The tap is somebody else's
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      scope.launch { pull.animateTo(towards(down.position), Motion.settle()) }
      while (true) {
        val finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
        if (!finger.pressed) break
        scope.launch { pull.animateTo(towards(finger.position), Motion.settle()) }
      }
      scope.launch { pull.animateTo(Offset.Zero, Motion.loose()) }
    }
  }.graphicsLayer {
    translationX = pull.value.x
    translationY = pull.value.y
  }
}

/** Gives way a little under a finger, as something soft does. Only watches: the tap is somebody else's. */
@Composable
fun Modifier.presses(): Modifier {
  var down by remember { mutableStateOf(false) }
  val deep by animateFloatAsState(if (down) 1f else 0f, if (down) Motion.settle() else Motion.loose(), label = "pressed")
  return pointerInput(Unit) {
    awaitEachGesture {
      awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      down = true
      while (true) if (awaitPointerEvent(PointerEventPass.Initial).changes.none { it.pressed }) break
      down = false
    }
  }.graphicsLayer {
    scaleX = 1f - 0.04f * deep
    scaleY = scaleX
  }
}

/** Goes flat for a moment when it lands. [on] is what changes. */
@Composable
internal fun Modifier.squashes(on: Boolean): Modifier {
  val way = remember { Animatable(1f) }
  val before = remember { booleanArrayOf(on) }
  LaunchedEffect(on) {
    if (before[0] == on) return@LaunchedEffect
    before[0] = on
    way.snapTo(0f)
    way.animateTo(1f, tween(Motion.SLOW))
  }
  return graphicsLayer {
    val flat = sin(PI * way.value).toFloat()
    scaleX = 1f + 0.35f * flat
    scaleY = 1f - 0.2f * flat
  }
}

/**
 * For what can't be undone: it fills up while a finger rests on it. Who can't hold a finger still, or uses a keyboard or a screen reader,
 * is asked instead, with [onAsk]. The time is the same when the phone is set to remove animations.
 */
@Composable
fun Hold(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, ground: Color = colours.high, ink: Color = colours.error, onAsk: () -> Unit, onDone: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val done by rememberUpdatedState(onDone)
  val ask by rememberUpdatedState(onAsk)
  var part by remember { mutableFloatStateOf(0f) }
  var hint by remember { mutableStateOf(false) }
  var held by remember { mutableStateOf(false) }
  LaunchedEffect(held) {
    val start = withFrameMillis { it }
    val from = part
    if (held) {
      while (part < 1f) withFrameMillis { part = (from + (it - start) / Motion.HOLD.toFloat()).coerceAtMost(1f) }
      haptic.performHapticFeedback(HapticFeedbackType.Confirm)
      held = false
      done()
    } else {
      while (part > 0f) withFrameMillis { part = (from - (it - start) / Motion.NORMAL.toFloat()).coerceAtLeast(0f) }
    }
  }
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  val words = if (hint) tr("Keep holding") else text
  Box(
    modifier.clip(Radius.play).background(ground).clearAndSetSemantics {
      role = Role.Button
      contentDescription = text
      onClick {
        ask()
        true
      }
    }.onKeyEvent {
      if (it.key != Key.Enter && it.key != Key.DirectionCenter && it.key != Key.Spacebar) return@onKeyEvent false
      if (it.type == KeyEventType.KeyUp) ask()
      true
    }.focusable().pointerInput(Unit) {
      awaitEachGesture {
        awaitFirstDown().consume()
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        held = true
        while (true) {
          val finger = awaitPointerEvent().changes.first()
          val gone = finger.position.x < 0 || finger.position.y < 0 || finger.position.x > size.width || finger.position.y > size.height
          if (!finger.pressed || gone) break
          finger.consume()
        }
        // Only tapped: says what it wants
        if (held) scope.launch {
          hint = true
          delay(1_500)
          hint = false
        }
        held = false
      }
    },
  ) {
    HoldWords(words, icon, ink)
    HoldWords(
      words, icon, colours.background,
      Modifier.matchParentSize().drawWithContent {
        val far = size.width * part
        clipRect(left = if (turned) size.width - far else 0f, right = if (turned) size.width else far) { this@drawWithContent.drawContent() }
      }.background(ink),
    )
  }
}

@Composable
private fun HoldWords(text: String, icon: ImageVector?, ink: Color, modifier: Modifier = Modifier) {
  Row(
    modifier.fillMaxWidth().heightIn(min = Size.button).padding(horizontal = Space.xl, vertical = Space.m),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon), tint = ink)
    Name(text, ink)
  }
}

// From one thing to the next

/** What was drawn in grey turns into what it stood for, without a jump. */
@Composable
fun <T : Any> Handoff(value: T?, modifier: Modifier = Modifier, bones: @Composable () -> Unit, content: @Composable (T) -> Unit) {
  AnimatedContent(
    value, modifier, transitionSpec = { fadeIn(tween(Motion.SLOW)) togetherWith fadeOut(tween(Motion.SLOW)) }, contentKey = { it != null }, label = "handoff",
  ) { if (it == null) bones() else content(it) }
}

/** One page goes and the other comes, from the side where it lies. */
fun turn(deeper: Boolean, fromRight: Boolean): ContentTransform {
  val way = if (deeper != fromRight) 1 else -1
  return (fadeIn(tween(Motion.NORMAL, Motion.QUICK / 3)) + slideInHorizontally(Motion.settle()) { way * it / 8 }) togetherWith
    (fadeOut(tween(Motion.QUICK)) + slideOutHorizontally(Motion.settle()) { -way * it / 8 })
}

/**
 * A button that turns into how far it is, and back. [part] is null while it is a button, and below zero while nobody knows how long it takes.
 */
@Composable
fun Loads(text: String, part: Float?, saying: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, plays: Boolean = false, onClick: () -> Unit) {
  val thin by animateFloatAsState(if (part == null) 0f else 1f, Motion.settle(), label = "thin")
  val far by animateFloatAsState((part ?: 0f).coerceIn(0f, 1f), tween(Motion.NORMAL), label = "far")
  val ground = if (part != null || !enabled) colours.high else if (plays) colours.accent else colours.text
  val ink = if (!enabled) colours.muted else if (plays) colours.onAccent else colours.background
  val accent = colours.accent
  var run by remember { mutableFloatStateOf(0f) }
  val unknown = part != null && part < 0
  LaunchedEffect(unknown) {
    if (unknown) {
      val start = withFrameMillis { it }
      while (true) withFrameMillis { run = ((it - start) % 1_200) / 1_200f }
    }
  }
  Box(
    modifier.heightIn(min = Size.button).semantics {
      if (part != null) {
        contentDescription = saying
        progressBarRangeInfo = if (unknown) ProgressBarRangeInfo.Indeterminate else ProgressBarRangeInfo(part, 0f..1f)
      }
    },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier.fillMaxWidth().height(lerp(Size.button, Size.line, thin)).clip(Radius.play).background(ground).drawBehind {
        if (thin == 0f) return@drawBehind
        if (unknown) drawRect(accent, Offset(size.width * (run * 1.4f - 0.4f), 0f), Area(size.width * 0.4f, size.height)) else drawRect(accent, size = Area(size.width * far, size.height))
      }.then(if (part == null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier),
      contentAlignment = Alignment.Center,
    ) {
      if (thin < 0.5f) {
        Row(
          Modifier.graphicsLayer { alpha = 1f - thin * 2 }.padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally),
        ) {
          if (icon != null) Icon(icon, null, Modifier.size(Size.icon), tint = ink)
          Name(text, ink)
        }
      }
    }
  }
}

// A menu that grows out of what was tapped

/** Goes into the same [Box] as what opens it. */
@Composable
fun Menu(open: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val there = remember { MutableTransitionState(false) }
  there.targetState = open
  if (!there.currentState && !there.targetState) return
  val origin = remember { mutableStateOf(TransformOrigin.Center) }
  val gap = with(LocalDensity.current) { Space.xs.roundToPx() }
  val place = remember(gap) {
    object : PopupPositionProvider {
      override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        // On the side where there is room for it, and from the corner where the finger is
        val right = anchorBounds.center.x > windowSize.width / 2
        val x = (if (right) anchorBounds.right - popupContentSize.width else anchorBounds.left).coerceIn(gap, (windowSize.width - popupContentSize.width - gap).coerceAtLeast(gap))
        val below = anchorBounds.bottom + popupContentSize.height + gap <= windowSize.height
        val y = (if (below) anchorBounds.bottom else anchorBounds.top - popupContentSize.height).coerceIn(gap, (windowSize.height - popupContentSize.height - gap).coerceAtLeast(gap))
        origin.value = TransformOrigin(
          ((anchorBounds.center.x - x).toFloat() / popupContentSize.width.coerceAtLeast(1)).coerceIn(0f, 1f), if (below) 0f else 1f,
        )
        return IntOffset(x, y)
      }
    }
  }
  Popup(place, onClose, PopupProperties(focusable = true)) {
    AnimatedVisibility(
      there, enter = fadeIn(tween(Motion.QUICK)) + scaleIn(Motion.spring(), 0.6f, origin.value), exit = fadeOut(tween(Motion.QUICK)) + scaleOut(tween(Motion.QUICK), 0.8f, origin.value),
    ) {
      Column(Modifier.padding(Space.xs).widthIn(max = Size.menu).lifted(Radius.control).clip(Radius.control).background(colours.high).verticalScroll(rememberScrollState()).padding(Space.s), content = content)
    }
  }
}

/** One line of it. [chosen] is null where there is nothing to choose from. */
@Composable
fun MenuRow(text: String, icon: ImageVector? = null, chosen: Boolean? = null, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(Radius.art).clickable(role = if (chosen != null) Role.RadioButton else Role.Button, onClick = onClick).heightIn(min = Size.touch).padding(horizontal = Space.m, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon), tint = if (chosen == true) colours.accent else colours.text)
    Text(text, Modifier.weight(1f, fill = false), color = if (chosen == true) colours.accent else colours.text, style = if (chosen == true) Type.body.strong else Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (chosen == true) Icon(Glyphs.Check, null, Modifier.size(Size.icon), tint = colours.accent)
  }
}

// A row that leans into the way it is pushed

/** How far the cards of a row turn, in degrees. All of them are equally wide. */
@Composable
fun rememberLean(state: LazyListState): FloatState {
  val lean = remember { mutableFloatStateOf(0f) }
  LaunchedEffect(state) {
    // Who gets dizzy has told the phone
    if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
    fun place(): Float? = state.layoutInfo.visibleItemsInfo.firstOrNull()?.let { it.index * (it.size + state.layoutInfo.mainAxisItemSpacing).toFloat() - it.offset }
    snapshotFlow { state.isScrollInProgress }.collectLatest { moving ->
      if (moving) {
        var before = place()
        var at = withFrameMillis { it }
        while (true) withFrameMillis { now ->
          val here = place()
          val speed = if (here == null || before == null) 0f else (here - before!!) / (now - at).coerceAtLeast(1)
          before = here
          at = now
          lean.floatValue += ((speed * 3f).coerceIn(-MOST_LEAN, MOST_LEAN) - lean.floatValue) * 0.2f
        }
      } else if (lean.floatValue != 0f) {
        Animatable(lean.floatValue).animateTo(0f, Motion.loose()) { lean.floatValue = value }
      }
    }
  }
  return lean
}

private const val MOST_LEAN = 14f

fun Modifier.leans(how: FloatState): Modifier = graphicsLayer {
  rotationY = how.floatValue
  scaleX = 1f - abs(how.floatValue) / 400f
  scaleY = scaleX
  cameraDistance = 10f * density
}

// A favourite

private const val HEART = "M451.5-152q-14.5-5-25.5-16l-69-63q-106-97-191.5-192.5T80-634q0-94 63-157t157-63q53 0 100 22.5t80 61.5q33-39 80-61.5T660-854q94 0 157 63t63 157q0 115-85 211T602-230l-68 62q-11 11-25.5 16t-28.5 5q-14 0-28.5-5Z"

private val heartPath: Path by lazy { PathParser().parsePathString(HEART).toPath() }

/** Fills up like a glass. The waves are only there while it does. */
@Composable
fun Heart(on: Boolean, modifier: Modifier = Modifier, rest: Color = colours.text, onChange: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  val full by animateFloatAsState(if (on) 1f else 0f, if (on) Motion.loose() else Motion.settle(), label = "full")
  val beat = remember { Animatable(1f) }
  val before = remember { booleanArrayOf(on) }
  val time = remember { mutableFloatStateOf(0f) }
  LaunchedEffect(on) {
    if (before[0] == on) return@LaunchedEffect
    before[0] = on
    launch {
      beat.animateTo(if (on) 1.2f else 0.9f, tween(Motion.QUICK))
      beat.animateTo(1f, Motion.loose())
    }
    val start = withFrameMillis { it }
    while (time.floatValue < 1.4f || full != if (on) 1f else 0f) withFrameMillis { time.floatValue = (it - start) / 1000f }
    time.floatValue = 0f
  }
  val ink = colours.accent
  Box(
    modifier.size(Size.touch).clip(Radius.play).toggleable(on, role = Role.Checkbox) {
      haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
      onChange()
    }.semantics { contentDescription = tr("Favourite") },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(
      Modifier.size(Size.icon).graphicsLayer {
        scaleX = beat.value
        scaleY = beat.value
      },
    ) {
      scale(size.width / 960f, Offset.Zero) {
        translate(top = 960f) {
          if (full > 0f) clipPath(heartPath) {
            // The heart itself is from -840 to -120
            val level = -110f - 760f * full
            val wave = Path().apply {
              moveTo(0f, 0f)
              lineTo(0f, level)
              for (n in 0..24) lineTo(n * 40f, level + 36f * sin(n / 24f * 4 * PI.toFloat() + time.floatValue * 9f) * (4 * full * (1 - full)).coerceIn(0f, 1f))
              lineTo(960f, 0f)
              close()
            }
            drawPath(wave, ink)
          }
          if (full < 1f) drawPath(heartPath, if (on) ink else rest, style = Stroke(64f))
        }
      }
    }
  }
}
