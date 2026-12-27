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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import android.os.Build
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import com.mira.player.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.data.Links
import com.mira.player.data.Pc
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Shows
import com.mira.player.data.Video
import com.mira.player.loading.Updating
import com.mira.player.player.PlayerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

private const val HOME = "home"
private const val SETTINGS = "settings"

/** With the name of the group. */
private const val PART = "settings:"
private const val PRIVATE = "private"
private const val CLEAN_UP = "clean up"
private const val LINK = "link"
private const val FOLDER = "folder:"
private const val SHOW = "show:"
private const val COLLECTION = "collection:"
private const val PCS = "pcs"

/** With the PC, a line, and the folder on it. */
private const val PC = "pc:"

private fun before(page: String): String = when {
  page == PRIVATE || page == CLEAN_UP || page == PCS || page.startsWith(PART) -> SETTINGS
  page.startsWith(PC) && !page.endsWith("|") -> page.substringBefore('|') + "|" + page.substringAfter('|').substringBeforeLast('/', "")
  else -> HOME
}

/** Whether Android lets the app see videos, and what one can do about it. */
enum class Allowed { YES, NOT_ASKED, REFUSED }

/** Whether something of the app stands below the page. That keeps clear of the phone's own bar then. */
private val LocalBarBelow = compositionLocalOf { false }

/** The folders and shows of one page are asked for by name, so the page survives when Android makes the screen anew. */
@Composable
fun Home(allowed: Allowed, onAllow: () -> Unit) {
  val context = LocalContext.current
  val view = LocalView.current
  val library = App.app.library
  val all by library.videos.collectAsState()
  val trouble by library.trouble.collectAsState()
  val seen by App.app.seen.flow.collectAsState()
  val shelves = rememberShelves(all, seen)
  var page by rememberSaveable { mutableStateOf(HOME) }
  var asked by rememberSaveable { mutableStateOf("") }
  var held by remember { mutableStateOf<Video?>(null) }
  val live = playing()
  val wanted by App.app.wanted.collectAsState()
  LaunchedEffect(wanted) {
    if (wanted != null) page = LINK
    // Android only lets downloads begin while the app can be seen
    App.app.downloads.start()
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

  BackHandler(page != HOME || asked.isNotEmpty()) { if (page != HOME) page = before(page) else asked = "" }

  val top = rememberLazyGridState()
  val hero = shelves?.goOn?.firstOrNull()
  // The large picture says it all already
  val heroThere by remember { derivedStateOf { top.firstVisibleItemIndex == 0 } }
  val resumes = live ?: hero.takeIf { page != HOME || !heroThere || asked.isNotBlank() }
  val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  val bar = resumes?.takeIf { allowed == Allowed.YES && !typing && page != LINK && page != PRIVATE }

  Column(Modifier.fillMaxSize().background(colours.background).edges(colours.background, covered = page == HOME || bar != null)) {
    CompositionLocalProvider(LocalBarBelow provides (page == HOME || bar != null)) {
      AnimatedContent(
        page, Modifier.weight(1f), transitionSpec = { fadeIn(tween(Motion.NORMAL)) togetherWith fadeOut(tween(Motion.QUICK)) }, label = "page",
      ) { where ->
        val videos = all.orEmpty()
        when {
          where == SETTINGS -> SettingsPage({ page = HOME }, { page = PCS }, { page = PRIVATE }, { page = CLEAN_UP }) { page = PART + it.name }
          where.startsWith(PART) -> SettingsPart(Part.valueOf(where.removePrefix(PART))) { page = SETTINGS }
          where == LINK -> LinkPage(seen, { page = HOME }) { play(it, listOf(it)) }
          where == PRIVATE -> PrivatePage(seen, { page = SETTINGS }, { held = it }, ::play)
          where == PCS -> PcsPage({ page = SETTINGS }) { page = "$PC${it.id}|" }
          where.startsWith(PC) -> {
            val pcs by App.app.pcs.all.flow.collectAsState()
            val pc = pcs.firstOrNull { it.id == where.removePrefix(PC).substringBefore('|') }
            if (pc != null) PcPage(pc, where.substringAfter('|'), seen, { page = before(where) }, { page = "$PC${pc.id}|$it" }, { page = HOME }, { held = it }, ::play)
          }
          allowed != Allowed.YES -> Ask(allowed, onAllow)
          trouble && all == null -> Instead(
            Glyphs.Error, tr("Android didn't send the list of videos."), Modifier.padding(spacing()), tr("This usually goes away by itself."), tr("Try again"),
          ) { library.refresh() }
          where == HOME -> {
            if (all == null || shelves == null) {
              HomeBones()
            } else if (asked.isNotBlank()) {
              Found(videos, shelves, seen, asked, { asked = "" }, ::link, { held = it }, ::play)
            } else {
              Start(
                shelves, seen, top, { page = LINK }, { page = FOLDER + it }, { page = SHOW + it }, { page = COLLECTION + it }, { page = "$PC${it.id}|" }, onAllow, { held = it }, ::play,
              )
            }
          }
          all == null -> Column(Modifier.padding(spacing())) { RowBones(6) }
          where == CLEAN_UP -> CleanUpPage(videos, seen) { page = SETTINGS }
          where.startsWith(FOLDER) -> {
            val id = where.removePrefix(FOLDER).toLongOrNull()
            FolderPage(videos.filter { it.folderId == id }, seen, { page = HOME }, { held = it }, ::play)
          }
          where.startsWith(COLLECTION) -> {
            val name = where.removePrefix(COLLECTION)
            val collections by App.app.collections.flow.collectAsState()
            CollectionPage(name, inOrder(collections[name].orEmpty(), videos), seen, { page = HOME }, { held = it }, ::play)
          }
          else -> {
            val show = shelves?.shows?.firstOrNull { it.key == where.removePrefix(SHOW) }
            if (show != null) {
              ShowPage(show, seen, { page = HOME }, { held = it }, ::play)
            } else {
              Column(Modifier.padding(spacing())) {
                PageTitle(tr("Show"), { page = HOME })
                if (shelves == null) RowBones(6) else Instead(Glyphs.Videos, tr("This show is no longer on your phone."), action = tr("Go back")) { page = HOME }
              }
            }
          }
        }
      }
    }
    AnimatedVisibility(
      bar != null, enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(tween(Motion.NORMAL)), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.QUICK)),
    ) {
      // Kept while it goes
      var last by remember { mutableStateOf(bar) }
      if (bar != null) last = bar
      last?.let { video ->
        NowBar(video, seen[video.key], video.address == live?.address, page != HOME) { from ->
          play(video, shelves?.queueOf(video) ?: listOf(video), from = from)
        }
      }
    }
    if (page == HOME) BottomBar(asked, allowed == Allowed.YES, { asked = it }, { page = LINK }, { page = SETTINGS })
  }
  val refused by App.app.vault.trouble.collectAsState()
  refused?.let { text -> Question(text, App.app.vault::forgetTrouble, "OK", App.app.vault::forgetTrouble) {} }
  held?.let { video -> Options(video, seen[video.key], { held = null }) { play(video, listOf(video), fromStart = true) } }
}

@Composable
private fun rememberShelves(videos: List<Video>?, seen: Map<String, Seen>): Shelves? {
  val settings by App.app.settings.flow.collectAsState()
  val links by App.app.links.flow.collectAsState()
  val later by App.app.later.flow.collectAsState()
  val collections by App.app.collections.flow.collectAsState()
  val shelves by produceState<Shelves?>(null, videos, seen, links, later, collections, settings.posters) {
    if (videos != null) value = withContext(Dispatchers.Default) { Shelves.of(videos, seen, links, later, collections, settings.posters) }
  }
  return shelves
}

/** What the phone keeps for itself at the edges. */
@Composable
fun spacing(): PaddingValues {
  val bars = WindowInsets.safeDrawing.asPaddingValues()
  val direction = LocalLayoutDirection.current
  return PaddingValues(
    start = bars.calculateStartPadding(direction), end = bars.calculateEndPadding(direction), top = bars.calculateTopPadding(),
    bottom = Space.xl + if (LocalBarBelow.current) Dp.Hairline else bars.calculateBottomPadding(),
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
  windowInsetsPadding(WindowInsets.safeDrawing.only(if (LocalBarBelow.current) WindowInsetsSides.Horizontal else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))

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
        if (text != null) Text(text, Modifier.background(colours.text, Radius.control).padding(horizontal = Space.m, vertical = Space.s), color = colours.background, style = Type.label.strong)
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

/** What goes on sideways under a name. */
private fun LazyGridScope.shelf(name: String, count: Int? = null, content: LazyListScope.() -> Unit) = whole(name) {
  Column {
    Section(name, count)
    LazyRow(contentPadding = PaddingValues(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m), content = content)
  }
}

@Composable
private fun Start(
  shelves: Shelves, seen: Map<String, Seen>, state: LazyGridState, onLink: () -> Unit,
  onFolder: (Long) -> Unit, onShow: (String) -> Unit, onCollection: (String) -> Unit, onPc: (Pc) -> Unit, onAllow: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit,
) {
  val pcs by App.app.pcs.all.flow.collectAsState()
  val settings by App.app.settings.flow.collectAsState()
  val known by App.app.posters.all.collectAsState()
  val updating by App.app.updating.state.collectAsState()
  val context = LocalContext.current
  val hero = shelves.goOn.firstOrNull()
  val others = shelves.goOn.drop(1)

  Rows(state) {
    if (hero != null) {
      whole("hero") {
        BoxWithConstraints { Hero(hero, seen[hero.key], maxWidth >= Size.wide, { onHold(hero) }) { onPlay(hero, shelves.queueOf(hero)) } }
      }
    }
    if (updating is Updating.State.Ready || updating is Updating.State.Getting) whole("update") { UpdateRow() }
    if (Library.mayReadSome(context)) whole("some") { Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), onClick = onAllow) }
    if (Build.VERSION.SDK_INT >= 30 && settings.tipFiles && !Library.mayReadAllFiles() && !Library.mayReadSome(context)) {
      whole("files") {
        Row(Modifier.padding(end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f)) {
            Goes(tr("Is a video missing?"), tr("Android hides some types, such as VOB and RMVB, until you allow it")) { runCatching { context.startActivity(allFilesPage(context.packageName)) } }
          }
          Tap(Glyphs.Close, tr("Don't show this again"), tint = colours.muted) { App.app.settings.change { it.copy(tipFiles = false) } }
        }
      }
    }
    if (shelves.empty) whole("empty") { Middle { Instead(Glyphs.Videos, tr("There are no videos on this phone yet."), action = tr("Play a link"), onAction = onLink) } }
    if (others.isNotEmpty()) {
      shelf(tr("Continue watching")) {
        items(others, { it.address }) { video -> VideoCard(video, seen[video.key], onHold = { onHold(video) }) { onPlay(video, shelves.queueOf(video)) } }
      }
    }
    if (shelves.wanted.isNotEmpty()) {
      shelf(tr("Watch later")) {
        items(shelves.wanted, { it.address }) { video -> VideoCard(video, null, onHold = { onHold(video) }) { onPlay(video, shelves.queueOf(video)) } }
      }
    }
    if (shelves.fresh.isNotEmpty()) {
      shelf(tr("Recently added")) {
        items(shelves.fresh, { it.address }) { video -> VideoCard(video, null, onHold = { onHold(video) }) { onPlay(video, shelves.queueOf(video)) } }
      }
    }
    if (shelves.shows.isNotEmpty()) {
      shelf(tr("Shows"), shelves.shows.size) {
        items(shelves.shows, { it.key }) { show ->
          val next = Shows.upNext(show, seen)
          if (settings.posters) {
            PosterCard(known[Posters.keyOf(show)], next, show.title, episodes(show.episodes.size)) { onShow(show.key) }
          } else {
            ShowCard(show, next) { onShow(show.key) }
          }
        }
      }
    }
    if (shelves.films.isNotEmpty()) {
      shelf(tr("Films"), shelves.films.size) {
        items(shelves.films, { it.address }) { film ->
          val about = listOfNotNull(film.tidy.year, clock(film.durationMs)).joinToString(", ")
          PosterCard(known[Posters.keyOf(film)], film, film.tidy.title, about, { onHold(film) }) { onPlay(film, listOf(film)) }
        }
      }
    }
    if (shelves.gathered.isNotEmpty()) whole("collections") { Section(tr("Collections"), shelves.gathered.size) }
    items(shelves.gathered, { COLLECTION + it.name }) { one -> PlaceRow(one.name, one.videos.size, one.videos.first()) { onCollection(one.name) } }
    if (shelves.folders.isNotEmpty()) whole("folders") { Section(tr("Folders"), shelves.folders.size) }
    items(shelves.folders, { it.id }) { folder -> PlaceRow(folder.name, folder.videos.size, folder.videos.first()) { onFolder(folder.id) } }
    if (pcs.isNotEmpty()) whole("pcs") { Section(tr("On your PC")) }
    items(pcs, { it.id }) { pc -> PlaceRow(pc.name, icon = Glyphs.Computer) { onPc(pc) } }
  }
}

@Composable
private fun Found(
  videos: List<Video>, shelves: Shelves, seen: Map<String, Seen>, asked: String, onClear: () -> Unit, onLink: (String) -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit,
) {
  val address = Links.find(asked)
  val found = remember(videos, asked) { if (address != null) emptyList() else Library.search(videos, asked) }
  Rows {
    // An address instead of a name
    if (address != null) {
      whole("link") { Solid(tr("Play this link"), Modifier.fillMaxWidth().padding(Space.l), Glyphs.Play, plays = true) { onLink(address) } }
    } else if (found.isEmpty()) {
      whole("nothing") { Middle { Instead(Glyphs.Search, tr("Nothing found for “{0}”.", asked.trim()), action = tr("Clear the search"), onAction = onClear) } }
    }
    items(found, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, shelves.queueOf(it)) } }
  }
}

/** The first page before anything is known. */
@Composable
private fun HomeBones() {
  Column(Modifier.padding(spacing())) {
    Bone(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    Spacer(Modifier.height(Space.xxl))
    RowBones(5)
  }
}

/** The search, a link and the settings, where a thumb reaches them. */
@Composable
private fun BottomBar(asked: String, searches: Boolean, onAsk: (String) -> Unit, onLink: () -> Unit, onSettings: () -> Unit) {
  // With a keyboard connected, Android picks the first thing on the page when the app opens. That must not bring up the other keyboard
  val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
  val here = LocalWindowInfo.current.isWindowFocused
  var settled by remember { mutableStateOf(false) }
  LaunchedEffect(here) {
    delay(500)
    settled = here
  }
  Row(
    Modifier.fillMaxWidth().background(colours.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
      .padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (searches) {
      Field(
        asked, tr("Search your videos"), Modifier.weight(1f), Glyphs.Search, keyboard = KeyboardOptions(imeAction = ImeAction.Search),
        inner = Modifier.focusProperties { canFocus = touch || settled }, onChange = onAsk,
      )
    } else {
      Spacer(Modifier.weight(1f))
    }
    Tap(Glyphs.Link, tr("Play a link"), Modifier.padding(start = Space.xs), onClick = onLink)
    Tap(Glyphs.Settings, tr("Settings"), onClick = onSettings)
  }
}

private val PAUSED = MutableStateFlow(true)
private val NOWHERE = MutableStateFlow(0L)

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

  Column(Modifier.fillMaxWidth().background(colours.raised).onGloballyPositioned { place = it.boundsInWindow() }) {
    Progress(part)
    Row(
      Modifier.fillMaxWidth().clickable(onClickLabel = tr("Open the player")) { onOpen(place) }
        .windowInsetsPadding(WindowInsets.safeDrawing.only(if (lowest) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal))
        .heightIn(min = Size.play).padding(start = Space.l, end = Space.s),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Thumb(video, Modifier.width(Size.play).aspectRatio(16f / 9f).clip(Radius.art))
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
  }
}

/** Why Mira wants to see the videos, and the way to allow it. */
@Composable
private fun Ask(allowed: Allowed, onAllow: () -> Unit) {
  Box(Modifier.fillMaxSize().padding(spacing()), contentAlignment = Alignment.Center) {
    if (allowed == Allowed.REFUSED) {
      Instead(
        Glyphs.Lock, tr("Mira isn't allowed to see your videos."), detail = tr("Android no longer asks. In the settings, open “Permissions” and allow “Photos and videos”."),
        action = tr("Open settings"), onAction = onAllow,
      )
    } else {
      Instead(Glyphs.Videos, tr("Mira needs to see your videos to show them."), detail = tr("They stay on this phone."), action = tr("Show my videos"), onAction = onAllow)
    }
  }
}
