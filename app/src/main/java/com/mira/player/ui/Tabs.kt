package com.mira.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import com.mira.player.said
import com.mira.player.tr
import kotlinx.coroutines.flow.collectLatest

/** The pages next to each other. One goes from one to the other with a swipe, or down here. */
enum class Tab(private val english: String, private val sign: () -> ImageVector) {
  WATCH(said("Watch"), { Glyphs.Watch }),
  VIDEOS(said("Videos"), { Glyphs.Videos }),
  PERSONAL(said("Personal"), { Glyphs.Personal }),
  DOWNLOADS(said("Downloads"), { Glyphs.Download }),
  SETTINGS(said("Settings"), { Glyphs.Settings });

  val title: String get() = tr(english)
  val icon: ImageVector get() = sign()
}

/** How wide each page's place is, and by how much all names shrink where there isn't enough room for them. */
internal class Shares(val small: Float, val widths: List<Float>) {
  private val starts = widths.runningFold(0f, Float::plus)

  /** Where the pill begins and how wide it is, also on its way from one page to the next, and a hair beyond the last one. */
  fun pill(at: Float): Pair<Float, Float> {
    if (widths.size < 2) return 0f to widths.sum()
    val from = at.toInt().coerceIn(0, widths.size - 2)
    val part = at - from
    return starts[from] + (starts[from + 1] - starts[from]) * part to widths[from] + (widths[from + 1] - widths[from]) * part
  }
}

/** A long name gets more of the [whole] than a short one, so that the pill has the same [edge] beside each of them. All shrink alike, because they stand next to each other. */
internal fun shares(names: List<Float>, whole: Float, edge: Float): Shares {
  val room = (whole - 2 * edge * names.size).coerceAtLeast(1f)
  val small = (room / names.sum().coerceAtLeast(1f)).coerceAtMost(1f)
  val over = (whole - names.sum() * small) / names.size
  return Shares(small, names.map { it * small + over })
}

/**
 * The one piece at the bottom: what plays, and below it the places. It floats over the page, and either half folds away when it isn't
 * needed. Where the screen is low, the two stand side by side.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Dock(tabs: List<Tab>, state: PagerState, tabbed: Boolean, playing: (@Composable () -> Unit)?, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
  // Kept while it goes
  var last by remember { mutableStateOf(playing) }
  if (playing != null) last = playing
  val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < Size.low
  val unfold = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle())
  val fold = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.NORMAL))
  AnimatedVisibility(tabbed || playing != null, modifier.fillMaxWidth(), enter = unfold, exit = fold) {
    Box(
      Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(start = Space.m, end = Space.m, top = Space.l, bottom = Space.s),
      contentAlignment = Alignment.Center,
    ) {
      val piece = Modifier.widthIn(max = if (low && tabbed && playing != null) Size.dockLow else Size.dock).fillMaxWidth().lifted(Radius.sheet).clip(Radius.sheet).background(colours.high)
        // Not through to the page
        .pointerInput(Unit) { detectTapGestures { } }
        // So that the checks know what lies below it
        .semantics {
          testTag = "dock"
          testTagsAsResourceId = true
        }.padding(Space.xs + Space.xs / 2)
      if (low) {
        Row(piece, verticalAlignment = Alignment.CenterVertically) {
          if (playing != null) Box(Modifier.weight(1f)) { playing() }
          if (tabbed) Box(Modifier.weight(1.4f)) { Places(tabs, state, low = true, onPick) }
        }
      } else {
        Column(piece) {
          AnimatedVisibility(playing != null, enter = unfold, exit = fold) { Box(Modifier.padding(bottom = Space.xs)) { last?.invoke() } }
          AnimatedVisibility(tabbed, enter = unfold, exit = fold) { Places(tabs, state, low = false, onPick) }
        }
      }
    }
  }
}

/** A place for each page. A pill glides behind the one where one is. */
@Composable
private fun Places(tabs: List<Tab>, state: PagerState, low: Boolean, onPick: (Int) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
  val haptic = LocalHapticFeedback.current
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.caption.strong.atMost(1.2f)
  val words = tabs.map { it.title }
  val whole = maxWidth
  val shares = remember(words, style, whole, density) {
    with(density) { shares(words.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toFloat() }, whole.toPx(), Space.s.toPx()) }
  }
  val fitting = if (shares.small < 1f) style.smaller(shares.small) else style
  val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
  val pill = colours.accent
  val place = remember { Animatable(state.currentPage.toFloat()) }
  LaunchedEffect(state) { snapshotFlow { state.currentPage + state.currentPageOffsetFraction }.collectLatest { place.animateTo(it, Motion.settle()) } }
  Row(
    Modifier.fillMaxWidth().drawBehind {
      val (from, wide) = shares.pill(place.value)
      drawRoundRect(pill, Offset(if (mirrored) size.width - from - wide else from, 0f), Area(wide, size.height), CornerRadius((Space.xl + Space.xs).toPx()))
    },
  ) {
    tabs.forEachIndexed { n, tab ->
      val on = state.targetPage == n
      val ink by animateColorAsState(if (on) colours.onAccent else colours.muted, tween(Motion.NORMAL), label = "ink")
      Column(
        Modifier.width(with(density) { shares.widths[n].toDp() }).height(if (low) Size.touch else Size.place).clip(Radius.control).selectable(on, role = Role.Tab) {
          haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
          onPick(n)
        },
        Arrangement.Center, Alignment.CenterHorizontally,
      ) {
        Icon(tab.icon, null, Modifier.size(if (low) Size.iconSmall + Space.xs else Size.icon), tint = ink)
        Text(tab.title, color = ink, style = fitting, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
      }
    }
  }
}

/** The name of a page. Where one can search, the magnifying glass opens up into the field, over all of it. */
@Composable
internal fun TopRow(title: String, asked: String? = null, onAsk: ((String?) -> Unit)? = null) {
  val open = asked != null
  val part by animateFloatAsState(if (open) 1f else 0f, Motion.settle(), label = "search")
  val first = remember { FocusRequester() }
  LaunchedEffect(open) { if (open && asked!!.isEmpty()) runCatching { first.requestFocus() } }
  BoxWithConstraints(
    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
      .padding(start = Space.xl, end = Space.m, top = Space.m, bottom = Space.s).height(Size.play),
    contentAlignment = Alignment.CenterEnd,
  ) {
    if (part < 1f) {
      Text(
        title, Modifier.fillMaxWidth().padding(end = if (onAsk != null) Size.play else Space.m).graphicsLayer { alpha = 1f - part }.semantics { heading() },
        style = Type.display.atMost(1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis,
      )
    }
    if (onAsk == null) return@BoxWithConstraints
    if (open || part > 0f) {
      // Over the page's own edge, so that it is as wide as the cards below
      val wide = maxWidth + Space.m
      Box(Modifier.width(Size.touch + (wide - Size.touch) * part.coerceIn(0f, 1f)).offset(x = -Space.xs * part), contentAlignment = Alignment.CenterStart) {
        Field(
          asked.orEmpty(), tr("Search your videos"), icon = Glyphs.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search), inner = Modifier.focusRequester(first), clears = false,
          // Empties the field first, and closes it then
          end = { if (part > 0.8f) Tap(Glyphs.Close, if (asked.isNullOrEmpty()) tr("Close the search") else tr("Clear"), tint = colours.muted) { onAsk(if (asked.isNullOrEmpty()) null else "") } },
        ) { onAsk(it) }
      }
    } else {
      Round(Glyphs.Search, tr("Search your videos"), ground = colours.raised) { onAsk("") }
    }
  }
}
