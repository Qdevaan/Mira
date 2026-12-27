package com.mira.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.mira.player.said
import com.mira.player.tr
import kotlin.math.abs

/** The pages next to each other. One goes from one to the other with a swipe, or down here. */
enum class Tab(private val english: String) {
  WATCH(said("Watch")), SHOWS(said("Shows")), FOLDERS(said("Folders")), PERSONAL(said("Personal"));

  val title: String get() = tr(english)
}

/** The pill is exactly where the pages are, also while a finger still moves them. */
@Composable
internal fun TabBar(tabs: List<Tab>, state: PagerState, onPick: (Int) -> Unit) {
  val haptic = LocalHapticFeedback.current
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.label.strong
  val words = tabs.map { it.title }
  val widest = remember(words, density) { words.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } }
  Box(
    Modifier.fillMaxWidth().background(colours.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = Space.l, vertical = Space.s),
    contentAlignment = Alignment.Center,
  ) {
    BoxWithConstraints(Modifier.widthIn(max = Size.reading).fillMaxWidth().height(Size.track).clip(Radius.play).background(colours.high)) {
      val wide = maxWidth / tabs.size
      val room = with(density) { (wide - Space.l).toPx() }
      val fitting = if (widest > room) style.smaller(room / widest) else style
      val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
      val pill = colours.accent
      Box(
        Modifier.size(wide, Size.track).graphicsLayer { translationX = towards * (state.currentPage + state.currentPageOffsetFraction) * wide.toPx() }
          .padding(Space.xs).background(pill, Radius.play),
      )
      Row(Modifier.fillMaxWidth()) {
        tabs.forEachIndexed { n, tab ->
          val near = (1f - abs(state.currentPage + state.currentPageOffsetFraction - n)).coerceIn(0f, 1f)
          Box(
            Modifier.weight(1f).height(Size.track).clip(Radius.play).selectable(state.targetPage == n, role = Role.Tab) {
              haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
              onPick(n)
            },
            contentAlignment = Alignment.Center,
          ) { Text(tab.title, color = lerp(colours.text, colours.onAccent, near), style = fitting, maxLines = 1, overflow = TextOverflow.Clip) }
        }
      }
    }
  }
}

/** The name of the page. The magnifying glass opens up into the field, over all of it. */
@Composable
internal fun TopRow(title: String, asked: String?, onAsk: (String?) -> Unit, onLink: () -> Unit, onSettings: () -> Unit) {
  val open = asked != null
  val part by animateFloatAsState(if (open) 1f else 0f, Motion.settle(), label = "search")
  val first = remember { FocusRequester() }
  LaunchedEffect(open) { if (open && asked!!.isEmpty()) runCatching { first.requestFocus() } }
  BoxWithConstraints(
    Modifier.fillMaxWidth().background(colours.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(start = Space.l, end = Space.s).height(Size.play),
    contentAlignment = Alignment.CenterEnd,
  ) {
    if (part < 1f) {
      Row(Modifier.fillMaxWidth().graphicsLayer { alpha = 1f - part }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.display.atMost(1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        // The glass itself stands over this place
        Box(Modifier.size(Size.touch))
        Tap(Glyphs.Link, tr("Play a link"), onClick = onLink)
        Tap(Glyphs.Settings, tr("Settings"), onClick = onSettings)
      }
    }
    if (open || part > 0f) {
      val wide = maxWidth - Space.s
      Box(Modifier.padding(end = Space.s).offset(x = -(Size.touch * 2 - Space.s) * (1f - part)).width(Size.touch + (wide - Size.touch) * part), contentAlignment = Alignment.CenterStart) {
        SearchField(asked.orEmpty(), part, Modifier.focusRequester(first)) { onAsk(it) }
      }
    } else {
      Tap(Glyphs.Search, tr("Search your videos"), Modifier.offset(x = -(Size.touch * 2))) { onAsk("") }
    }
  }
}

@Composable
private fun SearchField(asked: String, part: Float, inner: Modifier, onAsk: (String?) -> Unit) {
  Row(Modifier.fillMaxWidth().clip(Radius.play).background(colours.high.copy(alpha = part)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start) {
    Box(Modifier.weight(1f)) {
      Field(asked, tr("Search your videos"), icon = Glyphs.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search), inner = inner, clears = false) { onAsk(it) }
    }
    // Empties the field first, and closes it then
    if (part > 0.8f) Tap(Glyphs.Close, if (asked.isEmpty()) tr("Close the search") else tr("Clear"), tint = colours.muted) { onAsk(if (asked.isEmpty()) null else "") }
  }
}
