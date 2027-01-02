package com.mira.player.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import com.mira.player.Tongue
import com.mira.player.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as Written
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * What a page is made of, whatever it shows: a list of rows or of pictures, its name above them, and the way back, which stays.
 */

/** How many things of at least [each] width fit side by side. */
internal fun columnsOf(room: Dp, each: Dp, gap: Dp = Space.m, least: Int = 2): Int = ((room + gap) / (each + gap)).toInt().coerceAtLeast(least)

private class Beside(private val room: PaddingValues, private val side: Dp) : PaddingValues {
  override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = room.calculateLeftPadding(layoutDirection) + side

  override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = room.calculateRightPadding(layoutDirection) + side

  override fun calculateTopPadding(): Dp = room.calculateTopPadding()

  override fun calculateBottomPadding(): Dp = room.calculateBottomPadding()
}

/** As high as the way back is, with what is free above it. */
internal val BAR = Space.m + Size.touch

/** A page of rows, side by side where there is room. With a [title] it has a name, and with [onBack] a way back that stays. */
@Composable
fun Rows(
  state: LazyGridState = rememberLazyGridState(), top: Dp? = null, title: String? = null, onBack: (() -> Unit)? = null, end: @Composable () -> Unit = {}, says: (Int) -> String? = { null }, content: LazyGridScope.() -> Unit,
) = Listed(state, GridCells.Adaptive(Size.column), Dp.Hairline, Dp.Hairline, top, title, onBack, end, says, content)

/** A page of pictures, [columns] of them side by side. What goes [across] the page reaches over its [side]s. */
@Composable
internal fun Pictures(
  state: LazyGridState, columns: Int, gap: Dp = Space.m, side: Dp = Space.l, top: Dp? = null, title: String? = null, onBack: (() -> Unit)? = null, end: @Composable () -> Unit = {}, says: (Int) -> String? = { null },
  content: LazyGridScope.() -> Unit,
) = Listed(state, GridCells.Fixed(columns), gap, side, top, title, onBack, end, says, content)

@Composable
private fun Listed(
  state: LazyGridState, cells: GridCells, gap: Dp, side: Dp, top: Dp?, title: String?, onBack: (() -> Unit)?, end: @Composable () -> Unit, says: (Int) -> String?, content: LazyGridScope.() -> Unit,
) = Box(Modifier.fillMaxSize()) {
  val room = spacing(top)
  val padding = remember(room, side) { if (side > Dp.Hairline) Beside(room, side) else room }
  LazyVerticalGrid(
    cells, Modifier.fillMaxSize().then(if (title != null) Modifier.leavesUnderTheBar() else Modifier), state, contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(gap),
  ) {
    if (title != null) across("title", side) { LargeTitle(title) }
    content()
  }
  if (title != null) Bar(title, onBack, end) { if (state.firstVisibleItemIndex > 0) Float.MAX_VALUE else state.firstVisibleItemScrollOffset.toFloat() }
  Runner(state, says)
}

/** A page whose things are few, one below the other. */
@Composable
fun Scrolls(title: String, onBack: (() -> Unit)?, state: ScrollState = rememberScrollState(), end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
  Column(Modifier.fillMaxSize().leavesUnderTheBar().verticalScroll(state).padding(spacing())) {
    LargeTitle(title)
    content()
  }
  Bar(title, onBack, end) { state.value.toFloat() }
}

/** A page that doesn't scroll, or whose inside does. */
@Composable
fun Stands(title: String, onBack: (() -> Unit)?, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
  Column(Modifier.fillMaxSize().padding(spacing())) {
    LargeTitle(title)
    content()
  }
  Bar(title, onBack, end) { 0f }
}

@Composable
private fun Modifier.leavesUnderTheBar(): Modifier {
  val clock = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
  return leavesAbove { clock + BAR.toPx() }
}

/** The name of a page, below the place where the way back stands. */
@Composable
private fun LargeTitle(text: String) =
  Text(text, Modifier.fillMaxWidth().padding(top = BAR + Space.l, start = Space.l, end = Space.l, bottom = Space.l).semantics { heading() }, style = Type.display.atMost(1.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)

/**
 * The way back, and what one can do with the whole page. Once its large name has gone up, a small one stands between them. [over] says whether
 * a picture lies below it right now, and is null where there is none.
 */
@Composable
internal fun Bar(title: String, onBack: (() -> Unit)?, end: @Composable () -> Unit, over: Boolean? = null, gone: () -> Float) = Row(
  Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(start = Space.l, end = Space.l, top = Space.m).height(Size.touch),
  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
) {
  if (onBack == null) Spacer(Modifier.size(Size.touch)) else if (over == null) Round(Glyphs.Back, tr("Back"), onClick = onBack) else Staying(Glyphs.Back, tr("Back"), over, onBack)
  Text(
    title,
    Modifier.weight(1f).graphicsLayer {
      // The large one is gone by then
      val from = (Space.l + Space.xl).toPx()
      alpha = ((gone() - from) / Space.l.toPx()).coerceIn(0f, 1f)
      translationY = (1f - alpha) * Space.s.toPx()
    }.clearAndSetSemantics { },
    style = Type.body.strong, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
  )
  Box(Modifier.widthIn(min = Size.touch), contentAlignment = Alignment.CenterEnd) { end() }
}

internal fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }

/** On a page of pictures, something that is as wide as the page itself. */
internal fun LazyGridScope.across(key: String, side: Dp = Space.l, content: @Composable () -> Unit) = whole(key) { Box(Modifier.bleeds(side)) { content() } }

/** Goes over the edges of a page by as much as its pictures keep clear of them. */
internal fun Modifier.bleeds(side: Dp): Modifier = if (side <= Dp.Hairline) this else layout { part, room ->
  val by = side.roundToPx()
  val whole = part.measure(room.offset(horizontal = by * 2))
  layout(room.maxWidth, whole.height) { whole.placeRelative(-by, 0) }
}

/** From one edge of the screen to the other, where a page keeps clear of the camera at its side. */
@Composable
internal fun Modifier.toTheEdges(): Modifier {
  val phone = WindowInsets.safeDrawing
  return layout { part, room ->
    val left = phone.getLeft(this, layoutDirection)
    val whole = part.measure(room.offset(horizontal = left + phone.getRight(this, layoutDirection)))
    layout(room.maxWidth, whole.height) { whole.place(-left, 0) }
  }
}

/** Gets one far in a long list at once. Only there where there is far to go, and while something moves. [says] tells what is at a place. */
@Composable
internal fun BoxScope.Runner(state: LazyGridState, says: (Int) -> String?) {
  val far by remember(state) { derivedStateOf { state.layoutInfo.let { it.totalItemsCount > FAR && it.totalItemsCount > it.visibleItemsInfo.size * 3 } } }
  if (!far) return
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  var held by remember { mutableStateOf(false) }
  var there by remember { mutableStateOf(false) }
  // Where the finger is, because the list may still be on its way
  var at by remember { mutableFloatStateOf(0f) }
  LaunchedEffect(state.isScrollInProgress, held) {
    if (state.isScrollInProgress || held) {
      there = true
    } else {
      delay(1_500)
      there = false
    }
  }
  val part by remember(state) {
    derivedStateOf {
      val shown = state.layoutInfo.visibleItemsInfo.size
      (state.firstVisibleItemIndex.toFloat() / (state.layoutInfo.totalItemsCount - shown).coerceAtLeast(1)).coerceIn(0f, 1f)
    }
  }
  val bars = spacing()
  val reading = LocalLayoutDirection.current
  AnimatedVisibility(
    there, Modifier.align(Alignment.TopEnd).padding(start = bars.calculateStartPadding(reading), end = bars.calculateEndPadding(reading), top = bars.calculateTopPadding(), bottom = bars.calculateBottomPadding()),
    enter = fadeIn(tween(Motion.QUICK)), exit = fadeOut(tween(Motion.NORMAL)),
  ) {
    BoxWithConstraints(Modifier.fillMaxHeight()) {
      val way = with(LocalDensity.current) { (maxHeight - Size.rowTall).toPx() }.coerceAtLeast(1f)
      Row(
        Modifier.offset { IntOffset(0, ((if (held) at else part) * way).roundToInt()) }.height(Size.rowTall), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
      ) {
        val text = if (held) says(state.firstVisibleItemIndex) else null
        if (text != null) Text(text, Modifier.background(colours.pill, Radius.play).padding(horizontal = Space.l, vertical = Space.s), color = colours.onPill, style = Type.label.strong)
        Box(
          Modifier.size(Size.icon, Size.rowTall).systemGestureExclusion().pointerInput(way) {
            fun go(to: Float) {
              at = to.coerceIn(0f, 1f)
              val info = state.layoutInfo
              val index = (at * (info.totalItemsCount - info.visibleItemsInfo.size)).roundToInt().coerceIn(0, info.totalItemsCount - 1)
              scope.launch { state.scrollToItem(index) }
            }
            detectVerticalDragGestures(
              onDragStart = {
                at = part
                held = true
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
              },
              onDragEnd = { held = false }, onDragCancel = { held = false },
            ) { finger, by ->
              finger.consume()
              go(at + by / way)
            }
          }.clearAndSetSemantics { },
          contentAlignment = Alignment.CenterEnd,
        ) { Spacer(Modifier.padding(end = Space.xs).size(Size.progress, Size.touch).background(if (held) colours.text else colours.muted, Radius.play)) }
      }
    }
  }
}

/** From so many things on, a list is long. */
private const val FAR = 40

// When something came

private fun dateOf(seconds: Long): LocalDate = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()

/** As one would say it: today, yesterday, a day of the week, or a date. [inside] is for where it doesn't begin the line. */
internal fun dayOf(seconds: Long, today: LocalDate = LocalDate.now(), inside: Boolean = false): String {
  if (seconds <= 0) return ""
  val day = dateOf(seconds)
  val ago = ChronoUnit.DAYS.between(day, today)
  return when {
    ago <= 1 -> (if (ago == 1L) tr("Yesterday") else tr("Today")).let { word -> if (inside) word.replaceFirstChar { it.lowercase(Tongue.locale) } else word }
    // Some languages write these with a small letter, others never
    ago < 7 -> day.dayOfWeek.getDisplayName(Written.FULL_STANDALONE, Tongue.locale).let { word -> if (inside) word else word.replaceFirstChar { it.titlecase(Tongue.locale) } }
    else -> written(day, if (day.year == today.year) "d MMM" else "d MMM yyyy")
  }
}

/** Over a part of a long wall of pictures: this week, or a month. */
internal fun monthOf(seconds: Long, today: LocalDate = LocalDate.now()): String {
  val day = dateOf(seconds)
  return if (ChronoUnit.DAYS.between(day, today) < 7) tr("This week") else written(day, if (day.year == today.year) "LLLL" else "LLLL yyyy").replaceFirstChar { it.titlecase(Tongue.locale) }
}

/** With its parts in the order in which one writes them there. */
private fun written(day: LocalDate, what: String): String =
  DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Tongue.locale, what.replace(" ", "")) ?: what, Tongue.locale).format(day)
