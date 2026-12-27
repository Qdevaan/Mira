package com.mira.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
fun Round(icon: ImageVector, text: String, modifier: Modifier = Modifier, size: Dp = Size.touch, ground: Color = colours.high, ink: Color = colours.text, enabled: Boolean = true, onClick: () -> Unit) {
  Box(
    modifier.magnetic().size(maxOf(size, Size.touch)).clip(Radius.play).clickable(enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.size(size).background(ground, Radius.play), contentAlignment = Alignment.Center) { Icon(icon, text, Modifier.size(Size.icon), tint = ink) }
  }
}

/** The one round thing, and the one in the accent's colour. While a video [runs], its corners come out. */
@Composable
fun PlayButton(icon: ImageVector, text: String, modifier: Modifier = Modifier, size: Dp = Size.play, runs: Boolean = false, onClick: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  val part by animateFloatAsState(if (runs) 1f else 0f, Motion.spring(), label = "corners")
  Box(
    modifier.magnetic().size(size).clip(Radius.running(part.coerceIn(0f, 1f))).background(colours.accent).clickable(role = Role.Button) {
      haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
      onClick()
    },
    contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(size * 0.45f), tint = colours.onAccent) }
}

/** The words on a button. They stay on one line: where there is no room, they get smaller, and are cut off only at the very end. */
@Composable
internal fun Name(text: String, ink: Color, modifier: Modifier = Modifier, style: TextStyle = Type.body.strong) =
  Text(text, modifier.fits(), color = ink, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

private fun Modifier.fits() = layout { words, room ->
  val most = if (room.hasBoundedWidth) (room.maxWidth / LEAST).toInt() else Constraints.Infinity
  val whole = words.measure(Constraints(maxWidth = most))
  val part = if (room.hasBoundedWidth && whole.width > room.maxWidth) room.maxWidth.toFloat() / whole.width else 1f
  val wide = (whole.width * part).roundToInt()
  val high = (whole.height * part).roundToInt()
  layout(wide, high) {
    whole.placeWithLayer((wide - whole.width) / 2, (high - whole.height) / 2) {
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

/** What one most likely wants to do here. One on a screen. [plays] is for what begins a video or a download. */
@Composable
fun Solid(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, plays: Boolean = false, onClick: () -> Unit) {
  val ground = if (!enabled) colours.high else if (plays) colours.accent else colours.text
  val ink = if (!enabled) colours.muted else if (plays) colours.onAccent else colours.background
  Row(
    modifier.presses().heightIn(min = Size.button).clip(Radius.play).background(ground).clickable(enabled, role = Role.Button, onClick = onClick)
      .padding(horizontal = Space.xl, vertical = Space.m),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon), tint = ink)
    Name(text, ink)
  }
}

/** Everything else that one can do. */
@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
  Box(
    (if (LocalEdge.current == Dp.Hairline) modifier.flush() else modifier).heightIn(min = Size.touch).clip(Radius.play)
      .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = Space.l, vertical = Space.m),
    contentAlignment = Alignment.Center,
  ) { Name(text, if (enabled) colours.accent else colours.muted, style = Type.label.strong) }
}

// To choose

@Composable
private fun Switch(on: Boolean) {
  val place by animateFloatAsState(if (on) 1f else 0f, Motion.spring(), label = "switch")
  val ground by animateColorAsState(if (on) colours.accent else colours.high, tween(Motion.QUICK), label = "ground")
  val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
  Box(Modifier.size(Size.switchWidth, Size.switchHeight).clip(Radius.play).background(ground).padding(Space.xs)) {
    Box(
      Modifier.graphicsLayer { translationX = towards * place * (Size.switchWidth - Size.knob - Space.s).toPx() }.squashes(on).size(Size.knob)
        .background(if (on) colours.onAccent else colours.text, Radius.play),
    )
  }
}

@Composable
private fun Said(title: String, detail: String, modifier: Modifier = Modifier, chosen: Boolean = false, strong: Boolean = false) {
  Column(modifier) {
    Text(title, color = if (chosen) colours.accent else colours.text, style = if (chosen || strong) Type.body.strong else Type.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(detail, style = Type.caption, color = colours.muted)
  }
}

/** A sign on a coloured place of its own. By its colour, one finds a thing again before one has read its name. */
@Composable
fun Sign(icon: ImageVector, hue: Hue, modifier: Modifier = Modifier) {
  Box(modifier.size(Size.sign).background(hue.colour, Radius.small), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.icon), tint = Hue.ink) }
}

/** How far cards and texts stand from the side. */
internal val LocalEdge = staticCompositionLocalOf { Space.l }

/** Whether rows lie on a card, which then has the edge. */
internal val LocalOnCard = staticCompositionLocalOf { false }

@Composable
private fun Modifier.row(high: Dp = Size.button) = heightIn(min = high).padding(horizontal = if (LocalOnCard.current) Space.l else LocalEdge.current, vertical = Space.s)

/** Where the words of a row begin. */
private fun indentOf(icon: ImageVector?): Dp = if (icon == null) Space.l else Space.l + Size.sign + Space.m

@Composable
fun OnOff(title: String, detail: String = "", on: Boolean, icon: ImageVector? = null, hue: Hue = Hue.SLATE, onChange: (Boolean) -> Unit) {
  val haptic = LocalHapticFeedback.current
  Row(
    Modifier.onCard(indentOf(icon)).fillMaxWidth().toggleable(on, role = Role.Switch) {
      haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
      onChange(it)
    }.row(if (icon != null) Size.row else Size.button),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    if (icon != null) Sign(icon, hue)
    Said(title, detail, Modifier.weight(1f), strong = icon != null)
    Switch(on)
  }
}

@Composable
fun Choice(title: String, detail: String = "", chosen: Boolean, onChoose: () -> Unit) {
  Row(
    Modifier.onCard().fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onChoose).row(),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Said(title, detail, Modifier.weight(1f), chosen)
    // Its place stays, so that no text breaks in another way
    if (chosen) Icon(Glyphs.Check, null, Modifier.size(Size.icon), tint = colours.accent) else Spacer(Modifier.size(Size.icon))
  }
}

/** Leads somewhere, or does something at once. */
@Composable
fun Goes(title: String, detail: String = "", icon: ImageVector? = null, hue: Hue = Hue.SLATE, onClick: () -> Unit) = Goes(title, detail, icon, hue, open = false, onClick)

@Composable
private fun Goes(title: String, detail: String, icon: ImageVector?, hue: Hue, open: Boolean, onClick: () -> Unit) {
  Row(
    Modifier.onCard(indentOf(icon)).fillMaxWidth().clickable(role = Role.Button, onClick = onClick).row(if (icon != null) Size.row else Size.button),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    if (icon != null) Sign(icon, hue)
    Said(title, detail, Modifier.weight(1f), strong = icon != null)
    val way by animateFloatAsState(if (!open) 0f else if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f, tween(Motion.NORMAL), label = "arrow")
    Icon(Glyphs.Chevron, null, Modifier.size(Size.iconSmall).rotate(way), tint = colours.muted)
  }
}

@Composable
fun MoreOrLess(title: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
  Row(Modifier.onCard().fillMaxWidth().heightIn(min = Size.button).padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f))
    Tap(Glyphs.Remove, tr("Less: {0}", title), onClick = onLess)
    Text(held(value), Modifier.widthIn(min = Size.time), style = Type.label.strong, textAlign = TextAlign.Center)
    Tap(Glyphs.Add, tr("More: {0}", title), onClick = onMore)
  }
}

/** A value one finds by moving a finger. It rests at [rest] when it comes near. */
@Composable
fun Slide(title: String, value: Int, range: IntRange, text: String, rest: Int = 0, onChange: (Int) -> Unit) {
  val haptic = LocalHapticFeedback.current
  val change by rememberUpdatedState(onChange)
  val now by rememberUpdatedState(value)
  val accent = colours.accent
  val onAccent = colours.onAccent
  val ground = colours.high
  // More is where the reading goes to
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  Column(Modifier.onCard().fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f))
      Text(held(text), color = if (value == rest) colours.muted else colours.accent, style = Type.label.strong)
    }
    Canvas(
      Modifier.fillMaxWidth().height(Size.slide).clip(Radius.play).background(ground).semantics {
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
          if (new == rest) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
          change(new)
        }
        coroutineScope {
          launch { detectTapGestures { to(it.x) } }
          launch { detectHorizontalDragGestures { finger, _ -> to(finger.position.x) } }
        }
      },
    ) {
      // The bar stands at the end of what is filled, and always inside
      val bar = Size.bar.toPx()
      val end = size.height / 2
      val part = (value - range.first).toFloat() / (range.last - range.first)
      val at = end + (size.width - end * 2) * part
      fun x(from: Float, wide: Float) = if (turned) size.width - from - wide else from
      drawRoundRect(accent, Offset(x(0f, at + end), 0f), GeometrySize(at + end, size.height), CornerRadius(end))
      // Where it rests, if that isn't at the beginning
      val still = end + (size.width - end * 2) * (rest - range.first) / (range.last - range.first)
      if (rest > range.first && rest < range.last && value != rest) drawCircle(if (still < at) onAccent else accent, bar / 2, Offset(if (turned) size.width - still else still, size.height / 2), alpha = 0.6f)
      val high = Size.barHigh.toPx()
      drawRoundRect(onAccent, Offset(x(at - bar / 2, bar), (size.height - high) / 2), GeometrySize(bar, high), CornerRadius(bar / 2))
    }
  }
}

/** One of many answers, in a list that opens below it. */
@Composable
fun <T> Pick(title: String, answers: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Goes(title, answers.firstOrNull { it.first == chosen }?.second.orEmpty(), null, Hue.SLATE, choosing) { choosing = !choosing }
  AnimatedVisibility(choosing, Modifier.onCard(), enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(tween(Motion.NORMAL)), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.QUICK))) {
    Column(Modifier.background(colours.high.copy(alpha = 0.5f))) {
      answers.forEach { (answer, text) ->
        Choice(text, chosen = answer == chosen) {
          onChoose(answer)
          choosing = false
        }
      }
    }
  }
}

/** A few short answers side by side, on more than one line if the words need the room. A pill glides to the chosen one. */
@Composable
fun <T> OneOf(answers: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, ground: Color = colours.raised, onChoose: (T) -> Unit) {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.label.strong
  val haptic = LocalHapticFeedback.current
  val widest = remember(answers.map { it.second }, density, style) {
    val space = with(density) { (Space.s * 2).toPx() }
    answers.maxOfOrNull { (_, text) -> measurer.measure(held(text), style, maxLines = 1, softWrap = false).size.width + space } ?: 0f
  }
  BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = LocalEdge.current)) {
    val each = sideBySide(answers.size, widest, constraints.maxWidth.toFloat())
    val wide = maxWidth / each
    val at = answers.indexOfFirst { it.first == chosen }
    // Where it was, if none of them is chosen now
    var last by remember { mutableIntStateOf(at.coerceAtLeast(0)) }
    if (at >= 0) last = at
    val place by animateOffsetAsState(Offset((last % each).toFloat(), (last / each).toFloat()), Motion.spring(), label = "pill")
    val there by animateFloatAsState(if (at >= 0) 1f else 0f, tween(Motion.QUICK), label = "chosen")
    val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val pill = colours.accent
    Box(Modifier.fillMaxWidth().clip(if (answers.size > each) Radius.control else Radius.play).background(ground)) {
      Box(
        Modifier.size(wide, Size.track).graphicsLayer {
          translationX = towards * place.x * wide.toPx()
          translationY = place.y * Size.track.toPx()
          alpha = there
        }.padding(Space.xs).background(pill, Radius.play),
      )
      Column {
        answers.chunked(each).forEach { some ->
          Row(Modifier.fillMaxWidth()) {
            some.forEach { (answer, text) ->
              val on = answer == chosen
              val ink by animateColorAsState(if (on) colours.onAccent else colours.muted, tween(Motion.QUICK), label = "ink")
              Box(
                Modifier.weight(1f).height(Size.track).clip(Radius.play).selectable(on, role = Role.RadioButton) {
                  if (!on) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                  onChoose(answer)
                }.padding(horizontal = Space.xs),
                contentAlignment = Alignment.Center,
              ) { Text(held(text), color = ink, style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            repeat(each - some.size) { Spacer(Modifier.weight(1f)) }
          }
        }
      }
    }
  }
}

/** How many answers fit on a line, so that the lines are about equally long. */
internal fun sideBySide(count: Int, widest: Float, width: Float): Int {
  var lines = 1
  while (lines < count && widest * ((count + lines - 1) / lines) > width) lines++
  return ((count + lines - 1) / lines).coerceAtLeast(1)
}

/** A name on two lines at most. A word that is too long gets smaller letters, and isn't broken in two. */
@Composable
private fun Whole(text: String, ink: Color, style: TextStyle) = BoxWithConstraints(contentAlignment = Alignment.Center) {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val longest = remember(text, style, density) { text.split(' ').maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } }
  val fitting = if (longest > constraints.maxWidth) style.smaller(constraints.maxWidth.toFloat() / longest) else style
  Text(text, color = ink, style = fitting, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
}

/** An icon on a round place, with its name below. What is on takes the accent, and its corners come out. */
@Composable
fun Tile(icon: ImageVector, text: String, modifier: Modifier = Modifier, on: Boolean = false, toggles: Boolean = false, onClick: () -> Unit) {
  val part by animateFloatAsState(if (on) 1f else 0f, Motion.spring(), label = "corners")
  val ground by animateColorAsState(if (on) colours.accent else colours.high, tween(Motion.QUICK), label = "ground")
  Column(
    modifier.clip(Radius.art).then(if (toggles) Modifier.toggleable(on, role = Role.Checkbox) { onClick() } else Modifier.clickable(role = Role.Button, onClick = onClick))
      .padding(vertical = Space.s, horizontal = Space.xs),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs + Space.xs / 2),
  ) {
    Box(Modifier.size(Size.quick).background(ground, Radius.pressed(part.coerceIn(0f, 1f))), contentAlignment = Alignment.Center) {
      Icon(icon, null, Modifier.size(Size.icon), tint = if (on) colours.onAccent else colours.text)
    }
    Whole(text, colours.text, (if (on) Type.caption.strong else Type.caption).atMost(1.3f))
  }
}

// To read

/** Over a group of settings. */
@Composable
fun Heading(text: String) {
  Text(text, Modifier.padding(start = LocalEdge.current + Space.s, end = LocalEdge.current, top = Space.xl, bottom = Space.s).semantics { heading() }, style = Type.body.strong)
}

/** Over a part of a page, with how many there are. With [onOpen] it leads to all of them. */
@Composable
fun Section(text: String, count: Int? = null, onOpen: (() -> Unit)? = null) {
  Row(
    Modifier.fillMaxWidth().padding(top = Space.l).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier).heightIn(min = Size.touch).padding(start = Space.xl, end = Space.xl),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
  ) {
    Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.title)
    if (count != null) Text("$count", style = Type.label, color = colours.muted)
    if (onOpen != null) Icon(Glyphs.Chevron, null, Modifier.size(Size.iconSmall), tint = colours.muted)
  }
}

/** Ways to other apps' pages, side by side: each sign in the colours by which one knows it, and its name below. [says] is what a screen reader reads. */
@Composable
fun Doors(names: List<String>, sign: (String) -> ImageVector?, says: (String) -> String, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
  Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    names.forEach { name ->
      // A black one would be lost on black
      val (ground, ink) = doorOf(name)
      Column(
        Modifier.width(Size.door).presses().clip(Radius.small).clickable(role = Role.Button, onClickLabel = says(name)) { onOpen(name) }.padding(bottom = Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs + Space.xs / 2),
      ) {
        Box(Modifier.size(Size.door).background(if (ground == colours.background) colours.high else ground, Radius.door), contentAlignment = Alignment.Center) {
          sign(name)?.let { Icon(it, null, Modifier.size(Size.iconLarge), tint = ink) }
        }
        Name(name, colours.text, style = Type.caption)
      }
    }
  }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier.padding(horizontal = LocalEdge.current.let { if (it == Dp.Hairline) it else it + Space.s }, vertical = Space.s), style = Type.label, color = colours.muted)
}

/** The way back, and below it the name of the page, as large as on the first pages. */
@Composable
fun PageTitle(text: String, onBack: (() -> Unit)?, end: @Composable () -> Unit = {}) {
  Column(Modifier.fillMaxWidth().padding(bottom = Space.s)) {
    Row(Modifier.fillMaxWidth().heightIn(min = Size.button).padding(horizontal = Space.m), verticalAlignment = Alignment.CenterVertically) {
      if (onBack != null) Round(Glyphs.Back, tr("Back"), ground = colours.raised, onClick = onBack)
      Spacer(Modifier.weight(1f))
      end()
    }
    Text(text, Modifier.padding(start = Space.xl, end = Space.xl, top = Space.xs).semantics { heading() }, style = Type.display.atMost(1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
  }
}

/** How far something has gone. */
@Composable
fun Progress(part: Float, modifier: Modifier = Modifier, rest: Color = colours.high) {
  Box(modifier.fillMaxWidth().height(Size.progress).clip(Radius.play).background(rest)) {
    Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(Size.progress).clip(Radius.play).background(colours.accent))
  }
}

// To write in

/** [label] stands above it when what is asked for must stay visible. */
@Composable
fun Field(
  text: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null, label: Boolean = false, secret: Boolean = false,
  keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, inner: Modifier = Modifier, clears: Boolean = true, ground: Color = colours.raised, end: (@Composable () -> Unit)? = null, onChange: (String) -> Unit,
) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    if (label) Text(hint, Modifier.padding(start = Space.s), style = Type.label.strong)
    Row(
      Modifier.fillMaxWidth().heightIn(min = Size.button).clip(Radius.play).background(ground).padding(start = if (icon == null) Space.xl else Space.l),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      if (icon != null) Icon(icon, null, Modifier.size(Size.icon), tint = colours.muted)
      Box(Modifier.weight(1f)) {
        if (text.isEmpty() && !label) Text(hint, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BasicTextField(
          text, onChange, inner.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = (if (keyboard.autoCorrectEnabled == false || keyboard.keyboardType == KeyboardType.Uri) Type.body.code else Type.body).copy(color = colours.text),
          cursorBrush = SolidColor(colours.accent), keyboardOptions = keyboard, keyboardActions = actions,
          visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        )
      }
      if (text.isNotEmpty() && clears) Tap(Glyphs.Close, tr("Clear"), tint = colours.muted) { onChange("") } else if (end == null) Box(Modifier.width(Space.xl))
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
    if (final) Hold(yes, Modifier.fillMaxWidth(), onAsk = done, onDone = done) else Solid(yes, Modifier.fillMaxWidth(), enabled = ready && !busy, plays = true, onClick = done)
    if (no != null) Quiet(no, Modifier.fillMaxWidth(), enabled = !busy) { leave(onClose) }
  }
}) {
  CompositionLocalProvider(LocalEdge provides Dp.Hairline) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { Grouped(edge = Space.m, margin = Space.xl, gap = Space.m) { content() } }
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
    Box(Modifier.size(Size.playLarge).background(colours.raised, Radius.control), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Size.iconLarge), tint = colours.accent) }
    Text(text, Modifier.widthIn(max = Size.reading).padding(top = Space.m), style = Type.title, textAlign = TextAlign.Center)
    if (detail != null) Text(detail, Modifier.widthIn(max = Size.reading), style = Type.label, color = colours.muted, textAlign = TextAlign.Center)
    if (action != null) Solid(action, Modifier.padding(top = Space.l), plays = true, onClick = onAction)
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
fun Bone(modifier: Modifier) = Box(modifier.clip(Radius.small).background(colours.raised))

/** A line of text that isn't there yet. */
@Composable
private fun BoneLine(part: Float, modifier: Modifier = Modifier) = Bone(modifier.fillMaxWidth(part).height(Space.m))

/** Like [VideoRow]. */
@Composable
fun RowBones(count: Int, picture: Boolean = true) {
  Column(Modifier.semantics { contentDescription = tr("Loading") }) {
    repeat(count) { n ->
      Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        if (picture) Bone(Modifier.width(Size.thumb).height(Size.thumb * 9 / 16)) else Bone(Modifier.size(Size.icon))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
          BoneLine(if (n % 2 == 0) 0.8f else 0.6f)
          BoneLine(0.35f)
        }
      }
    }
  }
}
