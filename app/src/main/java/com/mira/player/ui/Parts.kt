package com.mira.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import com.mira.player.held
import com.mira.player.tr
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// To press

/** A button that is only an icon. [text] is what is read out. */
@Composable
fun Tap(icon: ImageVector, text: String, modifier: Modifier = Modifier, tint: Color = colours.text, onClick: () -> Unit) {
  Box(modifier.magnetic().size(Size.touch).clip(Radius.play).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
    Icon(icon, text, Modifier.size(Size.icon), tint = tint)
  }
}

/** The same on a round ground, for what stands alone on a page. */
@Composable
fun Round(icon: ImageVector, text: String, modifier: Modifier = Modifier, size: Dp = Size.touch, ground: Color = Color.Unspecified, ink: Color = Color.Unspecified, enabled: Boolean = true, onClick: () -> Unit) {
  val place = if (ground == Color.Unspecified) Modifier.lies(Radius.play) else Modifier.background(ground, Radius.play)
  Box(
    modifier.magnetic().size(size).then(place).clip(Radius.play).clickable(enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(Size.icon), tint = if (ink != Color.Unspecified) ink else if (enabled) colours.text else colours.faint) }
}

/** On a picture, whatever that shows. */
@Composable
fun OnPicture(icon: ImageVector, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
  Round(icon, text, modifier.rim(Over.rim, Over.rim, Corner.control), ground = Over.button, ink = Over.text, onClick = onClick)

/** Two or three of them that belong together, in one piece. */
@Composable
fun Capsule(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
  Row(modifier.height(Size.touch).lies(Radius.play).clip(Radius.play).padding(horizontal = Space.xs / 2), verticalAlignment = Alignment.CenterVertically, content = content)

/** What lies on the page: a little lighter than it, with a fine edge, and on a light page with a soft shade below. */
@Composable
fun Modifier.lies(shape: Shape): Modifier =
  if (colours.dark) background(colours.raised, shape).border(Size.hair, colours.hair, shape) else shadow(SHADE, shape, ambientColor = colours.drop, spotColor = colours.drop).background(colours.raised, shape)

/** The one round thing that starts and stops. */
@Composable
fun PlayButton(icon: ImageVector, text: String, modifier: Modifier = Modifier, size: Dp = Size.button, onClick: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  Box(
    modifier.magnetic().gives {
      haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
      onClick()
    }.size(size).clip(Radius.play).background(colours.pill),
    contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(size * 0.4f), tint = colours.onPill) }
}

/** The words on a button. They stay on one line: where there is no room, they get smaller, and are cut off only at the very end. */
@Composable
internal fun Name(text: String, ink: Color, modifier: Modifier = Modifier, style: TextStyle = Type.body.strong) =
  Text(text, modifier.fits(), color = ink, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

private fun Modifier.fits() = layout { words, room ->
  val most = if (room.hasBoundedWidth) (room.maxWidth / LEAST).toInt() else Constraints.Infinity
  val whole = words.measure(Constraints(maxWidth = most))
  smaller(whole, if (room.hasBoundedWidth && whole.width > room.maxWidth) room.maxWidth.toFloat() / whole.width else 1f)
}

/** For a name on two lines. A word that is too long makes all of it smaller, and isn't broken in two. */
private fun Modifier.whole() = layout { words, room ->
  val longest = words.minIntrinsicWidth(Constraints.Infinity)
  val much = room.hasBoundedWidth && longest > room.maxWidth
  smaller(words.measure(Constraints(maxWidth = if (much) longest else room.maxWidth)), if (much) room.maxWidth.toFloat() / longest else 1f)
}

/** Drawn smaller, so that the letters needn't be measured again. */
private fun MeasureScope.smaller(whole: Placeable, part: Float): MeasureResult {
  val wide = (whole.width * part).roundToInt()
  val high = (whole.height * part).roundToInt()
  return layout(wide, high) {
    if (part == 1f) whole.place(0, 0) else whole.placeWithLayer((wide - whole.width) / 2, (high - whole.height) / 2) {
      scaleX = part
      scaleY = part
    }
  }
}

/** Smaller than this part of its size, nobody could read it. */
private const val LEAST = 0.65f

/** For a [Quiet] button among text: its words begin where the text begins, although the button is larger. */
fun Modifier.flush() = layout { button, room ->
  val by = Space.l.roundToPx()
  val whole = button.measure(room.offset(horizontal = by))
  layout((whole.width - by).coerceAtLeast(0), whole.height) { whole.placeRelative(-by, 0) }
}

/** A text that may begin with a quotation mark. That one hangs outside, so that all lines have the same edge. */
@Composable
fun Quoted(text: String) {
  val style = Type.body
  val measurer = rememberTextMeasurer()
  val mark = text.firstOrNull()?.takeIf { it in MARKS }
  if (mark == null) return Text(text, style = style)
  val by = remember(mark, style, LocalDensity.current) { measurer.measure("$mark", style).size.width }
  val indent = with(LocalDensity.current) { by.toSp() }
  Text(
    text,
    Modifier.layout { words, room ->
      val whole = words.measure(room.offset(horizontal = by))
      layout((whole.width - by).coerceAtLeast(0), whole.height) { whole.placeRelative(-by, 0) }
    },
    style = style.copy(textIndent = TextIndent(restLine = indent)),
  )
}

private const val MARKS = "\"“”„«»‹›‘’"

/** What one most likely wants to do here. One on a screen. */
@Composable
fun Solid(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, high: Dp = Size.button, onClick: () -> Unit) {
  val ground = if (enabled) colours.pill else colours.high
  val ink = if (enabled) colours.onPill else colours.muted
  Row(
    modifier.gives(enabled, onClick = onClick).heightIn(min = high).clip(Radius.play).background(ground).padding(horizontal = if (high < Size.button) Space.xl else Space.xxl, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(if (icon == Glyphs.Play) Size.inButton else Size.iconSmall), tint = ink)
    Name(text, ink, style = if (high < Size.button) Type.label.strong else Type.body.strong)
  }
}

/** Everything else that one can do. */
@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, ink: Color = colours.text, onClick: () -> Unit) {
  Box(
    (if (LocalEdge.current == Dp.Hairline) modifier.flush() else modifier).heightIn(min = Size.touch).clip(Radius.play)
      .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = Space.l, vertical = Space.m),
    contentAlignment = Alignment.Center,
  ) { Name(text, if (enabled) ink else colours.muted, style = Type.label.strong) }
}

// To choose

@Composable
internal fun Switch(on: Boolean) {
  val place by animateFloatAsState(if (on) 1f else 0f, Motion.spring(), label = "switch")
  val there by animateFloatAsState(if (on) 1f else 0f, tween(Motion.QUICK), label = "ground")
  val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
  val palette = colours
  Box(
    Modifier.size(Size.switchWidth, Size.switchHeight).drawBehind {
      val round = CornerRadius(size.height / 2)
      drawRoundRect(palette.track, cornerRadius = round, alpha = 1f - there)
      drawRoundRect(palette.fill, cornerRadius = round, alpha = there)
    }.padding((Size.switchHeight - Size.knob) / 2),
  ) {
    Box(
      Modifier.graphicsLayer { translationX = towards * place * (Size.switchWidth - Size.switchHeight).toPx() }.squashes(on).size(Size.knob).shadow(Size.hair * 2, Radius.play).drawBehind { drawRect(lerp(Over.text, palette.knob, there)) },
    )
  }
}

@Composable
private fun Said(title: String, detail: String, modifier: Modifier = Modifier, chosen: Boolean = false, ink: Color = colours.text) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs / 2)) {
    Text(title, color = ink, style = if (chosen) Type.body.strong else Type.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(detail, style = Type.caption, color = colours.muted)
  }
}

/** How far cards and texts stand from the side. */
internal val LocalEdge = staticCompositionLocalOf { Space.l }

/** Whether rows lie on a card, which then has the edge. */
internal val LocalOnCard = staticCompositionLocalOf { false }

/** Whether things lie on a sheet, which is a card already. */
internal val LocalFlat = staticCompositionLocalOf { false }

@Composable
private fun Modifier.row(tall: Boolean) = heightIn(min = if (tall) Size.rowTall else Size.row).padding(horizontal = if (LocalOnCard.current) Space.l else LocalEdge.current, vertical = Space.s)

/** Where the words of a row begin. */
internal fun indentOf(icon: ImageVector?): Dp = if (icon == null) Space.l else Space.l + Size.icon + Space.l

@Composable
fun OnOff(title: String, detail: String = "", on: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
  val haptic = LocalHapticFeedback.current
  Row(
    Modifier.onCard(indentOf(icon)).fillMaxWidth().toggleable(on, role = Role.Switch) {
      haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
      onChange(it)
    }.row(detail.isNotEmpty()),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon))
    Said(title, detail, Modifier.weight(1f))
    Switch(on)
  }
}

@Composable
fun Choice(title: String, detail: String = "", chosen: Boolean, icon: ImageVector? = null, end: String = "", onChoose: () -> Unit) {
  Row(
    Modifier.onCard(indentOf(icon)).fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onChoose).row(detail.isNotEmpty()),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon))
    Said(title, detail, Modifier.weight(1f), chosen)
    if (end.isNotEmpty()) Text(held(end), style = Type.label, color = colours.muted)
    // Its place stays, so that no text breaks in another way
    if (chosen) Icon(Glyphs.Check, null, Modifier.size(Size.icon), tint = colours.accent) else Spacer(Modifier.size(Size.icon))
  }
}

/** Leads somewhere, or does something at once. */
@Composable
fun Goes(title: String, detail: String = "", icon: ImageVector? = null, end: String = "", onClick: () -> Unit) = Goes(title, detail, icon, end, open = null, onClick)

/** [open] is null where nothing opens below it. */
@Composable
private fun Goes(title: String, detail: String, icon: ImageVector?, end: String, open: Boolean?, onClick: () -> Unit) {
  Row(
    Modifier.onCard(indentOf(icon)).fillMaxWidth().clickable(role = Role.Button, onClick = onClick).row(detail.isNotEmpty()),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon))
    Said(title, detail, Modifier.weight(1f))
    if (end.isNotEmpty()) Text(held(end), Modifier.widthIn(max = Size.level), style = Type.label, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val way by animateFloatAsState(if (open != true) 0f else if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f, tween(Motion.NORMAL), label = "arrow")
    Icon(Glyphs.Chevron, null, Modifier.size(Size.iconSmall).graphicsLayer { rotationZ = way }, tint = colours.faint)
  }
}

/** What one needs less often. It unfolds below its name. */
@Composable
fun Unfolds(title: String, icon: ImageVector? = null, detail: String = "", content: @Composable () -> Unit) {
  var open by rememberSaveable { mutableStateOf(false) }
  Goes(title, detail, icon, "", open) { open = !open }
  AnimatedVisibility(open, Modifier.onCard(), enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle()), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(Motion.settle())) { Column { content() } }
}

/** Does something at once, and leads nowhere. */
@Composable
fun Does(title: String, icon: ImageVector, detail: String = "", ink: Color = colours.text, onClick: () -> Unit) {
  Row(
    Modifier.onCard(indentOf(icon)).fillMaxWidth().clickable(role = Role.Button, onClick = onClick).row(detail.isNotEmpty()),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Icon(icon, null, Modifier.size(Size.icon), tint = ink)
    Said(title, detail, Modifier.weight(1f), ink = ink)
  }
}

@Composable
fun MoreOrLess(title: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
  Row(Modifier.onCard().fillMaxWidth().heightIn(min = Size.row).padding(start = if (LocalOnCard.current) Space.l else LocalEdge.current, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f).padding(vertical = Space.s))
    Row(Modifier.height(Size.track).background(colours.high, Radius.play), verticalAlignment = Alignment.CenterVertically) {
      Step(Glyphs.Remove, tr("Less: {0}", title), onLess)
      Text(held(value), Modifier.widthIn(min = Size.time), style = Type.label, textAlign = TextAlign.Center)
      Step(Glyphs.Add, tr("More: {0}", title), onMore)
    }
  }
}

@Composable
private fun Step(icon: ImageVector, text: String, onClick: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  Box(
    Modifier.requiredHeight(Size.touch).width(Size.touch).clip(Radius.play).clickable(role = Role.Button) {
      haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
      onClick()
    },
    contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(Size.iconSmall)) }
}

/** A value one finds by moving a finger. It rests at [rest] when it comes near. */
@Composable
fun Slide(title: String, value: Int, range: IntRange, text: String, rest: Int = 0, onChange: (Int) -> Unit) {
  val haptic = LocalHapticFeedback.current
  val change by rememberUpdatedState(onChange)
  val now by rememberUpdatedState(value)
  val palette = colours
  // More is where the reading goes to
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  val side = if (LocalOnCard.current) Space.l else LocalEdge.current
  Column(Modifier.onCard().fillMaxWidth().padding(start = side, end = side, top = Space.m, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f))
      Text(held(text), color = if (value == rest) palette.muted else palette.text, style = Type.label)
    }
    Canvas(
      Modifier.fillMaxWidth().height(Size.slide).clip(Radius.small).background(palette.high).semantics {
        contentDescription = title
        stateDescription = text
        progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
        setProgress {
          onChange(it.roundToInt().coerceIn(range))
          true
        }
      }.pointerInput(range, rest, turned) {
        fun to(x: Float) {
          val whole = range.last - range.first
          val part = (x / size.width).coerceIn(0f, 1f)
          val at = (range.first + (if (turned) 1 - part else part) * whole).roundToInt()
          val new = if (abs(at - rest) * 40 < whole) rest else at
          if (new == now) return
          if (new == rest || new == range.first || new == range.last) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
          change(new)
        }
        coroutineScope {
          launch { detectTapGestures { to(it.x) } }
          launch { detectHorizontalDragGestures { finger, _ -> to(finger.position.x) } }
        }
      },
    ) {
      val at = size.width * (value - range.first) / (range.last - range.first)
      fun x(from: Float, wide: Float) = if (turned) size.width - from - wide else from
      if (at > 0f) drawRoundRect(palette.pill, Offset(x(0f, at), 0f), GeometrySize(at, size.height), CornerRadius(Space.xs.toPx()))
      // Where it rests, if that isn't at an end
      val still = size.width * (rest - range.first) / (range.last - range.first)
      if (rest > range.first && rest < range.last && value != rest) {
        val dot = Space.xs.toPx() / 2
        drawCircle(if (still < at) palette.onPill else palette.text, dot, Offset(if (turned) size.width - still else still, size.height / 2), alpha = 0.5f)
      }
    }
  }
}

/** One of many answers, in a list that opens below it. */
@Composable
fun <T> Pick(title: String, answers: List<Pair<T, String>>, chosen: T, icon: ImageVector? = null, onChoose: (T) -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Goes(title, "", icon, answers.firstOrNull { it.first == chosen }?.second.orEmpty(), choosing) { choosing = !choosing }
  AnimatedVisibility(choosing, Modifier.onCard(), enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle()), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(Motion.settle())) {
    Column {
      answers.forEach { (answer, text) ->
        Choice(text, chosen = answer == chosen) {
          onChoose(answer)
          choosing = false
        }
      }
    }
  }
}

/**
 * A few short answers side by side, on more than one line if the words need the room. A lens glides to the chosen one. Where the answers are
 * pages one can also swipe, [at] says where one is between them.
 */
@Composable
fun <T> OneOf(answers: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, onCard: Boolean = LocalOnCard.current || LocalFlat.current, at: (() -> Float)? = null, onChoose: (T) -> Unit) {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.label.strong
  val haptic = LocalHapticFeedback.current
  val widest = remember(answers.map { it.second }, density, style) {
    val space = with(density) { (Space.s * 2).toPx() }
    answers.maxOfOrNull { (_, text) -> measurer.measure(held(text), style, maxLines = 1, softWrap = false).size.width + space } ?: 0f
  }
  BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = LocalEdge.current)) {
    val each = sideBySide(answers.size, widest, constraints.maxWidth.toFloat() - with(density) { Space.s.toPx() })
    val now = answers.indexOfFirst { it.first == chosen }
    // Where it was, if none of them is chosen now
    var last by remember { mutableIntStateOf(now.coerceAtLeast(0)) }
    if (now >= 0) last = now
    val place by animateOffsetAsState(Offset((last % each).toFloat(), (last / each).toFloat()), Motion.settle(), label = "lens")
    val there by animateFloatAsState(if (now >= 0) 1f else 0f, tween(Motion.QUICK), label = "chosen")
    val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
    val palette = colours
    val lines = (answers.size + each - 1) / each
    val shape = if (lines > 1) Radius.control else Radius.play
    Column(
      Modifier.fillMaxWidth().then(if (onCard) Modifier.background(palette.high, shape) else if (palette.dark) Modifier.lies(shape) else Modifier.background(palette.high, shape)).padding(Space.xs).drawBehind {
        val wide = size.width / each
        val high = size.height / lines
        val (x, y) = at?.invoke()?.takeIf { lines == 1 }?.let { Offset(it, 0f) } ?: place
        val from = x.coerceIn(0f, each - 1f) * wide
        val corner = CornerRadius(high / 2)
        val topLeft = Offset(if (turned) size.width - from - wide else from, y * high)
        if (!palette.dark) drawRoundRect(palette.drop, topLeft + Offset(0f, Size.hair.toPx()), GeometrySize(wide, high), corner, alpha = there)
        drawRoundRect(palette.lens, topLeft, GeometrySize(wide, high), corner, alpha = there)
      },
    ) {
      answers.chunked(each).forEach { some ->
        Row(Modifier.fillMaxWidth()) {
          some.forEach { (answer, text) ->
            val on = answer == chosen
            Box(
              // A finger needs more than what can be seen of it
              Modifier.weight(1f).height(Size.track - Space.s).selectable(on, interactionSource = null, indication = Gives, role = Role.RadioButton) {
                if (!on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onChoose(answer)
              }.padding(horizontal = Space.xs),
              contentAlignment = Alignment.Center,
            ) { Name(held(text), if (on) palette.text else palette.muted, style = if (on) style else Type.label) }
          }
          repeat(each - some.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

/** A few short answers on a card, below what they answer. */
@Composable
fun <T> Among(title: String, answers: List<Pair<T, String>>, chosen: T, detail: String = "", onChoose: (T) -> Unit) {
  val side = if (LocalOnCard.current) Space.l else LocalEdge.current
  Column(Modifier.onCard().fillMaxWidth().padding(start = side, end = side, top = Space.m, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
    Said(title, detail)
    CompositionLocalProvider(LocalEdge provides Dp.Hairline) { OneOf(answers, chosen, onCard = true, onChoose = onChoose) }
  }
}

/** One of a few colours. [name] is read out, and a ring goes around the one that is chosen. */
@Composable
internal fun Dot(name: String, ground: Brush, on: Boolean, modifier: Modifier = Modifier, onChoose: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  val ring by animateFloatAsState(if (on) 1f else 0f, Motion.spring(), label = "ring")
  val palette = colours
  Spacer(
    modifier.size(Size.touch).selectable(on, interactionSource = null, indication = Gives, role = Role.RadioButton) {
      if (!on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
      onChoose()
    }.semantics { contentDescription = name }.drawBehind {
      val round = Size.tint.toPx() / 2
      val hair = Size.hair.toPx()
      drawCircle(ground, round)
      // White can be seen on a light page by its edge only
      drawCircle(palette.hair, round - hair / 2, style = Stroke(hair))
      if (ring > 0f) drawCircle(palette.text, round + Space.xs.toPx() * ring, style = Stroke(Size.ring.toPx()), alpha = ring.coerceIn(0f, 1f))
    },
  )
}

/** How many answers fit on a line, so that the lines are about equally long. */
internal fun sideBySide(count: Int, widest: Float, width: Float): Int {
  var lines = 1
  while (lines < count && widest * ((count + lines - 1) / lines) > width) lines++
  return ((count + lines - 1) / lines).coerceAtLeast(1)
}

/** A sign with its name below. What is on is as light as the large button. All of them are equally high: a name on two lines fits into each. */
@Composable
fun Tile(icon: ImageVector, text: String, modifier: Modifier = Modifier, on: Boolean = false, toggles: Boolean = false, onClick: () -> Unit) {
  val ground by animateColorAsState(if (on) colours.pill else colours.high, tween(Motion.QUICK), label = "ground")
  val ink = if (on) colours.onPill else colours.text
  val style = Type.caption.atMost(1.3f)
  val high = with(LocalDensity.current) { Size.icon + Space.xs + style.lineHeight.toDp() * 2 + Space.s * 2 }
  Column(
    modifier.height(high).clip(Radius.art).background(ground).then(if (toggles) Modifier.toggleable(on, role = Role.Checkbox) { onClick() } else Modifier.clickable(role = Role.Button, onClick = onClick))
      .padding(vertical = Space.s, horizontal = Space.xs),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically),
  ) {
    Icon(icon, null, Modifier.size(Size.icon), tint = ink)
    Text(text, Modifier.whole(), color = ink, style = style, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
  }
}

// To read

/** Over a group of settings. */
@Composable
fun Heading(text: String) {
  Text(text, Modifier.padding(start = LocalEdge.current, end = LocalEdge.current, top = Space.l, bottom = Space.xs).semantics { heading() }, style = Type.label, color = colours.muted)
}

/** Over a part of a page, with how many there are. With [onOpen] it leads to all of them. */
@Composable
fun Section(text: String, count: Int? = null, onOpen: (() -> Unit)? = null) {
  Row(
    Modifier.fillMaxWidth().padding(top = Space.m).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier).heightIn(min = Size.touch).padding(horizontal = Space.l),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    Text(text, Modifier.semantics { heading() }, style = Type.title)
    if (onOpen != null) Icon(Glyphs.Chevron, null, Modifier.size(Size.iconSmall), tint = colours.muted)
    if (count != null) {
      Spacer(Modifier.weight(1f))
      Text("$count", style = Type.label, color = colours.muted)
    }
  }
}

/** Ways to other apps' pages, side by side: each by the sign by which one knows it. [says] is what a screen reader reads. */
@Composable
fun Doors(names: List<String>, sign: (String) -> ImageVector?, says: (String) -> String, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
  BoxWithConstraints(modifier.fillMaxWidth()) {
    // On a narrow screen they move together first, and then they get a little smaller
    val large = minOf(Size.button, (maxWidth - Space.xs * (names.size - 1)) / names.size)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      names.forEach { name -> Round(sign(name) ?: Glyphs.Globe, says(name), size = large) { onOpen(name) } }
    }
  }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier.padding(horizontal = LocalEdge.current, vertical = Space.s), style = Type.label, color = colours.muted)
}

/** The way back, and below it the name of the page, as large as on the first pages. */
@Composable
fun PageTitle(text: String, onBack: (() -> Unit)?, end: @Composable () -> Unit = {}) {
  Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.l)) {
    Row(Modifier.fillMaxWidth().heightIn(min = Size.touch), verticalAlignment = Alignment.CenterVertically) {
      if (onBack != null) Round(Glyphs.Back, tr("Back"), onClick = onBack)
      Spacer(Modifier.weight(1f))
      end()
    }
    Text(text, Modifier.padding(top = Space.l).semantics { heading() }, style = Type.display.atMost(1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

/** How far something has gone. */
@Composable
fun Progress(part: Float, modifier: Modifier = Modifier, rest: Color = colours.track) {
  val palette = colours
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  val far by animateFloatAsState(part.coerceIn(0f, 1f), Motion.settle(), label = "far")
  Spacer(
    modifier.fillMaxWidth().height(Size.progress).drawBehind {
      val round = CornerRadius(size.height / 2)
      drawRoundRect(rest, cornerRadius = round)
      if (far <= 0f) return@drawBehind
      val wide = (size.width * far).coerceAtLeast(size.height)
      drawRoundRect(palette.accent, Offset(if (turned) size.width - wide else 0f, 0f), GeometrySize(wide, size.height), round)
    },
  )
}

/** The same while nobody knows how long it takes: a piece that runs along the line, and is longest in the middle of it. */
@Composable
fun Runs(modifier: Modifier = Modifier, rest: Color = colours.track) {
  val palette = colours
  val at = rememberInfiniteTransition(label = "runs").animateFloat(0f, 1f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "at")
  Spacer(
    modifier.fillMaxWidth().height(Size.progress).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }.drawBehind {
      val round = CornerRadius(size.height / 2)
      drawRoundRect(rest, cornerRadius = round)
      val end = at.value * 1.4f
      val from = (end - 0.4f).coerceIn(0f, 1f) * size.width
      val to = end.coerceIn(0f, 1f) * size.width
      if (to - from > size.height) drawRoundRect(palette.accent, Offset(from, 0f), GeometrySize(to - from, size.height), round)
    },
  )
}

// To write in

/** [label] stands above it when what is asked for must stay visible. */
@Composable
fun Field(
  text: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null, label: Boolean = false, secret: Boolean = false,
  keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, inner: Modifier = Modifier, clears: Boolean = true, high: Dp = Size.square, end: (@Composable () -> Unit)? = null, onChange: (String) -> Unit,
) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    if (label) Text(hint, style = Type.label, color = colours.muted)
    Row(
      Modifier.fillMaxWidth().heightIn(min = high).then(if (LocalFlat.current) Modifier.background(colours.high, Radius.play) else Modifier.lies(Radius.play)).clip(Radius.play).padding(start = Space.l + Space.xs, end = Space.xs),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      if (icon != null) Icon(icon, null, Modifier.size(Size.icon))
      Box(Modifier.weight(1f).padding(vertical = Space.xs)) {
        if (text.isEmpty() && !label) Text(hint, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(
          text, onChange, inner.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = (if (keyboard.autoCorrectEnabled == false || keyboard.keyboardType == KeyboardType.Uri) Type.body.code else Type.body).copy(color = colours.text),
          cursorBrush = SolidColor(colours.accent), keyboardOptions = keyboard, keyboardActions = actions,
          visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        )
      }
      if (text.isNotEmpty() && clears) Tap(Glyphs.Close, tr("Clear"), tint = colours.muted) { onChange("") } else if (end == null) Spacer(Modifier.width(Space.m))
      end?.invoke()
    }
  }
}

/** A question. [no] is the way out that changes nothing. What is [final] can't be undone, so its button has to be held. It [stays] where the answer takes a while. */
@Composable
fun Question(
  title: String, onClose: () -> Unit, yes: String, onYes: () -> Unit, no: String? = null, busy: Boolean = false, ready: Boolean = true, final: Boolean = false, stays: Boolean = false,
  content: @Composable () -> Unit,
) = Sheet(title, { if (!busy) onClose() }, foot = { leave ->
  val done = { if (stays) onYes() else leave(onYes) }
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    if (final) Hold(yes, Modifier.fillMaxWidth(), onAsk = done, onDone = done) else Solid(yes, Modifier.fillMaxWidth(), enabled = ready && !busy, onClick = done)
    if (no != null) Quiet(no, Modifier.fillMaxWidth(), enabled = !busy) { leave(onClose) }
  }
}) {
  CompositionLocalProvider(LocalEdge provides Dp.Hairline) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { Grouped(edge = Dp.Hairline, margin = Space.l, gap = Space.m) { content() } }
  }
}

// What a screen shows while it has nothing to show

/** Nothing there, something went wrong, or not allowed: one line, why or what to do, and one button. */
@Composable
fun Instead(icon: ImageVector, text: String, modifier: Modifier = Modifier, detail: String? = null, action: String? = null, onAction: () -> Unit = {}) {
  Column(
    modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.xxl), horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.s),
  ) {
    Icon(icon, null, Modifier.size(Size.iconHuge), tint = colours.muted)
    Text(text, Modifier.widthIn(max = Size.reading).padding(top = Space.s), style = Type.title.even, textAlign = TextAlign.Center)
    if (detail != null) Text(detail, Modifier.widthIn(max = Size.reading), style = Type.label.even, color = colours.muted, textAlign = TextAlign.Center)
    if (action != null) Solid(action, Modifier.padding(top = Space.l), onClick = onAction)
  }
}

/** Around [Instead] on a page that scrolls, so that it doesn't stick to the top there. */
@Composable
fun Middle(content: @Composable () -> Unit) {
  val high = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
  Box(Modifier.fillMaxWidth().heightIn(min = high * MIDDLE), contentAlignment = Alignment.Center) { content() }
}

/** So much of the screen is left below a title. */
private const val MIDDLE = 0.6f

/** Where something will be in a moment. It stands still: it is mostly gone before one could see it move. */
@Composable
fun Bone(modifier: Modifier, shape: Shape = Radius.art) = Spacer(modifier.background(colours.high, shape))

/** A line of text that isn't there yet. */
@Composable
internal fun BoneLine(part: Float, modifier: Modifier = Modifier) = Bone(modifier.fillMaxWidth(part).height(Space.m), Radius.play)

/** Like [VideoRow]. */
@Composable
fun RowBones(count: Int, picture: Boolean = true) {
  Column(Modifier.semantics { contentDescription = tr("Loading") }) {
    repeat(count) { n ->
      Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        if (picture) Bone(Modifier.width(Size.thumb).height(Size.thumb * 9 / 16)) else Bone(Modifier.size(Size.square), Radius.small)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
          BoneLine(if (n % 2 == 0) 0.8f else 0.6f)
          BoneLine(0.35f)
        }
      }
    }
  }
}

/** Of what lies on a light page. */
private val SHADE = Space.xs
