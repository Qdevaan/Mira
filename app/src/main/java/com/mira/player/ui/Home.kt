package com.mira.player.ui

import android.app.ActivityOptions
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.mira.player.App
import com.mira.player.Tongue
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.player.PlayerActivity
import com.mira.player.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HOME = "home"
private const val SETTINGS = "settings"

/** With the name of the group. */
private const val PART = "settings:"
private const val PLACES = "places"
private const val KIDS = "kids"
private const val PRIVATE = "private"
private const val CLEAN_UP = "clean up"
private const val LINK = "link"
private const val CHOOSE = "choose"

/** With the address of the page. */
private const val BROWSE = "browse:"
private const val FOLDER = "folder:"
private const val SHOW = "show:"
private const val COLLECTION = "collection:"
private const val TV = "tv"
private const val HEARTS = "hearts"
private const val PCS = "pcs"

/** With the address of the video. */
private const val SEND = "send:"
private const val SHRINK = "shrink:"

/** With the PC, a line, and the folder on it. */
private const val PC = "pc:"

/** Between the pages of a trail. */
private const val THEN = '\n'

/** Whether Android lets the app see videos, and what one can do about it. */
enum class Allowed { YES, NOT_ASKED, REFUSED }

/** What of the app stands above and below the page. It keeps clear of the phone's own bars there. */
private class Around(val above: Boolean = false, val below: Boolean = false)

private val LocalAround = compositionLocalOf { Around() }

/**
 * All pages of the app. Where one is stands in a trail, from the first page to this one, so that the way back is the way one came, and
 * survives when Android makes the screen anew.
 */
@Composable
fun Home(allowed: Allowed, onAllow: () -> Unit) {
  val context = LocalContext.current
  val view = LocalView.current
  val library = App.app.library
  val all by library.videos.collectAsState()
  val trouble by library.trouble.collectAsState()
  val seen by App.app.seen.flow.collectAsState()
  val shelves = rememberShelves(all, seen)
  var trail by rememberSaveable { mutableStateOf(HOME) }
  val page = trail.substringAfterLast(THEN)
  val pages = rememberSaveableStateHolder()
  // Null while nobody searches
  var asked by rememberSaveable { mutableStateOf<String?>(null) }
  var held by remember { mutableStateOf<Video?>(null) }
  val live = playing()
  val wanted by App.app.wanted.collectAsState()

  fun go(to: String) {
    if (page != to) trail += THEN + to
  }

  fun back() {
    val gone = trail
    trail = trail.substringBeforeLast(THEN, HOME)
    // The next time it begins at its beginning
    if (gone != trail) pages.removeState(gone)
  }

  /** To where one came from, without what was only on the way to a download. */
  fun chosen() {
    var left = trail
    while (left.substringAfterLast(THEN).let { it == CHOOSE || it.startsWith(BROWSE) }) left = left.substringBeforeLast(THEN, HOME)
    trail = left
    App.app.offered.value = null
  }

  LaunchedEffect(wanted) {
    if (wanted != null && page != LINK) trail = HOME + THEN + LINK
    // Android only lets downloads begin while the app can be seen
    App.app.downloads.start()
  }

  val showing by App.app.tv.showing.collectAsState()
  val toTv by App.app.tv.wanted.collectAsState()
  LaunchedEffect(toTv) {
    if (toTv) {
      go(TV)
      App.app.tv.wanted.value = false
    }
  }

  fun show(from: Rect? = null) {
    val grow = from?.let { ActivityOptions.makeScaleUpAnimation(view, it.left.toInt(), it.top.toInt(), it.width.toInt(), it.height.toInt()).toBundle() }
    context.startActivity(Intent(context, PlayerActivity::class.java), grow)
  }

  fun play(video: Video, queue: List<Video>, fromStart: Boolean = false, from: Rect? = null) {
    val player = App.app.player
    if (fromStart || live?.address != video.address) {
      // Who picks another video wants to see it
      player.setSoundOnly(false)
      player.play(video, queue, fromStart)
    }
    show(from)
  }

  fun link(address: String) = App.app.link(address).let { play(it, listOf(it)) }

  BackHandler(page != HOME || asked != null) { if (page != HOME) back() else asked = null }

  // The tabs. A page for shows only where there are some
  val withShows = shelves != null && (shelves.shows.isNotEmpty() || shelves.films.isNotEmpty())
  val tabs = remember(withShows) { Tab.entries.filter { it != Tab.SHOWS || withShows } }
  var tab by rememberSaveable { mutableStateOf(Tab.WATCH) }
  val state = rememberPagerState(tabs.indexOf(tab).coerceAtLeast(0)) { tabs.size }
  LaunchedEffect(tabs) { tabs.indexOf(tab).let { if (it >= 0 && it != state.currentPage) state.scrollToPage(it) } }
  LaunchedEffect(state, tabs) { snapshotFlow { state.settledPage }.collect { n -> tabs.getOrNull(n)?.let { tab = it } } }
  val here = tabs.getOrElse(state.currentPage) { Tab.WATCH }
  val scope = rememberCoroutineScope()

  val top = rememberLazyGridState()
  val hero = shelves?.goOn?.firstOrNull()
  // The large picture says it all already
  val heroThere by remember { derivedStateOf { top.firstVisibleItemIndex == 0 } }
  val resumes = live ?: hero.takeIf { page != HOME || here != Tab.WATCH || !heroThere || asked != null }
  val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  val onTv = showing?.takeIf { page != TV && !typing }
  val bar = resumes?.takeIf { showing == null && page != TV && allowed == Allowed.YES && !typing && page != LINK && page != CHOOSE && !page.startsWith(BROWSE) && page != PRIVATE && page != SETTINGS && page != PLACES && page != KIDS && !page.startsWith(PART) && !page.startsWith(SEND) && !page.startsWith(SHRINK) }
  val tabbed = page == HOME && allowed == Allowed.YES && asked.isNullOrBlank() && !typing

  Column(Modifier.fillMaxSize().background(colours.background).edges(colours.background, covered = tabbed || bar != null || onTv != null)) {
    AnimatedContent(
      trail, Modifier.weight(1f), transitionSpec = { turn(targetState.length > initialState.length, Tongue.fromRight) }, label = "page",
    ) { way ->
      val where = way.substringAfterLast(THEN)
      val videos = all.orEmpty()
      CompositionLocalProvider(LocalAround provides Around(above = where == HOME, below = tabbed || bar != null || onTv != null)) {
        pages.SaveableStateProvider(way) {
          when {
            where == SETTINGS -> SettingsPage(::back) { go(PART + it.name) }
            where.startsWith(PART) -> SettingsPart(Part.valueOf(where.removePrefix(PART)), { go(PLACES) }, { go(KIDS) }, ::back)
            where == TV -> TvPage(::back) { play(it, listOf(it)) }
            where == PLACES -> PlacesPage(shelves?.folders.orEmpty(), ::back)
            where == KIDS -> KidsSetup(shelves?.folders.orEmpty(), ::back)
            where == LINK -> LinkPage(seen, ::back, { go(BROWSE + it) }, { go(CHOOSE) }) { play(it, listOf(it)) }
            where.startsWith(BROWSE) -> BrowsePage(where.removePrefix(BROWSE), ::back) { go(CHOOSE) }
            where == CHOOSE -> {
              val found = remember { App.app.offered.value }
              if (found != null) ChooseAndLoad(found, ::back, ::chosen) else LaunchedEffect(Unit) { back() }
            }
            where == PRIVATE -> PrivatePage(seen, ::back, { held = it }, ::play)
            where == PCS -> PcsPage(::back) { go("$PC${it.id}|") }
            where.startsWith(PC) -> {
              val pcs by App.app.pcs.all.flow.collectAsState()
              val pc = pcs.firstOrNull { it.id == where.removePrefix(PC).substringBefore('|') }
              if (pc != null) PcPage(pc, where.substringAfter('|'), seen, ::back, { go("$PC${pc.id}|$it") }, { trail = HOME }, { held = it }, ::play)
            }
            where == HOME -> Column {
              TopRow(here.title, asked, { asked = it }) { go(SETTINGS) }
              val settings by App.app.settings.flow.collectAsState()
              val unlocked by App.app.unlocked.collectAsState()
              val shut = settings.lockPersonal && !unlocked
              when {
                allowed != Allowed.YES -> Ask(allowed, onAllow) { go(LINK) }
                trouble && all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                  Instead(Glyphs.Error, tr("Android didn't send the list of videos."), detail = tr("This usually goes away by itself."), action = tr("Try again")) { library.refresh() }
                }
                else -> Handoff(shelves, bones = { HomeBones() }) { now ->
                  val search = asked
                  if (!search.isNullOrBlank()) {
                    // What is personal is only found on its own page
                    val own = here == Tab.PERSONAL && !shut
                    val elsewhere = if (own || shut) emptyList() else now.personal.all
                    Found(if (own) now.personal.all else now.main.all, elsewhere, now, seen, search, { asked = "" }, ::link, { held = it }, ::play) { scope.launch { state.animateScrollToPage(tabs.indexOf(Tab.PERSONAL)) } }
                  } else {
                    HorizontalPager(state, Modifier.fillMaxSize(), key = { tabs.getOrNull(it) ?: it }) { n ->
                      when (tabs.getOrNull(n)) {
                        Tab.SHOWS -> ShowsTab(now, seen, { go(SHOW + it) }, { held = it }, ::play)
                        Tab.FOLDERS -> FoldersTab(now, { go(FOLDER + it) }, { go(COLLECTION + it) }, { go(HEARTS) }, { go("$PC${it.id}|") }, { go(PCS) }, { go(CLEAN_UP) }, { go(PLACES) }, onAllow)
                        Tab.DOWNLOADS -> LinkPage(seen, null, { go(BROWSE + it) }, { go(CHOOSE) }) { play(it, listOf(it)) }
                        Tab.PERSONAL -> PersonalTab(
                          now.personal, seen, shut, state.settledPage == n, { go(FOLDER + it) }, { go(COLLECTION + it) }, { go(PRIVATE) }, { go(PLACES) }, { held = it }, ::play,
                        )
                        else -> WatchTab(
                          now, seen, top, { go(LINK) }, { go(HEARTS) }, { scope.launch { state.animateScrollToPage(tabs.indexOf(Tab.PERSONAL)) } }, onAllow, { held = it }, ::play,
                        )
                      }
                    }
                  }
                }
              }
            }
            all == null -> Column(Modifier.padding(spacing())) { RowBones(6) }
            where == CLEAN_UP -> CleanUpPage(remember(shelves) { shelves?.let { it.main.all + it.personal.all }.orEmpty() }, seen, ::back)
            where.startsWith(SEND) -> {
              val video = videos.firstOrNull { it.address == where.removePrefix(SEND) }
              if (video != null) SendPage(video, ::back) else LaunchedEffect(Unit) { back() }
            }
            where.startsWith(SHRINK) -> {
              val video = videos.firstOrNull { it.address == where.removePrefix(SHRINK) }
              if (video != null) ShrinkPage(video, ::back) else LaunchedEffect(Unit) { back() }
            }
            where.startsWith(FOLDER) -> {
              val id = where.removePrefix(FOLDER).toLongOrNull()
              FolderPage(videos.filter { it.folderId == id }, seen, ::back, { held = it }, ::play)
            }
            where == HEARTS -> HeartsPage(shelves?.main?.hearts.orEmpty(), seen, ::back, { held = it }, ::play)
            where.startsWith(COLLECTION) -> {
              val name = where.removePrefix(COLLECTION)
              val collections by App.app.collections.flow.collectAsState()
              CollectionPage(name, inOrder(collections[name].orEmpty(), videos), seen, ::back, { held = it }, ::play)
            }
            else -> {
              val show = shelves?.shows?.firstOrNull { it.key == where.removePrefix(SHOW) }
              if (show != null) {
                ShowPage(show, seen, ::back, { held = it }, ::play)
              } else {
                Column(Modifier.padding(spacing())) {
                  PageTitle(tr("Show"), ::back)
                  if (shelves == null) RowBones(6) else Instead(Glyphs.Videos, tr("This show is no longer on your phone."), action = tr("Go back"), onAction = ::back)
                }
              }
            }
          }
        }
      }
    }
    AnimatedVisibility(onTv != null, enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle()), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.QUICK))) {
      var last by remember { mutableStateOf(onTv) }
      if (onTv != null) last = onTv
      last?.let { now -> TvBar(now, Modifier.barEdges(!tabbed)) { go(TV) } }
    }
    AnimatedVisibility(
      bar != null, enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle()), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.QUICK)),
    ) {
      // Kept while it goes
      var last by remember { mutableStateOf(bar) }
      if (bar != null) last = bar
      last?.let { video ->
        NowBar(video, seen[video.key], video.address == live?.address, !tabbed) { from ->
          play(video, shelves?.queueOf(video) ?: listOf(video), from = from)
        }
      }
    }
    AnimatedVisibility(tabbed, enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle()), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.QUICK))) {
      TabBar(tabs, state) { n -> scope.launch { state.animateScrollToPage(n) } }
    }
  }
  val refused by App.app.vault.trouble.collectAsState()
  refused?.let { text -> Question(text, App.app.vault::forgetTrouble, "OK", App.app.vault::forgetTrouble) {} }
  held?.let { video -> Options(video, seen[video.key], { held = null }, { go(SEND + video.address) }, { go(SHRINK + video.address) }) { play(video, listOf(video), fromStart = true) } }
}

@Composable
private fun rememberShelves(videos: List<Video>?, seen: Map<String, Seen>): Shelves? {
  val settings by App.app.settings.flow.collectAsState()
  val links by App.app.links.flow.collectAsState()
  val later by App.app.later.flow.collectAsState()
  val collections by App.app.collections.flow.collectAsState()
  val hearts by App.app.hearts.flow.collectAsState()
  // It only looks for them once somebody knows it, and that may be long before the page that shows them
  LaunchedEffect(settings.posters) { if (settings.posters) withContext(Dispatchers.Default) { App.app.posters } }
  val shelves by produceState<Shelves?>(null, videos, seen, links, later, collections, hearts, settings.posters, settings.places) {
    if (videos != null) value = withContext(Dispatchers.Default) { Shelves.of(videos, seen, links, later, collections, settings.posters, hearts = hearts, places = settings.places) }
  }
  return shelves
}

/** What the phone keeps for itself at the edges. */
@Composable
fun spacing(): PaddingValues {
  val bars = WindowInsets.safeDrawing.asPaddingValues()
  val direction = LocalLayoutDirection.current
  return PaddingValues(
    start = bars.calculateStartPadding(direction), end = bars.calculateEndPadding(direction), top = if (LocalAround.current.above) Dp.Hairline else bars.calculateTopPadding(),
    bottom = Space.xl + if (LocalAround.current.below) Dp.Hairline else bars.calculateBottomPadding(),
  )
}

/** Nothing scrolls through under the clock, nor under the phone's own buttons. */
@Composable
private fun Modifier.edges(ground: Color, covered: Boolean): Modifier {
  val density = LocalDensity.current
  val top = WindowInsets.statusBars.getTop(density).toFloat()
  val bottom = WindowInsets.tappableElement.getBottom(density).toFloat()
  return drawWithContent {
    drawContent()
    drawRect(ground, size = size.copy(height = top))
    if (bottom > 0 && !covered) drawRect(ground, Offset(0f, size.height - bottom), size.copy(height = bottom))
  }
}

/** For what stands at the bottom of a page and doesn't scroll. */
@Composable
internal fun Modifier.aboveTheEdge(): Modifier =
  windowInsetsPadding(WindowInsets.safeDrawing.only(if (LocalAround.current.below) WindowInsetsSides.Horizontal else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))

/** A page of rows, side by side where there is room. */
@Composable
fun Rows(state: LazyGridState = rememberLazyGridState(), says: (Int) -> String? = { null }, content: LazyGridScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
  LazyVerticalGrid(GridCells.Adaptive(Size.column), Modifier.fillMaxSize(), state, contentPadding = spacing(), content = content)
  Runner(state, says)
}

/** Gets one far in a long list at once. Only there where there is far to go, and while something moves. [says] tells what is at a place. */
@Composable
private fun BoxScope.Runner(state: LazyGridState, says: (Int) -> String?) {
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
  AnimatedVisibility(there, Modifier.align(Alignment.TopEnd).padding(spacing()), enter = fadeIn(tween(Motion.QUICK)), exit = fadeOut(tween(Motion.NORMAL))) {
    BoxWithConstraints(Modifier.fillMaxHeight()) {
      val way = with(LocalDensity.current) { (maxHeight - Size.play).toPx() }.coerceAtLeast(1f)
      val place = if (held) at else part
      Row(
        Modifier.offset { IntOffset(0, (place * way).roundToInt()) }.height(Size.play), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
      ) {
        val text = if (held) says(state.firstVisibleItemIndex) else null
        if (text != null) Text(text, Modifier.background(colours.text, Radius.play).padding(horizontal = Space.m, vertical = Space.s), color = colours.background, style = Type.label.strong)
        Box(
          Modifier.size(Size.icon, Size.play).systemGestureExclusion().pointerInput(way) {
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
        ) { Box(Modifier.padding(end = Space.xs).size(Size.progress, Size.touch).background(if (held) colours.text else colours.muted, Radius.art)) }
      }
    }
  }
}

/** From so many things on, a list is long. */
private const val FAR = 40

internal fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) =
  item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** The first page before anything is known. */
@Composable
private fun HomeBones() {
  Column(Modifier.fillMaxSize().padding(horizontal = Space.l)) {
    Bone(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    Spacer(Modifier.height(Space.xxl))
    repeat(2) {
      Row(Modifier.padding(bottom = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.s)) { repeat(2) { Bone(Modifier.weight(1f).aspectRatio(16f / 9f)) } }
    }
  }
}

private val PAUSED = MutableStateFlow(true)
private val NOWHERE = MutableStateFlow(0L)

/** Where the bar above the tabs stands. Without tabs it is the [lowest] thing, and keeps clear of the phone's own bar. */
@Composable
private fun Modifier.barEdges(lowest: Boolean): Modifier =
  windowInsetsPadding(WindowInsets.safeDrawing.only(if (lowest) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal))
    .padding(horizontal = Space.s).padding(bottom = if (lowest) Space.s else Dp.Hairline)

/** What plays, or what one was watching last. A tap makes it as large as the screen. */
@Composable
private fun NowBar(video: Video, seen: Seen?, live: Boolean, lowest: Boolean, onOpen: (Rect) -> Unit) {
  val running by App.app.running.collectAsState()
  val player = running.takeIf { live }
  val paused by (player?.paused ?: PAUSED).collectAsState()
  val position by (player?.positionMs ?: NOWHERE).collectAsState()
  val duration by (player?.durationMs ?: NOWHERE).collectAsState()
  var place by remember { mutableStateOf(Rect.Zero) }
  val part = if (live && duration > 0) position.toFloat() / duration else seen?.part ?: 0f

  Column(
    Modifier.barEdges(lowest).fillMaxWidth().clip(Radius.control).background(colours.raised).onGloballyPositioned { place = it.boundsInWindow() },
  ) {
    Row(
      Modifier.fillMaxWidth().clickable(onClickLabel = tr("Open the player")) { onOpen(place) }.heightIn(min = Size.play).padding(start = Space.s, end = Space.xs),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Thumb(video, Modifier.width(Size.play).aspectRatio(16f / 9f).clip(Radius.mark))
      Column(Modifier.weight(1f)) {
        Text(video.title, style = Type.label.strong, color = if (live) colours.accent else colours.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          if (live) "${clock(position)} / ${clock(duration)}" else seen?.let { left(it.durationMs - it.positionMs) }.orEmpty(),
          style = Type.caption, color = colours.muted, maxLines = 1,
        )
      }
      if (live) {
        Tap(if (paused) Glyphs.Play else Glyphs.Pause, if (paused) tr("Play") else tr("Pause")) { player?.toggle() }
        Tap(Glyphs.Close, tr("Stop")) { player?.stop() }
      } else {
        Tap(Glyphs.Play, tr("Continue")) { onOpen(place) }
      }
    }
    Progress(part)
  }
}

/** Why Mira wants to see the videos, and the way to allow it. */
@Composable
private fun Ask(allowed: Allowed, onAllow: () -> Unit, onLink: () -> Unit) {
  Column(Modifier.fillMaxSize().padding(spacing()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    if (allowed == Allowed.REFUSED) {
      Instead(
        Glyphs.Lock, tr("Mira isn't allowed to see your videos."), detail = tr("Android no longer asks. In the settings, open “Permissions” and allow “Photos and videos”."),
        action = tr("Open settings"), onAction = onAllow,
      )
    } else {
      Instead(Glyphs.Videos, tr("Mira needs to see your videos to show them."), detail = tr("They stay on this phone."), action = tr("Show my videos"), onAction = onAllow)
    }
    // Needs nothing of that
    Quiet(tr("Play or download a link"), onClick = onLink)
  }
}
