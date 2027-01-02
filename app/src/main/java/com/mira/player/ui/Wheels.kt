package com.mira.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import com.mira.player.held
import com.mira.player.tr
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** So many lines of a wheel can be seen, and the middle one counts. */
private const val LINES = 5

/** Values on a wheel. It turns with the finger, and comes to rest at one of them. */
@Composable
internal fun Wheel(count: Int, at: Int, name: String, modifier: Modifier = Modifier, text: (Int) -> String, onChange: (Int) -> Unit) {
  val state = rememberPagerState(at) { count }
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val change by rememberUpdatedState(onChange)
  LaunchedEffect(state) {
    snapshotFlow { state.currentPage }.drop(1).collect {
      haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
      change(it)
    }
  }
  VerticalPager(
    state,
    modifier.height(Size.track * LINES).semantics(mergeDescendants = true) {
      contentDescription = name
      stateDescription = text(state.currentPage)
      progressBarRangeInfo = ProgressBarRangeInfo(state.currentPage.toFloat(), 0f..(count - 1).toFloat(), count - 2)
      setProgress {
        scope.launch { state.animateScrollToPage(it.roundToInt().coerceIn(0, count - 1)) }
        true
      }
    },
    contentPadding = PaddingValues(vertical = Size.track * (LINES / 2)), pageSize = PageSize.Fixed(Size.track), beyondViewportPageCount = LINES / 2 + 1,
    flingBehavior = PagerDefaults.flingBehavior(state, PagerSnapDistance.atMost(count)),
  ) { n ->
    Box(
      Modifier.fillMaxSize().graphicsLayer {
        // As on a drum: what is further from the middle turns away
        val away = abs((state.currentPage - n) + state.currentPageOffsetFraction)
        alpha = (1f - away * 0.36f).coerceIn(0.12f, 1f)
        scaleX = 1f - away * 0.08f
        scaleY = scaleX
      }.clickable(interactionSource = null, indication = null) { scope.launch { state.animateScrollToPage(n) } }.clearAndSetSemantics { },
      contentAlignment = Alignment.Center,
    ) { Text(held(text(n)), style = Type.title, maxLines = 1) }
  }
}

/** Hours, minutes, and seconds if [seconds] is there, side by side. [hours] is how many there are to choose from. */
@Composable
internal fun Wheels(hours: Int, hour: Int, minute: Int, second: Int?, modifier: Modifier = Modifier, onChange: (Int, Int, Int) -> Unit) {
  var now by remember { mutableStateOf(Triple(hour, minute, second ?: 0)) }
  fun take(new: Triple<Int, Int, Int>) {
    now = new
    onChange(new.first, new.second, new.third)
  }
  val ground = colours.high
  // Time is read from the left in every language
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(
      modifier.fillMaxWidth().drawBehind {
        val high = Size.track.toPx()
        drawRoundRect(ground, Offset(0f, (size.height - high) / 2), Area(size.width, high), CornerRadius(Corner.small.toPx()))
      },
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
      val two: (Int) -> String = { it.toString().padStart(2, '0') }
      if (hours > 1) {
        Wheel(hours, hour.coerceIn(0, hours - 1), tr("Hours"), Modifier.width(Size.tile), { if (second != null) "$it" else two(it) }) { take(now.copy(first = it)) }
        Text(":", style = Type.title)
      }
      Wheel(60, minute, tr("Minutes"), Modifier.width(Size.tile), two) { take(now.copy(second = it)) }
      if (second != null) {
        Text(":", style = Type.title)
        Wheel(60, second, tr("Seconds"), Modifier.width(Size.tile), two) { take(now.copy(third = it)) }
      }
    }
  }
}
