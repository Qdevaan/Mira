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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.vector.ImageVector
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
enum class Tab(private val english: String, private val sign: () -> ImageVector) {
  WATCH(said("Watch"), { Glyphs.Watch }),
  SHOWS(said("Shows"), { Glyphs.Videos }),
  FOLDERS(said("Folders"), { Glyphs.Folder }),
  DOWNLOADS(said("Downloads"), { Glyphs.Download }),
  PERSONAL(said("Personal"), { Glyphs.Person });

  val title: String get() = tr(english)
  val icon: ImageVector get() = sign()
}

/** By how much all names have to shrink, so that the longest one fits into a place. All of them, because they stand next to each other. */
internal fun namesFit(names: List<Float>, place: Float): Float = (place / (names.maxOrNull() ?: 0f).coerceAtLeast(1f)).coerceIn(0f, 1f)

/** Along the lower edge: a place of the same width for each page. What stands behind the icon is exactly where the pages are, also while a finger still moves them. */
@Composable
internal fun TabBar(tabs: List<Tab>, state: PagerState, onPick: (Int) -> Unit) {
  val haptic = LocalHapticFeedback.current
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  BoxWithConstraints(
    Modifier.fillMaxWidth().background(colours.raised).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    contentAlignment = Alignment.Center,
  ) {
    // Lying, a phone is wide and low
    val low = maxWidth >= Size.wide
    val whole = minOf(maxWidth, if (low) Size.wide else Size.reading)
    val each = whole / tabs.size
    val style = Type.caption.strong.atMost(1.3f)
    val words = tabs.map { it.title }
    val room = if (low) each - Size.icon - Space.xl else each - Space.xs
    val small = remember(words, style, room, density) {
      with(density) { namesFit(words.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toFloat() }, room.toPx()) }
    }
    val fitting = if (small < 1f) style.smaller(small) else style
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val behind = colours.high
    val high = if (low) Size.track - Space.s else Size.iconLarge
    val wide = if (low) each - Space.s else minOf(Size.play, each - Space.s)
    Row(
      Modifier.width(whole).drawBehind {
        val at = (state.currentPage + state.currentPageOffsetFraction + 0.5f) * each.toPx()
        drawRoundRect(
          behind, Offset((if (mirrored) size.width - at else at) - wide.toPx() / 2, (if (low) Space.xs else Space.s).toPx()), Area(wide.toPx(), high.toPx()), CornerRadius(high.toPx() / 2),
        )
      },
    ) {
      tabs.forEachIndexed { n, tab ->
        val near = (1f - abs(state.currentPage + state.currentPageOffsetFraction - n)).coerceIn(0f, 1f)
        val ink = lerp(colours.muted, colours.accent, near)
        val press = Modifier.weight(1f).heightIn(min = if (low) Size.track else Size.play).clip(Radius.control).selectable(state.targetPage == n, role = Role.Tab) {
          haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
          onPick(n)
        }
        if (low) {
          Row(press, Arrangement.spacedBy(Space.s, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(tab.icon, null, Modifier.size(Size.icon), tint = ink)
            Text(tab.title, color = ink, style = fitting, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
          }
        } else {
          Column(press.padding(top = Space.s, bottom = Space.xs), Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally) {
            Box(Modifier.height(Size.iconLarge), contentAlignment = Alignment.Center) { Icon(tab.icon, null, Modifier.size(Size.icon), tint = ink) }
            Text(tab.title, color = ink, style = fitting, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
          }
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
