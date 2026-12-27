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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
  WATCH(said("Watch")), SHOWS(said("Shows")), FOLDERS(said("Folders")), DOWNLOADS(said("Downloads")), PERSONAL(said("Personal"));

  val title: String get() = tr(english)
}

/** Where each tab begins and how wide it is, by how long its name is. [small] is by how much the names had to shrink. */
internal class TabPlaces(val starts: List<Float>, val widths: List<Float>, val small: Float) {
  /** The same between two of them, for as long as a finger is on its way. */
  fun at(page: Float): Pair<Float, Float> {
    val from = page.toInt().coerceIn(starts.indices)
    val to = (from + 1).coerceAtMost(starts.lastIndex)
    val part = (page - from).coerceIn(0f, 1f)
    return starts[from] + (starts[to] - starts[from]) * part to widths[from] + (widths[to] - widths[from]) * part
  }

  companion object {
    fun of(names: List<Float>, room: Float, gap: Float): TabPlaces {
      val free = room - gap * names.size
      val small = (free / names.sum().coerceAtLeast(1f)).coerceAtMost(1f)
      // What is left over goes to all of them
      val more = (free - names.sum() * small) / names.size
      val widths = names.map { it * small + gap + more }
      return TabPlaces(widths.runningFold(0f, Float::plus).dropLast(1), widths, small)
    }
  }
}

/** The pill is exactly where the pages are, also while a finger still moves them. */
@Composable
internal fun TabBar(tabs: List<Tab>, state: PagerState, onPick: (Int) -> Unit) {
  val haptic = LocalHapticFeedback.current
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.label.strong
  val words = tabs.map { it.title }
  val names = remember(words, density) { words.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toFloat() } }
  Box(
    Modifier.fillMaxWidth().background(colours.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = Space.l, vertical = Space.s),
    contentAlignment = Alignment.Center,
  ) {
    BoxWithConstraints(Modifier.widthIn(max = Size.reading).fillMaxWidth().height(Size.track).clip(Radius.play).background(colours.high)) {
      val places = remember(names, maxWidth, density) { with(density) { TabPlaces.of(names, maxWidth.toPx(), Space.l.toPx()) } }
      val fitting = if (places.small < 1f) style.smaller(places.small) else style
      val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
      val pill = colours.accent
      val edge = with(density) { Space.xs.toPx() }
      Row(
        Modifier.fillMaxWidth().drawBehind {
          val (start, wide) = places.at(state.currentPage + state.currentPageOffsetFraction)
          val left = if (mirrored) size.width - start - wide else start
          val high = size.height - edge * 2
          drawRoundRect(pill, Offset(left + edge, edge), androidx.compose.ui.geometry.Size(wide - edge * 2, high), CornerRadius(high / 2))
        },
      ) {
        tabs.forEachIndexed { n, tab ->
          val near = (1f - abs(state.currentPage + state.currentPageOffsetFraction - n)).coerceIn(0f, 1f)
          Box(
            Modifier.weight(places.widths[n]).height(Size.track).clip(Radius.play).selectable(state.targetPage == n, role = Role.Tab) {
              haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
              onPick(n)
            },
            contentAlignment = Alignment.Center,
          ) { Text(tab.title, color = lerp(colours.text, colours.onAccent, near), style = fitting, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip) }
        }
      }
    }
  }
}

/** The name of the page. The magnifying glass opens up into the field, over all of it. */
@Composable
internal fun TopRow(title: String, asked: String?, onAsk: (String?) -> Unit, onSettings: () -> Unit) {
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
        Tap(Glyphs.Settings, tr("Settings"), onClick = onSettings)
      }
    }
    if (open || part > 0f) {
      val wide = maxWidth - Space.s
      Box(Modifier.padding(end = Space.s).offset(x = -(Size.touch - Space.s) * (1f - part)).width(Size.touch + (wide - Size.touch) * part), contentAlignment = Alignment.CenterStart) {
        SearchField(asked.orEmpty(), part, Modifier.focusRequester(first)) { onAsk(it) }
      }
    } else {
      Tap(Glyphs.Search, tr("Search your videos"), Modifier.offset(x = -Size.touch)) { onAsk("") }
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
