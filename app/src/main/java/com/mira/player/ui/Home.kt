package com.mira.player.ui

import android.app.ActivityOptions
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

/** With the name of the group. */
private const val PART = "settings:"
private const val PLACES = "places"
private const val KIDS = "kids"
private const val PRIVATE = "private"
private const val CLEAN_UP = "clean up"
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

/** What of the app lies above and below the page. Below it is the dock, as [high] as it is right now, and the page scrolls through under it. */
private class Around(val above: Boolean = false, val high: () -> Int = { 0 })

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
  val all by library.videos.collectAsStateWithLifecycle()
  val trouble by library.trouble.collectAsStateWithLifecycle()
  val seen by App.app.seen.flow.collectAsStateWithLifecycle()
  val shelves = rememberShelves(all, seen)
  var trail by rememberSaveable { mutableStateOf(HOME) }
  val page = trail.substringAfterLast(THEN)
  val pages = rememberSaveableStateHolder()
  // Null while nobody searches
  var asked by rememberSaveable { mutableStateOf<String?>(null) }
  var held by remember { mutableStateOf<Video?>(null) }
  val live = playing()
  val wanted by App.app.wanted.collectAsStateWithLifecycle()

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

  val showing by App.app.tv.showing.collectAsStateWithLifecycle()
  val toTv by App.app.tv.wanted.collectAsStateWithLifecycle()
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

  var tab by rememberSaveable { mutableStateOf(Tab.WATCH) }
  val tabs = Tab.entries
  val state = rememberPagerState(tab.ordinal) { tabs.size }
  LaunchedEffect(state) { snapshotFlow { state.settledPage }.collect { tab = tabs[it] } }
  val here = tabs[state.currentPage]
  val scope = rememberCoroutineScope()
  fun to(one: Tab) = scope.launch { state.animateScrollToPage(one.ordinal) }.let { }

  // From any of the tabs, back leads to the first one, and only from there out of the app
  BackHandler(page != HOME || asked != null || here != Tab.WATCH) { if (page != HOME) back() else if (asked != null) asked = null else to(Tab.WATCH) }

  LaunchedEffect(wanted) {
    if (wanted != null) {
      trail = HOME
      asked = null
      state.scrollToPage(Tab.DOWNLOADS.ordinal)
    }
    // Android only lets downloads begin while the app can be seen
    App.app.downloads.start()
  }

  val top = rememberLazyGridState()
  val heroes = remember(shelves) { shelves?.let(::heroes).orEmpty() }
  val films = rememberPagerState { heroes.size }
  val kinds = rememberPagerState { shelves?.let(::waysOf)?.size ?: 1 }
  val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  val onTv = showing?.takeIf { page != TV && !typing }
  // Not on pages where one does something else, or that nobody else should see
  val busy = page == CHOOSE || page.startsWith(BROWSE) || page == PRIVATE || page == PLACES || page == KIDS || page.startsWith(PART) || page.startsWith(SEND) || page.startsWith(SHRINK)
  val bar = live?.takeIf { showing == null && page != TV && !typing && !busy }
  val tabbed = page == HOME && !typing
  var high by remember { mutableIntStateOf(0) }

  Box(Modifier.fillMaxSize().background(colours.background)) {
    AnimatedContent(
      trail, Modifier.fillMaxSize(), transitionSpec = { turn(targetState.length > initialState.length, Tongue.fromRight) }, label = "page",
    ) { way ->
      val where = way.substringAfterLast(THEN)
      val videos = all.orEmpty()
      CompositionLocalProvider(LocalAround provides remember { Around { high } }) {
        Box(Modifier.fillMaxSize().edges(colours.background, clock = where != HOME) { high }) { pages.SaveableStateProvider(way) {
          when {
            where.startsWith(PART) -> SettingsPart(Part.valueOf(where.removePrefix(PART)), { go(PLACES) }, { go(KIDS) }, ::back)
            where == TV -> TvPage(::back) { play(it, listOf(it)) }
            where == PLACES -> PlacesPage(shelves?.folders.orEmpty(), ::back)
            where == KIDS -> KidsSetup(shelves?.folders.orEmpty(), ::back)
            where.startsWith(BROWSE) -> BrowsePage(where.removePrefix(BROWSE), ::back) { go(CHOOSE) }
            where == CHOOSE -> {
              val found = remember { App.app.offered.value }
              if (found != null) ChooseAndLoad(found, ::back, ::chosen) else LaunchedEffect(Unit) { back() }
            }
            where == PRIVATE -> PrivatePage(seen, ::back, { held = it }, ::play)
            where == PCS -> PcsPage(::back) { go("$PC${it.id}|") }
            where.startsWith(PC) -> {
              val pcs by App.app.pcs.all.flow.collectAsStateWithLifecycle()
              val pc = pcs.firstOrNull { it.id == where.removePrefix(PC).substringBefore('|') }
              if (pc != null) PcPage(pc, where.substringAfter('|'), seen, ::back, { go("$PC${pc.id}|$it") }, { trail = HOME }, { held = it }, ::play)
            }
            where == HOME -> {
              val settings by App.app.settings.flow.collectAsStateWithLifecycle()
              val unlocked by App.app.unlocked.collectAsStateWithLifecycle()
              val shut = settings.lockPersonal && !unlocked

              /** A page of videos, or why there is none. */
              @Composable
              fun videos(content: @Composable (Shelves) -> Unit) = when {
                allowed != Allowed.YES -> Ask(allowed, onAllow) { to(Tab.DOWNLOADS) }
                trouble && all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                  Instead(Glyphs.Error, tr("Android didn't send the list of videos."), detail = tr("This usually goes away by itself."), action = tr("Try again")) { library.refresh() }
                }
                else -> Handoff(shelves, bones = { HomeBones() }) { content(it) }
              }

              HorizontalPager(state, Modifier.fillMaxSize(), userScrollEnabled = asked == null, key = { tabs[it] }) { n ->
                when (val one = tabs[n]) {
                  Tab.WATCH -> videos { now ->
                    WatchTab(
                      now, seen, here == Tab.WATCH, top, films, { to(Tab.DOWNLOADS) }, { go(HEARTS) }, { to(Tab.PERSONAL) }, onAllow, { go(SHOW + it) },
                      {
                        to(Tab.VIDEOS)
                        scope.launch { kinds.scrollToPage(waysOf(now).indexOf(Way.SHOWS).coerceAtLeast(0)) }
                      },
                      { held = it }, ::play,
                    )
                  }
                  Tab.VIDEOS, Tab.PERSONAL -> Under(one.title, asked.takeIf { here == one }, { asked = it }) {
                    videos { now ->
                      val search = asked
                      if (!search.isNullOrBlank()) {
                        // What is personal is only found on its own page
                        val own = one == Tab.PERSONAL && !shut
                        val elsewhere = if (own || shut) emptyList() else now.personal.all
                        Found(if (own) now.personal.all else now.main.all, elsewhere, now, seen, search, { asked = "" }, ::link, { held = it }, ::play) { to(Tab.PERSONAL) }
                      } else if (one == Tab.PERSONAL) {
                        PersonalTab(
                          now.personal, seen, shut, state.settledPage == n, { go(FOLDER + it) }, { go(COLLECTION + it) }, { go(PRIVATE) }, { go(PLACES) }, { held = it }, ::play,
                        )
                      } else {
                        VideosTab(now, kinds, seen, { go(SHOW + it) }, { held = it }, ::play) {
                          FoldersTab(now, { go(FOLDER + it) }, { go(COLLECTION + it) }, { go(HEARTS) }, { go("$PC${it.id}|") }, { go(PCS) }, { go(CLEAN_UP) }, { go(PLACES) }, onAllow)
                        }
                      }
                    }
                  }
                  Tab.DOWNLOADS -> Under(one.title) { LinkPage(seen, { go(BROWSE + it) }, { go(CHOOSE) }) { play(it, listOf(it)) } }
                  Tab.SETTINGS -> Under(one.title) { SettingsPage { go(PART + it.name) } }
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
              val collections by App.app.collections.flow.collectAsStateWithLifecycle()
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
        } }
      }
    }
    Dock(
      tabs, state, tabbed,
      when {
        onTv != null -> ({ TvBar(onTv) { go(TV) } })
        bar != null -> ({ NowRow(bar) { from -> show(from) } })
        else -> null
      },
      Modifier.align(Alignment.BottomCenter).onSizeChanged { high = it.height },
    ) { n ->
      asked = null
      // A second tap goes back up
      if (n == state.currentPage && n == Tab.WATCH.ordinal) scope.launch { top.animateScrollToItem(0) }
      to(tabs[n])
    }
  }
  val refused by App.app.vault.trouble.collectAsStateWithLifecycle()
  refused?.let { text -> Question(text, App.app.vault::forgetTrouble, "OK", App.app.vault::forgetTrouble) {} }
  held?.let { video -> Options(video, seen[video.key], { held = null }, { go(SEND + video.address) }, { go(SHRINK + video.address) }) { play(video, listOf(video), fromStart = true) } }
}

@Composable
private fun rememberShelves(videos: List<Video>?, seen: Map<String, Seen>): Shelves? {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val links by App.app.links.flow.collectAsStateWithLifecycle()
  val later by App.app.later.flow.collectAsStateWithLifecycle()
  val collections by App.app.collections.flow.collectAsStateWithLifecycle()
  val hearts by App.app.hearts.flow.collectAsStateWithLifecycle()
  // It only looks for them once somebody knows it, and that may be long before the page that shows them
  LaunchedEffect(settings.posters) { if (settings.posters) withContext(Dispatchers.Default) { App.app.posters } }
  val shelves by produceState<Shelves?>(null, videos, seen, links, later, collections, hearts, settings.places) {
    if (videos != null) value = withContext(Dispatchers.Default) { Shelves.of(videos, seen, links, later, collections, hearts = hearts, places = settings.places) }
  }
  return shelves
}

/** A page under its name, which stays while the page scrolls. */
@Composable
private fun Under(title: String, asked: String? = null, onAsk: ((String?) -> Unit)? = null, content: @Composable () -> Unit) {
  val around = LocalAround.current
  Column(Modifier.fillMaxSize()) {
    TopRow(title, asked, onAsk)
    CompositionLocalProvider(LocalAround provides remember(around) { Around(above = true, high = around.high) }, content)
  }
}

/** What the phone and the dock need at the edges. The lower one is only read when it is used, because the dock comes and goes. */
private class Room(private val bars: PaddingValues, private val top: Dp?, private val high: () -> Dp) : PaddingValues {
  override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = bars.calculateLeftPadding(layoutDirection)

  override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = bars.calculateRightPadding(layoutDirection)

  override fun calculateTopPadding(): Dp = top ?: bars.calculateTopPadding()

  override fun calculateBottomPadding(): Dp = maxOf(bars.calculateBottomPadding() + Space.xl, high() + Space.m)
}

/** What one keeps clear of at the edges. A page that lies under its name begins right there, or [top] says where. */
@Composable
fun spacing(top: Dp? = null): PaddingValues {
  val bars = WindowInsets.safeDrawing.asPaddingValues()
  val around = LocalAround.current
  val density = LocalDensity.current
  return remember(bars, around, density, top) { Room(bars, top ?: Dp.Hairline.takeIf { around.above }) { with(density) { around.high().toDp() } } }
}

/** Nothing scrolls through under the clock, nor under the phone's own buttons, nor comes out again below the [dock]. */
@Composable
private fun Modifier.edges(ground: Color, clock: Boolean, dock: () -> Int): Modifier {
  val density = LocalDensity.current
  val top = if (clock) WindowInsets.statusBars.getTop(density).toFloat() else 0f
  val buttons = WindowInsets.tappableElement.getBottom(density).toFloat()
  val below = WindowInsets.safeDrawing.getBottom(density)
  return drawWithContent {
    drawContent()
    // From the middle of the dock on, if it is as wide as the page
    val high = dock()
    val middle = if (high > 0 && size.width <= (Size.dock + Space.xl).toPx()) (high - Space.l.toPx() + below + Space.s.toPx()) / 2 else 0f
    val bottom = maxOf(buttons, middle)
    if (top > 0) drawRect(ground, size = size.copy(height = top))
    if (bottom > 0) drawRect(ground, Offset(0f, size.height - bottom), size.copy(height = bottom))
  }
}

/** For what stands at the bottom of a page and doesn't scroll. */
@Composable
internal fun Modifier.aboveTheEdge(): Modifier {
  val high = LocalAround.current.high
  return windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).layout { one, room ->
    val more = high()
    val part = one.measure(room.offset(vertical = -more))
    layout(part.width, part.height + more) { part.placeRelative(0, 0) }
  }
}

/** A page of rows, side by side where there is room. */
@Composable
fun Rows(state: LazyGridState = rememberLazyGridState(), top: Dp? = null, says: (Int) -> String? = { null }, content: LazyGridScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
  LazyVerticalGrid(GridCells.Adaptive(Size.column), Modifier.fillMaxSize(), state, contentPadding = spacing(top), content = content)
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
        ) { Box(Modifier.padding(end = Space.xs).size(Size.progress, Size.touch).background(if (held) colours.text else colours.muted, Radius.play)) }
      }
    }
  }
}

/** From so many things on, a list is long. */
private const val FAR = 40

internal fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) =
  item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** The pages before anything is known: a large picture, and smaller ones below it. */
@Composable
private fun HomeBones() {
  Column(Modifier.fillMaxSize().padding(horizontal = Space.l)) {
    Bone(Modifier.fillMaxWidth().weight(1f))
    repeat(2) { Row(Modifier.padding(top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m)) { repeat(2) { Bone(Modifier.weight(1f).aspectRatio(4f / 3f)) } } }
  }
}

private val PAUSED = MutableStateFlow(true)
private val NOWHERE = MutableStateFlow(0L)

/** What plays, in the dock. A tap makes it as large as the screen. */
@Composable
private fun NowRow(video: Video, onOpen: (Rect) -> Unit) {
  val player by App.app.running.collectAsStateWithLifecycle()
  val paused by (player?.paused ?: PAUSED).collectAsStateWithLifecycle()
  val position by (player?.positionMs ?: NOWHERE).collectAsStateWithLifecycle()
  val duration by (player?.durationMs ?: NOWHERE).collectAsStateWithLifecycle()
  var place by remember { mutableStateOf(Rect.Zero) }
  DockRow(
    video.title, "${clock(position)} / ${clock(duration)}", paused, tr("Open the player"), { onOpen(place) }, { player?.toggle() }, { player?.stop() },
    Modifier.onGloballyPositioned { place = it.boundsInWindow() },
  ) {
    Box(Modifier.width(Size.thumbSmall).aspectRatio(16f / 10f).clip(Radius.small)) {
      Thumb(video, Modifier.fillMaxSize())
      Progress(if (duration > 0) position.toFloat() / duration else 0f, Modifier.align(Alignment.BottomCenter), Over.rest)
    }
  }
}

/** The upper half of the dock, whatever plays there. */
@Composable
internal fun DockRow(
  title: String, detail: String, paused: Boolean, opens: String, onOpen: () -> Unit, onToggle: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier, picture: @Composable () -> Unit,
) = Row(
  modifier.fillMaxWidth().clip(Radius.control).clickable(onClickLabel = opens, onClick = onOpen).padding(Space.xs),
  verticalAlignment = Alignment.CenterVertically,
) {
  picture()
  Column(Modifier.weight(1f).padding(horizontal = Space.m)) {
    Text(title, style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
  Tap(if (paused) Glyphs.Play else Glyphs.Pause, if (paused) tr("Play") else tr("Pause"), onClick = onToggle)
  Tap(Glyphs.Close, tr("Stop"), onClick = onStop)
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
