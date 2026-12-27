package com.mira.player.ui

import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeometrySize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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

/** The one round thing, and the one in the accent's colour. */
@Composable
fun PlayButton(icon: ImageVector, text: String, modifier: Modifier = Modifier, size: Dp = Size.play, onClick: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  Box(
    modifier.magnetic().size(size).clip(Radius.play).background(colours.accent).clickable(role = Role.Button) {
      haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
      onClick()
    },
    contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(size / 2), tint = colours.onAccent) }
}

/** The words on a button. They stay on one line: where there is no room, they get smaller, and are cut off only at the very end. */
@Composable
internal fun Name(text: String, ink: Color, modifier: Modifier = Modifier, style: TextStyle = Type.label.strong) =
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

/** What one most likely wants to do here. One on a screen. [plays] gives it the accent's colour. */
@Composable
fun Solid(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, plays: Boolean = false, onClick: () -> Unit) {
  val ground = if (!enabled) colours.high else if (plays) colours.accent else colours.text
  val ink = if (!enabled) colours.muted else if (plays) colours.onAccent else colours.background
  Row(
    modifier.heightIn(min = Size.touch).clip(Radius.control).background(ground).clickable(enabled, role = Role.Button, onClick = onClick)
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
    (if (LocalEdge.current == Dp.Hairline) modifier.flush() else modifier).heightIn(min = Size.touch).clip(Radius.control)
      .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = Space.l, vertical = Space.m),
    contentAlignment = Alignment.Center,
  ) { Name(text, if (enabled) colours.text else colours.muted) }
}

// To choose

@Composable
private fun Switch(on: Boolean) {
  val place by animateFloatAsState(if (on) 1f else 0f, Motion.settle(), label = "switch")
  val ground by animateColorAsState(if (on) colours.accent else colours.high, tween(Motion.QUICK), label = "ground")
  val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
  Box(Modifier.size(Size.switchWidth, Size.switchHeight).clip(Radius.play).background(ground).padding(Space.xs)) {
    Box(
      Modifier.graphicsLayer { translationX = towards * place * (Size.switchWidth - Size.knob - Space.s).toPx() }.squashes(on).size(Size.knob)
        .background(if (on) colours.onAccent else colours.muted, Radius.play),
    )
  }
}

@Composable
private fun Said(title: String, detail: String, modifier: Modifier = Modifier, chosen: Boolean = false) {
  Column(modifier) {
    Text(title, color = if (chosen) colours.accent else colours.text, style = if (chosen) Type.body.strong else Type.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
    if (detail.isNotEmpty()) Text(detail, style = Type.caption, color = colours.muted)
  }
}

/** How far rows and texts stand from the side. A question has an edge of its own, and what is in it begins where its title begins. */
internal val LocalEdge = staticCompositionLocalOf { Space.l }

@Composable
private fun Modifier.row() = heightIn(min = Size.touch).padding(horizontal = LocalEdge.current, vertical = Space.s)

@Composable
fun OnOff(title: String, detail: String = "", on: Boolean, onChange: (Boolean) -> Unit) {
  val haptic = LocalHapticFeedback.current
  Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) {
      haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
      onChange(it)
    }.row(),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Said(title, detail, Modifier.weight(1f))
    Switch(on)
  }
}

@Composable
fun Choice(title: String, detail: String = "", chosen: Boolean, onChoose: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onChoose).row(),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Said(title, detail, Modifier.weight(1f), chosen)
    if (chosen) Icon(Glyphs.Check, null, Modifier.size(Size.icon), tint = colours.accent)
  }
}

/** Leads somewhere, or does something at once. */
@Composable
fun Goes(title: String, detail: String = "", icon: ImageVector? = null, onClick: () -> Unit) = Goes(title, detail, icon, open = false, onClick)

@Composable
private fun Goes(title: String, detail: String, icon: ImageVector?, open: Boolean, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).row(),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    if (icon != null) Icon(icon, null, Modifier.size(Size.icon), tint = colours.muted)
    Said(title, detail, Modifier.weight(1f))
    Icon(Glyphs.Chevron, null, Modifier.size(Size.icon).rotate(if (!open) 0f else if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f), tint = colours.muted)
  }
}

@Composable
fun MoreOrLess(title: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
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
  val ink = if (value == rest) colours.muted else colours.accent
  val ground = colours.high
  // More is where the reading goes to
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.s)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f))
      Text(held(text), color = ink, style = Type.label.strong)
    }
    Canvas(
      Modifier.fillMaxWidth().height(Size.touch).semantics {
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
      fun x(at: Int) = size.width * (if (turned) range.last - at else at - range.first) / (range.last - range.first)
      val line = Size.progress.toPx()
      val top = (size.height - line) / 2
      val round = CornerRadius(line / 2)
      drawRoundRect(ground, Offset(0f, top), GeometrySize(size.width, line), round)
      drawRoundRect(ink, Offset(minOf(x(rest), x(value)), top), GeometrySize(abs(x(value) - x(rest)), line), round)
      val knob = Size.knob.toPx() / 2
      drawCircle(ink, knob, Offset(x(value).coerceIn(knob, size.width - knob), size.height / 2))
    }
  }
}

/** One of many answers, in a list that opens below it. */
@Composable
fun <T> Pick(title: String, answers: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Goes(title, answers.firstOrNull { it.first == chosen }?.second.orEmpty(), null, choosing) { choosing = !choosing }
  AnimatedVisibility(choosing, enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(tween(Motion.NORMAL)), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.QUICK))) {
    Column(Modifier.background(colours.high)) {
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
fun <T> OneOf(answers: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.label.strong
  val haptic = LocalHapticFeedback.current
  val widest = remember(answers.map { it.second }, density, style) {
    val space = with(density) { (Space.s * 2).toPx() }
    answers.maxOfOrNull { (_, text) -> measurer.measure(held(text), style, maxLines = 1, softWrap = false).size.width + space } ?: 0f
  }
  BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = Space.l)) {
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
    Box(Modifier.fillMaxWidth().clip(if (answers.size > each) Radius.control else Radius.play).background(colours.high)) {
      Box(
        Modifier.size(wide, Size.track).graphicsLayer {
          translationX = towards * place.x * wide.toPx()
          translationY = place.y * Size.track.toPx()
          alpha = there
        }.padding(Space.xs).background(pill, if (answers.size > each) Radius.art else Radius.play),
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
              ) { Text(held(text), color = ink, style = if (on) Type.label.strong else Type.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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

/** An icon with its name below. */
@Composable
fun Tile(icon: ImageVector, text: String, modifier: Modifier = Modifier, on: Boolean = false, toggles: Boolean = false, onClick: () -> Unit) {
  Column(
    // What is on stands on a ground of its own, not only in another colour
    modifier.padding(horizontal = Space.xs).heightIn(min = Size.play).clip(Radius.control).background(if (on) colours.high else Color.Transparent)
      .then(if (toggles) Modifier.toggleable(on, role = Role.Checkbox) { onClick() } else Modifier.clickable(role = Role.Button, onClick = onClick)).padding(vertical = Space.s, horizontal = Space.xs),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    val ink = if (on) colours.accent else colours.text
    Icon(icon, null, Modifier.size(Size.icon), tint = ink)
    Whole(text, ink, (if (on) Type.caption.strong else Type.caption).atMost(1.3f))
  }
}

// To read

/** Over a group of settings. */
@Composable
fun Heading(text: String) {
  Text(text, Modifier.padding(start = Space.l, end = Space.l, top = Space.xl, bottom = Space.xs).semantics { heading() }, style = Type.label.strong, color = colours.muted)
}

/** Over a part of a page, with how many there are. With [onOpen] it leads to all of them. */
@Composable
fun Section(text: String, count: Int? = null, onOpen: (() -> Unit)? = null) {
  Row(
    Modifier.fillMaxWidth().padding(top = Space.l).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier).heightIn(min = Size.touch).padding(horizontal = Space.l),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.title)
    if (count != null) Text("$count", style = Type.label, color = colours.muted)
    if (onOpen != null) Icon(Glyphs.Chevron, null, Modifier.size(Size.icon), tint = colours.muted)
  }
}

/** Ways to somewhere, side by side: a place of the same size for each, its sign, and its name below. [says] is what a screen reader reads. */
@Composable
fun Doors(names: List<String>, sign: (String) -> ImageVector?, says: (String) -> String, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
  Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    names.forEach { name ->
      Column(
        Modifier.weight(1f).clip(Radius.control).clickable(role = Role.Button, onClickLabel = says(name)) { onOpen(name) }.padding(bottom = Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s),
      ) {
        Box(Modifier.fillMaxWidth().height(Size.play).background(colours.raised, Radius.control), contentAlignment = Alignment.Center) {
          sign(name)?.let { Icon(it, null, Modifier.size(Size.icon), tint = colours.text) }
        }
        Name(name, colours.muted, style = Type.caption.strong)
      }
    }
  }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier.padding(horizontal = LocalEdge.current, vertical = Space.s), style = Type.label, color = colours.muted)
}

@Composable
fun PageTitle(text: String, onBack: () -> Unit, end: @Composable () -> Unit = {}) {
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
    Tap(Glyphs.Back, tr("Back"), onClick = onBack)
    Text(text, Modifier.weight(1f).padding(horizontal = Space.xs).semantics { heading() }, style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    end()
  }
}

/** How far a video has gone. Below its picture, never on it. */
@Composable
fun Progress(part: Float, modifier: Modifier = Modifier) {
  Box(modifier.fillMaxWidth().height(Size.progress).clip(Radius.play).background(colours.high)) {
    Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(Size.progress).clip(Radius.play).background(colours.accent))
  }
}

// To write in

/** [label] stands above it when what is asked for must stay visible. */
@Composable
fun Field(
  text: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null, label: Boolean = false, secret: Boolean = false,
  keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, inner: Modifier = Modifier, clears: Boolean = true, onChange: (String) -> Unit,
) {
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    if (label) Text(hint, style = Type.caption, color = colours.muted)
    Row(
      Modifier.fillMaxWidth().heightIn(min = Size.touch).clip(Radius.play).background(colours.high).padding(start = if (icon == null) Space.l else Space.m),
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
      if (text.isNotEmpty() && clears) Tap(Glyphs.Close, tr("Clear"), tint = colours.muted) { onChange("") } else Box(Modifier.width(Space.xs))
    }
  }
}

/** A question. [no] is the way out that changes nothing. What is [final] can't be undone, so its button has to be held. */
@Composable
fun Question(
  title: String, onClose: () -> Unit, yes: String, onYes: () -> Unit, no: String? = null, busy: Boolean = false, ready: Boolean = true, final: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
  AlertDialog(
    { if (!busy) onClose() },
    confirmButton = {
      if (final) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
          Hold(yes, Modifier.fillMaxWidth(), onAsk = onYes, onDone = onYes)
          if (no != null) Quiet(no, onClick = onClose)
        }
      } else {
        Solid(yes, enabled = ready && !busy, onClick = onYes)
      }
    },
    dismissButton = no?.takeIf { !final }?.let { { Quiet(it, enabled = !busy, onClick = onClose) } },
    title = { Text(title, style = Type.title, color = colours.text) },
    text = {
      CompositionLocalProvider(LocalEdge provides Dp.Hairline) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.m), content = content)
      }
    },
    shape = Radius.control, containerColor = colours.raised, tonalElevation = Dp.Hairline,
  )
}

// What a screen shows while it has nothing to show

/** Nothing there, something went wrong, or not allowed: one line, why or what to do, and one button. */
@Composable
fun Instead(icon: ImageVector, text: String, modifier: Modifier = Modifier, detail: String? = null, action: String? = null, onAction: () -> Unit = {}) {
  Column(
    modifier.fillMaxWidth().padding(horizontal = Space.xxl, vertical = Space.xxl), horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.s),
  ) {
    Icon(icon, null, Modifier.size(Size.iconLarge), tint = colours.muted)
    Text(text, Modifier.widthIn(max = Size.reading).padding(top = Space.s), style = Type.body.strong, textAlign = TextAlign.Center)
    if (detail != null) Text(detail, Modifier.widthIn(max = Size.reading), style = Type.label, color = colours.muted, textAlign = TextAlign.Center)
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
fun Bone(modifier: Modifier) = Box(modifier.clip(Radius.art).background(colours.high))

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
