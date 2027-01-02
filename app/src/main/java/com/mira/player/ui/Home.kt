package com.mira.player.ui

import android.app.ActivityOptions
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.Tongue
import com.mira.player.data.Pc
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.player.PlayerActivity
import com.mira.player.tr
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val SEARCH = "search"

/** With the name of the group. */
private const val PART = "settings:"
private const val PLACES = "places"
private const val KIDS = "kids"
private const val CLEAN_UP = "clean up"
private const val BIN = "bin"

/** With the address of the page. */
private const val BROWSE = "browse:"
private const val FOLDER = "folder:"
private const val SHOW = "show:"
private const val COLLECTION = "collection:"
private const val TV = "tv"
private const val HEARTS = "hearts"
private const val HISTORY = "history"

/** With which of one's own lists of personal videos. */
private const val MINE = "mine:"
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

/** What of the app lies above and below the page: its name, which is [top] high, and the dock, as [high] as it is right now. The page scrolls through under both. */
internal class Around(val top: Dp? = null, val high: () -> Int = { 0 })

internal val LocalAround = compositionLocalOf { Around() }

/** Where one can go from a page, and what one can do with the videos on it. */
internal class Go(
  val to: (String) -> Unit, val tab: (Tab) -> Unit, val allow: () -> Unit, val hold: (Video) -> Unit, private val begin: (Video, List<Video>, Boolean, Long?) -> Unit, val choose: (Set<String>?) -> Unit,
) {
  fun play(video: Video, queue: List<Video> = listOf(video), fromStart: Boolean = false) = begin(video, queue, fromStart, null)

  /** From a place one has looked for. */
  fun at(video: Video, ms: Long) = begin(video, listOf(video), false, ms)
  fun settings() = to(SETTINGS)
  fun search() = to(SEARCH)
  fun hearts() = to(HEARTS)
  fun history() = to(HISTORY)
  fun places() = to(PLACES)
  fun mine(which: Mine) = to(MINE + which.name)
  fun cleanUp() = to(CLEAN_UP)
  fun bin() = to(BIN)
  fun pcs() = to(PCS)
  fun pc(pc: Pc) = to("$PC${pc.id}|")
  fun folder(id: Long) = to(FOLDER + id)
  fun show(key: String) = to(SHOW + key)
  fun collection(name: String) = to(COLLECTION + name)
}

/** What one has picked of the personal videos. They never show up among the others. */
internal enum class Mine { GO_ON, HEARTS, LATER }

/** Whether the dock with its places stays while one is there. */
private fun keepsDock(page: String) = page == HOME || page == HEARTS || page == HISTORY || page.startsWith(MINE) || page.startsWith(FOLDER) || page.startsWith(SHOW) || page.startsWith(COLLECTION)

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
  var held by remember { mutableStateOf<Video?>(null) }

  /** The one whose sound is being saved, while one looks on. */
  var sounding by remember { mutableStateOf<Video?>(null) }
  // The videos one has chosen, by their keys. Null while one doesn't choose
  var chosen by remember { mutableStateOf<Set<String>?>(null) }
  val live = playing()
  val floating by App.app.floating.collectAsStateWithLifecycle()
  val wanted by App.app.wanted.collectAsStateWithLifecycle()
  val ways = remember { SeekableTransitionState(trail) }
  val scope = rememberCoroutineScope()

  /** How often somebody asked for a page of the web. It may be the one that is open already. */
  var browsed by remember { mutableIntStateOf(0) }

  fun go(to: String) {
    chosen = null
    if (page != to) trail += THEN + to
  }

  fun back() {
    val gone = trail
    trail = trail.substringBeforeLast(THEN, HOME)
    // The next time it begins at its beginning
    if (gone != trail) pages.removeState(gone)
  }

  val showing by App.app.tv.showing.collectAsStateWithLifecycle()
  val toTv by App.app.tv.wanted.collectAsStateWithLifecycle()
  LaunchedEffect(toTv) {
    if (toTv) {
      go(TV)
      App.app.tv.wanted.value = false
    }
  }

  val searching by App.app.searching.collectAsStateWithLifecycle()
  LaunchedEffect(searching) {
    if (searching) {
      go(SEARCH)
      App.app.searching.value = false
    }
  }

  // Where the finger was last. What one opens grows out of there
  val finger = remember { floatArrayOf(0f, 0f) }
  val shownAt = remember { longArrayOf(0) }

  fun show(from: Rect? = null) {
    // Two taps in a row are meant as one
    val now = SystemClock.uptimeMillis()
    if (now - shownAt[0] < Motion.SLOW) return
    shownAt[0] = now
    val (x, y, wide, high) = from?.let { intArrayOf(it.left.toInt(), it.top.toInt(), it.width.toInt(), it.height.toInt()) } ?: intArrayOf((finger[0] - view.width / 6).toInt(), (finger[1] - view.width / 10).toInt(), view.width / 3, view.width / 5)
    context.startActivity(Intent(context, PlayerActivity::class.java), ActivityOptions.makeScaleUpAnimation(view, x, y, wide, high).toBundle())
  }

  fun play(video: Video, queue: List<Video>, fromStart: Boolean = false, atMs: Long? = null) {
    val player = App.app.player
    if (fromStart || live?.address != video.address) {
      // Who picks another video wants to see it
      player.setSoundOnly(false)
      player.play(video, queue, fromStart, atMs)
    } else if (atMs != null) {
      player.seekTo(atMs)
    }
    show()
  }

  fun link(address: String) = App.app.link(address).let { play(it, listOf(it)) }

  var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
  val tabs = Tab.entries
  val state = rememberPagerState(tab.ordinal) { tabs.size }
  LaunchedEffect(state) { snapshotFlow { state.settledPage }.collect { tab = tabs[it] } }
  val here = tabs[state.currentPage]
  val tops = remember { HashMap<Tab, LazyGridState>() }
  val comes = remember { mutableFloatStateOf(1f) }

  /** A tap goes there at once, and only a swipe passes by what lies between. */
  fun to(one: Tab) {
    chosen = null
    trail = HOME
    if (one.ordinal == state.currentPage) return
    scope.launch {
      state.scrollToPage(one.ordinal)
      androidx.compose.animation.core.animate(0f, 1f, animationSpec = tween(Motion.NORMAL)) { part, _ -> comes.floatValue = part }
    }
  }

  val go = remember { Go({ go(it) }, { to(it) }, onAllow, { held = it }, { video, queue, fromStart, at -> play(video, queue, fromStart, at) }, { chosen = it }) }

  // From any of the tabs, back leads to the first one, and only from there out of the app
  val before = if (page != HOME) trail.substringBeforeLast(THEN, HOME) else null
  PredictiveBackHandler(page != HOME || chosen != null || here != Tab.HOME) { moves ->
    val to = before.takeIf { chosen == null }
    try {
      // The page follows the finger, and shows where it leads
      moves.collect { if (to != null) ways.seekTo((it.progress * 0.35f).coerceIn(0f, 1f), to) }
      if (chosen != null) chosen = null else if (to != null) back() else to(Tab.HOME)
    } catch (stopped: CancellationException) {
      if (to != null) scope.launch { ways.animateTo(trail, Motion.page()) }
      throw stopped
    }
  }
  LaunchedEffect(trail) { ways.animateTo(trail, Motion.page()) }

  LaunchedEffect(wanted) {
    if (wanted != null) {
      trail = HOME
      chosen = null
      // In a coroutine of its own: this one ends as soon as somebody takes the link
      scope.launch { state.scrollToPage(Tab.DOWNLOADS.ordinal) }
    }
    // Android only lets downloads begin while the app can be seen
    App.app.downloads.start()
  }

  val heroes = remember(shelves) { shelves?.let(::heroes).orEmpty() }
  val films = rememberPagerState { heroes.size }
  val kinds = rememberPagerState { shelves?.let(::waysOf)?.size ?: 1 }
  val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  val onTv = showing?.takeIf { page != TV && !typing }
  // Not on pages where one does something else, or that nobody else should see
  val busy = page.startsWith(BROWSE) || page == PLACES || page == KIDS || page == SEARCH || page.startsWith(SETTINGS) || page.startsWith(SEND) || page.startsWith(SHRINK)
  val asks = allowed != Allowed.YES && page == HOME && here != Tab.DOWNLOADS
  // The small window is the same and more
  val bar = live?.takeIf { !floating && showing == null && page != TV && !typing && !busy && chosen == null }
  val tabbed = keepsDock(page) && !typing && !asks && chosen == null
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val unlocked by App.app.unlocked.collectAsStateWithLifecycle()
  val shut = settings.lockPersonal && !unlocked
  var high by remember { mutableIntStateOf(0) }
  val under = rememberUnder()
  val picked = remember(chosen, all) { chosen?.let { keys -> all.orEmpty().filter { it.key in keys } }.orEmpty() }
  val acts = if (chosen != null && !typing) actsOf(picked) { chosen = null } else null

  /** A page of videos, or why there is none. */
  @Composable
  fun videos(bones: @Composable () -> Unit, content: @Composable (Shelves) -> Unit) = when {
    allowed != Allowed.YES -> Hello(allowed, here != Tab.DOWNLOADS, onAllow) { to(Tab.DOWNLOADS) }
    trouble && all == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Instead(Glyphs.Error, tr("Android didn't send the list of videos."), detail = tr("This usually goes away by itself."), action = tr("Try again")) { library.refresh() }
    }
    else -> Handoff(shelves, bones = bones) { content(it) }
  }

  CompositionLocalProvider(LocalPlaying provides live?.address, LocalChosen provides chosen?.let { keys -> Chosen(keys) { video -> chosen = if (video.key in keys) keys - video.key else keys + video.key } }) {
    Box(
      Modifier.fillMaxSize().fluid().background(colours.background).pointerInput(Unit) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
          finger[0] = down.position.x
          finger[1] = down.position.y
        }
      },
    ) {
      val videos = all.orEmpty()
      rememberTransition(ways, "pages").AnimatedContent(
        Modifier.fillMaxSize().under(under),
        transitionSpec = { if (targetState.endsWith(THEN + SEARCH) || initialState.endsWith(THEN + SEARCH)) dissolve() else turn(targetState.length > initialState.length, Tongue.fromRight) },
      ) { way ->
        val where = way.substringAfterLast(THEN)
        CompositionLocalProvider(LocalAround provides remember { Around { high } }) {
          Box(Modifier.fillMaxSize().lit()) { pages.SaveableStateProvider(way) {
            when {
              where == SETTINGS -> SettingsPage(::back) { go(PART + it.name) }
              where.startsWith(PART) -> SettingsPart(Part.valueOf(where.removePrefix(PART)), { go(PLACES) }, { go(KIDS) }, ::back)
              where == SEARCH -> SearchPage(shelves, seen, shut, ::back, ::link, go)
              where == TV -> TvPage(::back) { play(it, listOf(it)) }
              where == PLACES -> PlacesPage(shelves?.folders.orEmpty(), ::back)
              where == KIDS -> KidsSetup(shelves?.folders.orEmpty(), ::back)
              where.startsWith(BROWSE) -> BrowsePage(where.removePrefix(BROWSE), browsed, ::back) { to(Tab.DOWNLOADS) }
              where == PCS -> PcsPage(::back) { go("$PC${it.id}|") }
              where.startsWith(PC) -> {
                val pcs by App.app.pcs.all.flow.collectAsStateWithLifecycle()
                val pc = pcs.firstOrNull { it.id == where.removePrefix(PC).substringBefore('|') }
                if (pc != null) PcPage(pc, where.substringAfter('|'), seen, ::back, { go("$PC${pc.id}|$it") }, { trail = HOME }, go)
              }
              where == HOME -> {
                // The pages beside this one are made once it stands, so that a swipe finds them ready
                val ready by produceState(0) {
                  delay(700)
                  value = tabs.size - 1
                }
                HorizontalPager(state, Modifier.fillMaxSize().graphicsLayer { alpha = comes.floatValue }, beyondViewportPageCount = ready, userScrollEnabled = chosen == null && allowed == Allowed.YES, key = { tabs[it] }) { n ->
                  val one = tabs[n]
                  OnPage(state, n) {
                    when (one) {
                      Tab.HOME -> videos({ HomeBones() }) { now -> HomeTab(now, seen, here == Tab.HOME && page == HOME, rememberLazyGridState().also { tops[one] = it }, films, heroes, go) }
                      Tab.LIBRARY -> videos({ WallBones(one.title) }) { now -> LibraryTab(now, kinds, seen, go) { tops[one] = it } }
                      Tab.PERSONAL -> videos({ WallBones(one.title) }) { now -> PersonalTab(now.personal, seen, shut, state.settledPage == n, go) { tops[one] = it } }
                      Tab.DOWNLOADS -> LinkPage(seen, rememberLazyGridState().also { tops[one] = it }, go) {
                        browsed++
                        go(BROWSE + it)
                      }
                    }
                  }
                }
              }
              where == BIN -> BinPage(::back)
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
                FolderPage(remember(videos, id) { videos.filter { it.folderId == id } }, seen, ::back, go)
              }
              where == HEARTS -> HeartsPage(shelves?.main?.hearts.orEmpty(), seen, ::back, go)
              where == HISTORY -> HistoryPage(videos, seen, ::back, go)
              where.startsWith(MINE) -> if (shut) Locked(tr("Personal"), spacing(), ::back) { App.app.unlocked.value = true } else when (Mine.valueOf(where.removePrefix(MINE))) {
                Mine.GO_ON -> SomePage(tr("Continue watching"), shelves?.personal?.goOn.orEmpty(), seen, ::back, go)
                Mine.HEARTS -> HeartsPage(shelves?.personal?.hearts.orEmpty(), seen, ::back, go)
                Mine.LATER -> SomePage(tr("Watch later"), shelves?.personal?.wanted.orEmpty(), seen, ::back, go)
              }
              where.startsWith(COLLECTION) -> {
                val name = where.removePrefix(COLLECTION)
                val collections by App.app.collections.flow.collectAsStateWithLifecycle()
                CollectionPage(name, remember(collections, videos) { inOrder(collections[name].orEmpty(), videos) }, seen, ::back, go)
              }
              else -> {
                val show = shelves?.shows?.firstOrNull { it.key == where.removePrefix(SHOW) }
                if (show != null) {
                  ShowPage(show, seen, way == trail, ::back, go)
                } else {
                  Column(Modifier.padding(spacing())) {
                    PageTitle(tr("Show"), ::back)
                    if (shelves == null) RowBones(6) else Instead(Glyphs.Library, tr("This show is no longer on your phone."), action = tr("Go back"), onAction = ::back)
                  }
                }
              }
            }
          } }
        }
      }
      // The page goes out behind what floats there
      val dark = colours.background
      val rises by animateFloatAsState(if (tabbed || acts != null || bar != null || onTv != null) 1f else 0f, tween(Motion.NORMAL), label = "ground")
      // Three buttons are higher than the line for gestures, and lift the dock. What is below it is solid in both cases
      val lifted = (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() - Space.xl).coerceAtLeast(Dp.Hairline)
      if (!page.startsWith(BROWSE) && !asks) Spacer(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(Size.fade + lifted).drawBehind {
          val foot = size.height - lifted.toPx()
          // Without a dock, only what the phone itself has there needs a ground
          val high = foot * (0.5f + 0.5f * rises)
          drawRect(Fade.rises(dark, foot - high, foot), Offset(0f, foot - high), size.copy(height = size.height - foot + high))
        },
      )
      Dock(
        under, tabs, state, tabbed, acts,
        when {
          onTv != null -> ({ TvBar(onTv) { go(TV) } })
          bar != null -> ({ NowRow(bar) { from -> show(from) } })
          else -> null
        },
        Modifier.align(Alignment.BottomCenter).onSizeChanged { high = it.height }, onSearch = { go(SEARCH) },
      ) { n ->
        // A second tap goes back up
        if (n == state.currentPage && page == HOME) tops[tabs[n]]?.let { scope.launch { it.animateScrollToItem(0) } }
        to(tabs[n])
      }
      val palette = colours
      CompositionLocalProvider(LocalAround provides remember { Around { high } }) {
        // A web page doesn't like to be drawn twice
        val below = if (page.startsWith(BROWSE)) Opaque else under
        NoticePlace(Modifier.align(Alignment.BottomCenter).aboveTheEdge().padding(horizontal = Space.l, vertical = Space.s)) { Modifier.lifted(Radius.control).glass(below, palette, Corner.control).clip(Radius.control) }
      }
    }
  }
  // What one may download lies over whatever page one is on
  val offered by App.app.offered.collectAsStateWithLifecycle()
  offered?.let { found ->
    val done = { App.app.offered.value = null }
    // What a page gave mostly only plays there
    AddSheet(found, done, { link(found.address) }.takeIf { found.page == null }, done)
  }
  val listed by App.app.listed.collectAsStateWithLifecycle()
  listed?.let { many -> ListSheet(many, { App.app.listed.value = null }) { App.app.listed.value = null } }
  val refused by App.app.vault.trouble.collectAsStateWithLifecycle()
  refused?.let { text -> Question(text, App.app.vault::forgetTrouble, "OK", App.app.vault::forgetTrouble) {} }
  sounding?.let { video -> SoundSheet(video) { sounding = null } }
  SoundSaid(sounding != null)
  held?.let { video -> Options(video, seen[video.key], { held = null }, { go(SEND + video.address) }, { go(SHRINK + video.address) }, { sounding = video }, { chosen = setOf(video.key) }.takeIf { (page == HOME && here != Tab.HOME || page.startsWith(FOLDER)) && !video.far && video.id == null && !video.hidden }) { play(video, listOf(video), fromStart = true) } }
}

/** For pages without a name that stays. */
@Composable
internal fun Modifier.leavesUnderTheClock(): Modifier {
  val clock = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
  return leavesAbove { clock }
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

/** What the phone and the dock need at the edges. The lower one is only read when it is used, because the dock comes and goes. */
private class Room(private val bars: PaddingValues, private val top: Dp?, private val high: () -> Dp) : PaddingValues {
  override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = bars.calculateLeftPadding(layoutDirection)

  override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = bars.calculateRightPadding(layoutDirection)

  override fun calculateTopPadding(): Dp = top ?: bars.calculateTopPadding()

  override fun calculateBottomPadding(): Dp = maxOf(bars.calculateBottomPadding() + Space.xl, high() + Space.l)
}

/** What one keeps clear of at the edges. A page that lies under its name begins right there, or [top] says where. */
@Composable
fun spacing(top: Dp? = null): PaddingValues {
  val bars = WindowInsets.safeDrawing.asPaddingValues()
  val around = LocalAround.current
  val density = LocalDensity.current
  return remember(bars, around, density, top) { Room(bars, top ?: around.top) { with(density) { around.high().toDp() } } }
}

/** For what stands at the bottom of a page and doesn't scroll. */
@Composable
internal fun Modifier.aboveTheEdge(): Modifier {
  val high = LocalAround.current.high
  val phone = WindowInsets.safeDrawing
  return windowInsetsPadding(phone.only(WindowInsetsSides.Horizontal)).layout { one, room ->
    // The dock keeps clear of the phone's own edge already
    val more = maxOf(high(), phone.getBottom(this))
    val part = one.measure(room.offset(vertical = -more))
    layout(part.width, part.height + more) { part.placeRelative(0, 0) }
  }
}

/** The first page before anything is known: its large picture, and the cards below it. */
@Composable
private fun HomeBones() = Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(bottom = Space.xs + Size.dock)) {
  Spacer(Modifier.weight(1f))
  Column(Modifier.fillMaxWidth().padding(bottom = Space.xxl + Space.l), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Bone(Modifier.fillMaxWidth(0.5f).height(Space.xxl), Radius.play)
    Bone(Modifier.fillMaxWidth(0.3f).height(Space.m), Radius.play)
    Bone(Modifier.size(Size.thumb + Space.xxl, Size.button), Radius.play)
  }
  BoneLine(0.4f, Modifier.padding(horizontal = Space.l))
  Row(Modifier.padding(start = Space.l, top = Space.m, bottom = Space.xl + Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
    Bone(Modifier.size(Size.card, Size.card * 9 / 16))
    Bone(Modifier.weight(1f).height(Size.card * 9 / 16))
  }
}

/** A wall of pictures before anything is known. */
@Composable
private fun WallBones(title: String) = Titled(title, { 0f }, {}) {
  Column(Modifier.padding(spacing()).padding(horizontal = Space.l), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    Bone(Modifier.fillMaxWidth().height(Size.track), Radius.play)
    repeat(4) {
      Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        repeat(2) { n ->
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Bone(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            BoneLine(if (n == 0) 0.7f else 0.5f)
          }
        }
      }
    }
  }
}

private val PAUSED = MutableStateFlow(true)
private val NOWHERE = MutableStateFlow(0L)

/** What plays, above the dock. A tap makes it as large as the screen. */
@Composable
private fun NowRow(video: Video, onOpen: (Rect) -> Unit) {
  val player by App.app.running.collectAsStateWithLifecycle()
  val paused by (player?.paused ?: PAUSED).collectAsStateWithLifecycle()
  val position by (player?.positionMs ?: NOWHERE).collectAsStateWithLifecycle()
  val duration by (player?.durationMs ?: NOWHERE).collectAsStateWithLifecycle()
  var place by remember { mutableStateOf(Rect.Zero) }
  DockRow(
    video.title, tr("{0} of {1}", clock(position), clock(duration)), paused, tr("Open the player"), { onOpen(place) }, { player?.toggle() }, { player?.stop() },
    Modifier.onGloballyPositioned { place = it.boundsInWindow() },
  ) { Still(video, Modifier.height(Size.mini).aspectRatio(16f / 9f)) }
}

/** What plays, wherever that is. */
@Composable
internal fun DockRow(
  title: String, detail: String, paused: Boolean, opens: String, onOpen: () -> Unit, onToggle: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier, picture: @Composable () -> Unit,
) = Row(
  modifier.fillMaxSize().clickable(onClickLabel = opens, onClick = onOpen).padding(start = Space.s, end = Space.xs),
  verticalAlignment = Alignment.CenterVertically,
) {
  picture()
  Column(Modifier.weight(1f).padding(horizontal = Space.m)) {
    Text(title, style = Type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
  Tap(if (paused) Glyphs.Play else Glyphs.Pause, if (paused) tr("Play") else tr("Pause"), onClick = onToggle)
  Tap(Glyphs.Close, tr("Stop"), onClick = onStop)
}
