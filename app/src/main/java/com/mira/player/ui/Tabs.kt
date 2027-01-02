package com.mira.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.preferKeepClear
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.mira.player.said
import com.mira.player.tr
import kotlinx.coroutines.flow.collectLatest

/** The pages next to each other. One goes from one to the other with a swipe, or down here. */
enum class Tab(private val english: String, private val sign: () -> ImageVector, private val full: () -> ImageVector) {
  HOME(said("Home"), { Glyphs.Home }, { Glyphs.HomeHere }),
  LIBRARY(said("Library"), { Glyphs.Library }, { Glyphs.LibraryHere }),
  PERSONAL(said("Personal"), { Glyphs.Personal }, { Glyphs.PersonalHere }),
  DOWNLOADS(said("Downloads"), { Glyphs.Download }, { Glyphs.DownloadHere });

  val title: String get() = tr(english)
  val icon: ImageVector get() = sign()

  /** Where one is, its sign is filled. */
  val here: ImageVector get() = full()
}

/** What can be done with all chosen videos at once. It takes the place of the tabs. */
@Immutable
internal class Act(val text: String, val icon: ImageVector, val deletes: Boolean = false, val does: () -> Unit)

/** By how much all names shrink, so that they fit next to each other with [air] around each. They all do it alike. */
internal fun fitting(names: List<Float>, room: Float, air: Float): Float = ((room - air * names.size) / names.sum().coerceAtLeast(1f)).coerceAtMost(1f)

/**
 * What floats at the bottom: the places, beside them the search, and above them what plays. All of it is of glass, and the page goes on below
 * it. Where the screen is low, everything stands in one line.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Dock(
  under: Under, tabs: List<Tab>, state: PagerState, tabbed: Boolean, acts: List<Act>?, playing: (@Composable () -> Unit)?, modifier: Modifier = Modifier, onSearch: () -> Unit, onPick: (Int) -> Unit,
) {
  // Kept while it goes
  var last by remember { mutableStateOf(playing) }
  if (playing != null) last = playing
  val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < Size.low
  val comes = slideInVertically(Motion.settle()) { it } + fadeIn(tween(Motion.NORMAL))
  val goes = slideOutVertically(Motion.settle()) { it } + fadeOut(tween(Motion.QUICK))
  val palette = colours
  val ground = Modifier
    // Not through to the page
    .pointerInput(Unit) { detectTapGestures { } }

  @Composable
  fun now(modifier: Modifier) = AnimatedVisibility(playing != null, modifier, enter = comes, exit = goes) {
    Box(ground.fillMaxWidth().height(Size.dock).lifted(Radius.control).glass(under, palette, Corner.control).clip(Radius.control)) { last?.invoke() }
  }

  Box(
    modifier.fillMaxWidth().gathers(under, palette).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = Space.l).padding(top = Space.s, bottom = Space.xs)
      // So that the checks know what lies below it
      .semantics {
        testTag = "dock"
        testTagsAsResourceId = true
      },
    contentAlignment = Alignment.BottomCenter,
  ) {
    val places: @Composable (Modifier) -> Unit = { place ->
      AnimatedVisibility(tabbed || acts != null, place, enter = comes, exit = goes) {
        Row(Modifier.fillMaxWidth().height(Size.dock), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
          Box(ground.weight(1f).fillMaxHeight().lifted(Radius.play).glass(under, palette, Corner.sheet).clip(Radius.play)) {
            AnimatedContent(acts, transitionSpec = { fadeIn(tween(Motion.NORMAL, Motion.QUICK / 2)) togetherWith fadeOut(tween(Motion.QUICK / 2)) }, contentKey = { it != null }, label = "places") { some ->
              if (some == null) Places(tabs, state, onPick) else Acts(some)
            }
          }
          AnimatedVisibility(acts == null) {
            Box(
              ground.size(Size.dock).magnetic().lifted(Radius.play).glass(under, palette, Corner.sheet).clip(Radius.play).clickable(role = Role.Button, onClick = onSearch), contentAlignment = Alignment.Center,
            ) { Icon(Glyphs.Search, tr("Search"), Modifier.size(Size.icon)) }
          }
        }
      }
    }
    if (low) {
      Row(Modifier.widthIn(max = Size.dockWide * 2).preferKeepClear(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
        if (playing != null) now(Modifier.weight(1f))
        places(Modifier.weight(1.3f))
      }
    } else {
      Column(Modifier.widthIn(max = Size.dockWide).preferKeepClear(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        now(Modifier)
        places(Modifier)
      }
    }
  }
}

/** A place for each page, with room for its name. A lens glides to the one where one is, and along with the finger while one swipes. */
@Composable
private fun Places(tabs: List<Tab>, state: PagerState, onPick: (Int) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().padding(Space.xs)) {
  val haptic = LocalHapticFeedback.current
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val style = Type.caption.atMost(1.2f)
  val words = tabs.map { it.title }
  val whole = constraints.maxWidth
  val (cells, small) = remember(words, style, whole, density) {
    with(density) {
      val long = words.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toFloat() }
      // The lens is round, and a name stands near its lower edge
      val air = Space.l.toPx()
      val small = fitting(long, whole.toFloat(), air)
      Cells.near(long.map { maxOf(it * small + air, Size.touch.toPx()) }, whole.toFloat()) to small
    }
  }
  val fits = if (small < 1f) style.smaller(small) else style
  val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
  val palette = colours
  val place = remember { Animatable(state.currentPage.toFloat()) }
  LaunchedEffect(state) { snapshotFlow { state.currentPage + state.currentPageOffsetFraction }.collectLatest { if (state.isScrollInProgress) place.snapTo(it) else place.animateTo(it, Motion.settle()) } }
  Row(
    Modifier.fillMaxSize().drawBehind {
      val from = cells.from(place.value) * size.width
      val wide = cells.to(place.value) * size.width - from
      val corner = CornerRadius(size.height / 2)
      val at = Offset(if (mirrored) size.width - from - wide else from, 0f)
      if (!palette.dark) shade(Shades.lens, palette.drop, at, Area(wide, size.height), corner.x)
      drawRoundRect(palette.lens, at, Area(wide, size.height), corner)
    },
  ) {
    tabs.forEachIndexed { n, tab ->
      val on = state.targetPage == n
      Column(
        Modifier.weight(cells.shares[n]).fillMaxHeight().selectable(on, interactionSource = null, indication = Gives, role = Role.Tab) {
          haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
          onPick(n)
        },
        Arrangement.spacedBy(Space.xs / 2, Alignment.CenterVertically), Alignment.CenterHorizontally,
      ) {
        val ink = if (on) palette.text else palette.muted
        Icon(if (on) tab.here else tab.icon, null, Modifier.size(Size.icon), tint = ink)
        Text(tab.title, color = ink, style = fits, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
      }
    }
  }
}

@Composable
private fun Acts(acts: List<Act>) = Row(Modifier.fillMaxSize().padding(horizontal = Space.s), verticalAlignment = Alignment.CenterVertically) {
  acts.forEach { act ->
    val ink = if (act.deletes) colours.error else colours.text
    Column(
      Modifier.weight(1f).fillMaxHeight().gives(onClick = act.does), Arrangement.spacedBy(Space.xs / 2, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
      Icon(act.icon, null, Modifier.size(Size.icon), tint = ink)
      Name(act.text, ink, style = Type.caption.atMost(1.2f))
    }
  }
}

/** So far did the first thing of a list go up, and at most [most]. A list that is further down has gone all of it. */
internal fun LazyGridState.gone(most: Float): Float {
  val first = layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0f
  return if (first.index > 0) most else (-first.offset.y).toFloat().coerceIn(0f, most)
}

/**
 * A page under its name. The name goes up with the page, and what is [below] it stays at the top, where the page goes away under it. [gone]
 * says how far the page has gone up, of the height it is given. It is only asked when something is drawn.
 */
@Composable
internal fun Titled(title: String, gone: (Float) -> Float, actions: @Composable RowScope.() -> Unit, below: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
  val density = LocalDensity.current
  val clock = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
  // Large letters need more room
  val row = maxOf(Size.touch, with(density) { Type.display.atMost(1.3f).lineHeight.toDp() })
  val whole = clock + Space.m + row + Space.l + if (below != null) Size.track + Space.l else Dp.Hairline
  val step = with(density) { (row + Space.l).toPx() }
  val around = LocalAround.current
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().leavesAbove { (whole - Space.l).toPx() - gone(step) }) {
      CompositionLocalProvider(LocalAround provides remember(whole, around) { Around(whole, around.high) }, content)
    }
    Column(
      Modifier.fillMaxWidth().graphicsLayer { translationY = -gone(step) }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(top = Space.m),
      verticalArrangement = Arrangement.spacedBy(Space.l),
    ) {
      Row(Modifier.fillMaxWidth().height(row).graphicsLayer { alpha = 1f - (gone(step) / step * 1.4f).coerceAtMost(1f) }.padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.display.atMost(1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
      }
      below?.invoke()
    }
  }
}
