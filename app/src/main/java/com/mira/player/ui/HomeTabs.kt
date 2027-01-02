package com.mira.player.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Bin
import com.mira.player.data.Folder
import com.mira.player.data.Library
import com.mira.player.data.Places
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Show
import com.mira.player.data.SortBy
import com.mira.player.data.Spot
import com.mira.player.data.Video
import com.mira.player.loading.Updating
import com.mira.player.said
import com.mira.player.tr
import com.mira.player.trn
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun now(): Settings {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  return settings
}

// The first page

/** How many films one can swipe through at the top of the first page. */
private const val HEROES = 5
private const val MOST = 12

/** The large pictures at the top: what one was watching, and then what one wanted to watch and what is new. */
internal fun heroes(shelves: Shelves): List<Video> = (shelves.goOn.take(1) + shelves.wanted.take(2) + shelves.fresh).distinctBy { it.key }.take(HEROES)

/** How high the large picture is, for the height of the screen. */
private fun part(dark: Boolean, wide: Boolean) = if (dark) (if (wide) 0.82f else 0.534f) else if (wide) 0.56f else 0.44f

/** What goes on sideways under a name. The cards lean into the way they are pushed. */
private fun LazyGridScope.shelf(name: String, videos: List<Video>, seen: Map<String, Seen>, go: Go, shelves: Shelves, wide: Dp = Size.card, onOpen: (() -> Unit)? = null) {
  if (videos.isEmpty()) return
  across(name) {
    Column(Modifier.padding(bottom = Space.s)) {
      Section(name, onOpen = onOpen)
      val state = rememberLazyListState()
      val lean = rememberLean(state)
      LazyRow(state = state, contentPadding = PaddingValues(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        items(videos, { it.address }, { "card" }) { video -> VideoCard(video, seen[video.key], Modifier.width(wide).leans(lean), onHold = { go.hold(video) }) { go.play(video, shelves.queueOf(video)) } }
      }
    }
  }
}

@Composable
internal fun HomeTab(shelves: Shelves, seen: Map<String, Seen>, front: Boolean, state: LazyGridState, films: PagerState, heroes: List<Video>, go: Go) = BoxWithConstraints {
  val updating by App.app.updating.state.collectAsStateWithLifecycle()
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  val some = Library.mayReadSome(LocalContext.current)
  val settings = now()
  val dark = colours.dark
  val wide = maxWidth >= Size.wide
  val columns = columnsOf(maxWidth - Space.xxl, Size.cell)
  val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
  val picture = screen * part(dark, wide)
  // The show one is in the middle of comes first
  val shows = remember(shelves, seen) { shelves.shows.sortedByDescending { show -> show.episodes.maxOf { seen[it.key]?.at ?: 0 } }.take(MOST) }
  val fresh = remember(shelves, heroes) { shelves.fresh.filter { shelves.fresh.size > 1 || it !in heroes } }

  val list: @Composable () -> Unit = {
    Pictures(state, columns, top = if (heroes.isEmpty()) null else Dp.Hairline) {
      if (heroes.isNotEmpty()) across("hero") { Heroes(heroes, seen, films, picture, wide, go, shelves) }
      if (updating is Updating.State.Ready || updating is Updating.State.Getting) across("update") { UpdateRow() }
      if (some) across("some") { OnItsCard(Modifier.padding(top = Space.m)) { Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), Glyphs.Info, onClick = go.allow) } }
      if (shelves.main.empty) {
        across("empty") {
          Middle {
            // Nothing for this page, but there is something
            if (shelves.personal.all.isNotEmpty()) {
              Instead(Glyphs.Personal, tr("All your videos are under “Personal”."), detail = tr("Videos from the camera and from messengers don't show up on this page."), action = tr("Show them")) { go.tab(Tab.PERSONAL) }
            } else {
              Instead(Glyphs.Movie, tr("There are no videos on this phone yet."), action = tr("Play or download a link")) { go.tab(Tab.DOWNLOADS) }
            }
          }
        }
      }
      shelf(tr("Continue watching"), shelves.goOn.drop(1), seen, go, shelves, onOpen = go::history)
      if (shows.isNotEmpty()) across("shows") {
        Column(Modifier.padding(bottom = Space.s)) {
          Section(tr("Shows"))
          LazyRow(contentPadding = PaddingValues(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            items(shows, { it.key }, { "poster" }) { show -> ShowPoster(show, known[Posters.keyOf(show)]?.takeIf { settings.posters }, seen, Modifier.width(Size.thumb), go) }
          }
        }
      }
      shelf(tr("Favourites"), shelves.main.hearts.take(MOST), seen, go, shelves, Size.cell, go::hearts)
      shelf(tr("Watch later"), shelves.wanted, seen, go, shelves, Size.cell)
      if (fresh.isNotEmpty()) across("fresh") { Section(tr("Recently added")) }
      items(fresh, { "new ${it.address}" }, contentType = { "card" }) { video ->
        VideoCard(video, seen[video.key], Modifier.padding(bottom = Space.l), dayOf(video.added), { go.hold(video) }) { go.play(video, shelves.queueOf(video)) }
      }
    }
  }
  if (heroes.isEmpty()) {
    Titled(tr("Home"), state::gone, { Round(Glyphs.Settings, tr("Settings"), onClick = go::settings) }, content = list)
    return@BoxWithConstraints
  }

  val density = LocalDensity.current
  val clock = WindowInsets.statusBars.getTop(density).toFloat()
  /** How far the large picture has gone up under the clock, from 0 to 1. */
  fun Density.gone(): Float {
    if (state.firstVisibleItemIndex > 0) return 1f
    val from = (picture * if (dark) 0.74f else 1f).toPx() - clock - Space.xxl.toPx()
    return ((state.firstVisibleItemScrollOffset - from) / Space.xxl.toPx()).coerceIn(0f, 1f)
  }
  Box(Modifier.fillMaxSize().leavesAbove { clock * gone() }) { list() }
  val away by remember(density, picture, clock) { derivedStateOf { density.gone() > 0.5f } }
  // The page stays there while one is on the next one
  LaunchedEffect(away, front) { Film.covered.value = front && !away }
  DisposableEffect(Unit) { onDispose { Film.covered.value = false } }
}

/** How a large picture ends: on a dark page it turns into the light of the page, and on a light one it hangs over it with round corners. */
@Composable
internal fun Modifier.melts(): Modifier = if (colours.dark) {
  graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    strip(Fade.clock, 0f, size.height * 0.2f)
    drawRect(Fade.melts, blendMode = BlendMode.DstIn)
  }
} else {
  throws(Shades.hero, colours.drop, Radius.hero).clip(Radius.hero).drawWithContent {
    drawContent()
    strip(Fade.clock, 0f, size.height * 0.2f)
  }
}

/** One film fills the upper half of the screen, and the whole app takes on its light. A swipe turns it into the next one. */
@Composable
private fun Heroes(films: List<Video>, seen: Map<String, Seen>, state: PagerState, picture: Dp, wide: Boolean, go: Go, shelves: Shelves) {
  val dark = colours.dark
  val now = films.getOrElse(state.currentPage) { films.first() }
  val settled = films.getOrElse(state.settledPage) { films.first() }
  LaunchedEffect(settled) { Film.shown.value = settled }
  val style = Type.display.atMost(1.3f)
  val density = LocalDensity.current
  Box(Modifier.fillMaxWidth()) {
    val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    HorizontalPager(state, Modifier.fillMaxWidth().height(picture).melts(), key = { films.getOrNull(it)?.address ?: it }, beyondViewportPageCount = 1) { n ->
      val film = films.getOrNull(n) ?: return@HorizontalPager
      OnPage(state, n) {
        Box(
          Modifier.fillMaxSize().graphicsLayer {
            // They lie on each other, and the upper one goes away or comes
            val by = state.currentPage - n + state.currentPageOffsetFraction
            val far = abs(by).coerceAtMost(1f)
            translationX = towards * by * size.width * 0.94f
            scaleX = 1f + far * 0.12f
            scaleY = scaleX
            alpha = if (by >= 0f) (if (by >= 1f) 0f else 1f) else 1f - far
          }.gives(label = tr("Play"), holdLabel = tr("Options"), onHold = { go.hold(film) }) { go.play(film, shelves.queueOf(film)) }.semantics { contentDescription = film.title },
        ) { Still(film, Modifier.fillMaxSize(), cut = if (wide) Cut.FULL else Cut.TALL, corner = Dp.Hairline) }
      }
    }
    OnPicture(
      Glyphs.Settings, tr("Settings"), Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(top = Space.m, end = Space.l), go::settings,
    )
    BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
      val measurer = rememberTextMeasurer()
      // As many lines for all of them as the longest name needs, so that nothing below moves while one swipes
      val room = constraints.maxWidth - with(density) { Space.xxl.roundToPx() }
      val lines = remember(films, style, density, room) { films.maxOf { measurer.measure(nameOf(it), style, maxLines = 2, constraints = Constraints(maxWidth = room.coerceAtLeast(1))).lineCount } }
      val high = with(density) { style.lineHeight.toDp() }
      val from = if (!dark) picture + Space.m else picture - (if (wide) high * 3 + Size.button else high * 1.6f) - high * (lines - 1)
      Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = from.coerceAtLeast(Dp.Hairline)), horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
        HeroWords(now, seen[now.key], state, style, high * lines, wide)
        Row(Modifier.padding(top = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) { HeroButtons(now, seen[now.key], go, shelves) }
        Dots(films.size, { state.currentPage + state.currentPageOffsetFraction }, Modifier.padding(top = Space.l))
      }
    }
  }
}

private fun nameOf(film: Video) = film.tidy.let { if (it.isEpisode && it.title.isNotEmpty()) it.title else film.title }

/** They follow the finger: gone by the time the next ones come. */
@Composable
private fun HeroWords(film: Video, known: Seen?, state: PagerState, style: TextStyle, high: Dp, wide: Boolean) {
  val towards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
  Column(
    Modifier.graphicsLayer {
      val by = state.currentPageOffsetFraction
      alpha = (1f - abs(by) * 2f).coerceIn(0f, 1f)
      translationX = -towards * by * Space.xxl.toPx() * 2
    },
    horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
  ) {
    Box(Modifier.height(high), contentAlignment = Alignment.BottomCenter) {
      Text(nameOf(film), Modifier.semantics { heading() }, style = style.even, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = if (wide) TextAlign.Start else TextAlign.Center)
    }
    Row(Modifier.padding(top = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      val tidy = film.tidy
      val about = if (LocalPlaying.current == film.address) tr("Playing") else if (known?.begun == true) left(known.durationMs - known.positionMs) else listOfNotNull(tidy.year, film.durationMs.takeIf { it > 0 }?.let(::brief)).joinToString(", ").ifEmpty { film.folder }
      if (known?.begun == true) Progress(known.part, Modifier.width(Size.reach))
      Text(listOf(tidy.number.takeIf { tidy.isEpisode && tidy.title.isNotEmpty() }.orEmpty(), about).filter { it.isNotEmpty() }.joinToString(", "), style = Type.label, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun HeroButtons(film: Video, known: Seen?, go: Go, shelves: Shelves) {
  val hearts by App.app.hearts.flow.collectAsStateWithLifecycle()
  // Only what is on the phone can be found again as a favourite
  val own = !film.far && film.id == null
  if (own) Box(Modifier.size(Size.button).lies(Radius.play)) { Heart(film.key in hearts, size = Size.button) { App.app.heart(film) } }
  Solid(if (known?.begun == true) tr("Resume") else tr("Play"), icon = Glyphs.Play) { go.play(film, shelves.queueOf(film)) }
  Round(Glyphs.Options, tr("Options"), size = Size.button) { go.hold(film) }
}

/** Which of them it is. The long one goes along with the finger. */
@Composable
private fun Dots(count: Int, at: () -> Float, modifier: Modifier = Modifier) {
  // The place stays, so that nothing moves once there are two
  if (count < 2) return Spacer(modifier.height(Size.dot))
  val palette = colours
  val turned = LocalLayoutDirection.current == LayoutDirection.Rtl
  Spacer(
    modifier.size(Size.dot * 3 + (Size.dot + Space.s) * (count - 1), Size.dot).drawBehind {
      val now = at()
      val dot = size.height
      var x = 0f
      repeat(count) { n ->
        val on = (1f - abs(now - n)).coerceIn(0f, 1f)
        val wide = dot * (1 + 2 * on)
        drawRoundRect(lerp(palette.track, palette.accent, on), Offset(if (turned) size.width - x - wide else x, 0f), Area(wide, dot), CornerRadius(dot / 2))
        x += wide + Space.s.toPx()
      }
    },
  )
}

// The library

/** What one can look at under “Library”. Only those there are. */
internal enum class Ways(private val english: String) {
  ALL(said("All")), FILMS(said("Films")), SHOWS(said("Shows")), FOLDERS(said("Folders"));

  val text: String get() = tr(english)
}

internal fun waysOf(shelves: Shelves): List<Ways> = Ways.entries.filter { it != Ways.FILMS || shelves.films.isNotEmpty() }.filter { it != Ways.SHOWS || shelves.shows.isNotEmpty() }

/** How many are chosen, in place of the name of the page. */
@Composable
internal fun titleOf(name: String): String = LocalChosen.current?.let { trn(it.keys.size, "1 selected", "{0} selected") } ?: name

/** Between the lists of a page, its name goes up by as much as each of them has gone. */
internal fun goneIn(state: PagerState, lists: List<LazyGridState>, most: Float): Float {
  val at = (state.currentPage + state.currentPageOffsetFraction).coerceIn(0f, lists.lastIndex.toFloat())
  val n = at.toInt()
  val here = lists[n].gone(most)
  return if (at == n.toFloat()) here else here + (lists[n + 1].gone(most) - here) * (at - n)
}

/** Everything that isn't personal, in up to four ways. One goes from one to the next with a tap or a swipe. */
@Composable
internal fun LibraryTab(shelves: Shelves, kinds: PagerState, seen: Map<String, Seen>, go: Go, onList: (LazyGridState) -> Unit) {
  val ways = waysOf(shelves)
  val all = Ways.entries.map { rememberLazyGridState() }
  val lists = ways.map { all[it.ordinal] }
  val scope = rememberCoroutineScope()
  val here = ways.getOrElse(kinds.currentPage) { Ways.ALL }
  SideEffect { onList(all[here.ordinal]) }
  Titled(
    titleOf(tr("Library")), { goneIn(kinds, lists, it) },
    actions = {
      if (LocalChosen.current != null) Round(Glyphs.Close, tr("Close")) { go.choose(null) } else Capsule {
        if (here == Ways.ALL) SortButton()
        Tap(Glyphs.Settings, tr("Settings"), onClick = go::settings)
      }
    },
    below = { OneOf(ways.map { it to it.text }, ways.getOrElse(kinds.targetPage) { Ways.ALL }, at = { kinds.currentPage + kinds.currentPageOffsetFraction }) { one -> scope.launch { kinds.animateScrollToPage(ways.indexOf(one)) } } },
  ) {
    HorizontalPager(kinds, Modifier.fillMaxSize(), key = { ways.getOrNull(it) ?: it }) { n ->
      OnPage(kinds, n) {
        when (ways.getOrNull(n)) {
          Ways.FILMS -> Films(shelves, seen, lists[n], go)
          Ways.SHOWS -> ShowsWall(shelves, seen, lists[n], go)
          Ways.FOLDERS -> Folders(shelves, lists[n], go)
          else -> AllVideos(shelves, seen, all[0], go)
        }
      }
    }
  }
}

/** In which order, with what there is to choose from. */
@Composable
internal fun SortButton(more: @Composable (() -> Unit) -> Unit = {}) {
  val settings = now()
  var choosing by remember { mutableStateOf(false) }
  Box {
    Tap(Glyphs.Sort, tr("Sort")) { choosing = true }
    Menu(choosing, { choosing = false }) {
      SORTS.forEach { (by, text) ->
        MenuRow(text, chosen = by == settings.sortBy) {
          App.app.settings.change { it.copy(sortBy = by) }
          choosing = false
        }
      }
      more { choosing = false }
    }
  }
}

/** What stands below a name in a wall of them: what they are sorted by, or when they came. */
internal fun detailOf(video: Video, by: SortBy): String = if (by == SortBy.LARGEST) size(video.size) else dayOf(video.added)

@Composable
private fun AllVideos(shelves: Shelves, seen: Map<String, Seen>, state: LazyGridState, go: Go) = BoxWithConstraints {
  val settings = now()
  val columns = columnsOf(maxWidth - Space.xxl, Size.cell)
  // With thousands of them, sorting takes a moment
  val sorted by produceState<List<Video>?>(null, shelves, settings.sortBy) { value = withContext(Dispatchers.Default) { Library.sorted(shelves.main.all, settings.sortBy) } }
  val some = sorted
  if (some == null) return@BoxWithConstraints Column(Modifier.padding(spacing())) { CardBones(columns) }
  Pictures(state, columns, says = { n -> some.getOrNull((n - 1).coerceAtLeast(0))?.let { placeOf(it, settings.sortBy) } }) {
    across("looking") { Looking() }
    if (some.isEmpty()) across("none") { Middle { Instead(Glyphs.Movie, tr("There are no videos on this phone yet.")) } }
    items(some, { it.address }, contentType = { "card" }) { video ->
      VideoCard(video, seen[video.key], Modifier.padding(bottom = Space.l).animateItem(null, Motion.settle(), null), detailOf(video, settings.sortBy), { go.hold(video) }) { go.play(video, shelves.queueOf(video)) }
    }
  }
}

/** While Mira goes through the phone. */
@Composable
internal fun Looking(modifier: Modifier = Modifier) {
  val looking by App.app.library.looking.collectAsStateWithLifecycle()
  val now = looking ?: return Spacer(Modifier.height(Dp.Hairline))
  OnItsCard(modifier.padding(bottom = Space.m)) {
    Column(Modifier.onCard().padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(tr("Looking through every folder"), style = Type.body)
      Text(if (now.part < 0f) tr("Android does this, and it can take a minute.") else tr("{0} in {1} so far", videos(now.videos), folders(now.folders)), style = Type.caption, color = colours.muted)
      if (now.part < 0f) Runs(Modifier.padding(top = Space.s)) else Progress(now.part, Modifier.padding(top = Space.s))
    }
  }
}

private fun folders(count: Int) = trn(count, "1 folder", "{0} folders")

/** What there is in which folders, and the way to go through all of them once more. */
@Composable
private fun LookAgain(all: List<Folder>) {
  val looking by App.app.library.looking.collectAsStateWithLifecycle()
  Crossfade(looking != null, Modifier.animateContentSize(Motion.settle()), tween(Motion.NORMAL), "looking") { now ->
    if (now) Looking() else Grouped(Modifier.padding(bottom = Space.m)) {
      Does(tr("Look through every folder again"), Glyphs.Update, tr("{0} in {1}", videos(all.sumOf { it.videos.size }), folders(all.size))) { App.app.library.lookEverywhere() }
      HiddenFolders()
    }
  }
}

/** Android has to allow it first. Whoever goes there from here wants to see them, and can turn them off again afterwards. */
@Composable
internal fun HiddenFolders() {
  val context = LocalContext.current
  val may = rememberSeesAll()
  // Before Android 11 there is no page to ask on
  if (!may && Build.VERSION.SDK_INT < 30) return
  if (may) {
    OnOff(tr("Hidden folders"), tr("Shows videos from folders that were put out of sight"), now().places[Places.TUCKED] == Spot.MAIN, Glyphs.Hidden, ::showHidden)
  } else {
    Goes(tr("Hidden folders and rare types"), tr("Android keeps them from Mira until you allow “access to all files”"), Glyphs.Hidden) { seeHidden(context) }
  }
}

private fun showHidden(on: Boolean) = App.app.settings.change { it.copy(places = it.places + (Places.TUCKED to if (on) Spot.MAIN else Spot.NOWHERE)) }

private fun seeHidden(context: Context) {
  showHidden(true)
  runCatching { context.startActivity(allFilesPage(context.packageName)) }
}

@Composable
private fun Films(shelves: Shelves, seen: Map<String, Seen>, state: LazyGridState, go: Go) = BoxWithConstraints {
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  val settings = now()
  Pictures(state, columnsOf(maxWidth - Space.xxl, Size.poster, least = 3)) {
    items(shelves.films, { it.address }, contentType = { "poster" }) { film ->
      PosterCard(
        known[Posters.keyOf(film)]?.takeIf { settings.posters }, film, film.tidy.title, Modifier.padding(bottom = Space.m).animateItem(null, Motion.settle(), null), part = seen[film.key]?.takeIf { it.begun }?.part ?: 0f,
        onHold = { go.hold(film) },
      ) { go.play(film) }
    }
    offer(settings)
  }
}

/** Posters from the internet, for who hasn't turned them on yet. Mira's own are there anyway. */
private fun LazyGridScope.offer(settings: Settings) {
  if (!settings.posters) across("posters") {
    OnItsCard(Modifier.padding(top = Space.s)) {
      Goes(tr("Show posters for films and shows"), tr("Looks up their names on TVmaze and Wikipedia"), Glyphs.Poster) { App.app.settings.change { it.copy(posters = true) } }
    }
  }
}

@Composable
private fun ShowPoster(show: Show, poster: com.mira.player.data.Poster?, seen: Map<String, Seen>, modifier: Modifier, go: Go) {
  val done = show.episodes.count { seen[it.key]?.done == true }
  PosterCard(poster, show.episodes.first(), show.title, modifier, episodes(show.episodes.size), done.toFloat() / show.episodes.size) { go.show(show.key) }
}

@Composable
private fun ShowsWall(shelves: Shelves, seen: Map<String, Seen>, state: LazyGridState, go: Go) = BoxWithConstraints {
  val settings = now()
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  Pictures(state, columnsOf(maxWidth - Space.xxl, Size.poster, least = 3)) {
    items(shelves.shows, { it.key }, contentType = { "poster" }) { show -> ShowPoster(show, known[Posters.keyOf(show)]?.takeIf { settings.posters }, seen, Modifier.padding(bottom = Space.l), go) }
    offer(settings)
  }
}

/** The menu of a folder: where its videos show up. */
@Composable
internal fun PlaceMenu(folder: Folder, open: Boolean, onClose: () -> Unit) {
  val key = Places.keyOf(folder.videos.first())
  val place = Places.of(folder.videos.first(), now().places)
  Menu(open, onClose) {
    listOf(Triple(Spot.MAIN, tr("On the main pages"), Glyphs.Home), Triple(Spot.PERSONAL, tr("Under “Personal”"), Glyphs.Personal), Triple(Spot.NOWHERE, tr("Don't show"), Glyphs.Hidden)).forEach { (one, text, icon) ->
      MenuRow(text, icon, one == place) {
        App.app.settings.change { it.copy(places = it.places + (key to one)) }
        onClose()
      }
    }
  }
}

@Composable
private fun Folders(shelves: Shelves, state: LazyGridState, go: Go) = BoxWithConstraints {
  val pcs by App.app.pcs.all.flow.collectAsStateWithLifecycle()
  val settings = now()
  val context = LocalContext.current
  val some = Library.mayReadSome(context)
  val all = rememberSeesAll()
  val hearts = if (shelves.main.hearts.isEmpty()) emptyList() else listOf(Folder(-1, tr("Favourites"), shelves.main.hearts))
  Pictures(state, columnsOf(maxWidth - Space.xxl, Size.cell)) {
    items(shelves.main.folders, { it.id }, contentType = { "folder" }) { folder ->
      FolderTile(folder.name, videos(folder.videos.size), folder.videos, Modifier.padding(bottom = Space.xl).animateItem(null, Motion.settle(), null), menu = { open, close -> PlaceMenu(folder, open, close) }) { go.folder(folder.id) }
    }
    if (shelves.main.folders.isEmpty()) across("none") { Note(tr("There are no folders for the main pages. You can pick some below.")) }
    if (shelves.main.gathered.isNotEmpty() || hearts.isNotEmpty()) across("collections") { Section(tr("Collections")) }
    items(hearts + shelves.main.gathered, { "one ${it.id} ${it.name}" }, contentType = { "folder" }) { one ->
      FolderTile(one.name, videos(one.videos.size), one.videos, Modifier.padding(bottom = Space.xl)) { if (one.id < 0) go.hearts() else go.collection(one.name) }
    }
    across("more") {
      Grouped {
        pcs.forEach { pc -> PlaceRow(pc.name, Glyphs.Computer) { go.pc(pc) } }
        Goes(tr("Videos on your PC"), tr("Over Wi-Fi, without copying them"), Glyphs.Wifi, onClick = go::pcs)
        Goes(tr("Choose folders"), chosen(shelves.folders, settings.places), Glyphs.Folder, onClick = go::places)
        Goes(tr("Clean up"), tr("Watched, duplicate and very large videos"), Glyphs.Clean, onClick = go::cleanUp)
        if (Bin.THERE) Goes(tr("Bin"), tr("What you deleted in the last 30 days"), Glyphs.Delete, onClick = go::bin)
        if (settings.tipFiles && !all && !some) {
          Goes(tr("Is a video missing?"), tr("Android keeps hidden folders and rare types from Mira until you allow it"), Glyphs.Info) { seeHidden(context) }
        }
        if (some) Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), Glyphs.Info, onClick = go.allow)
      }
    }
  }
}

/** How many folders show up where. */
private fun chosen(folders: List<Folder>, places: Map<String, Spot>): String {
  val hidden = folders.count { Places.of(it.videos.first(), places) == Spot.NOWHERE }
  return if (hidden == 0) tr("All of them show up somewhere") else trn(hidden, "1 folder isn't shown", "{0} folders aren't shown")
}

/** Every folder on the phone, sorted by where its videos show up. */
@Composable
internal fun PlacesPage(folders: List<Folder>, onBack: () -> Unit) {
  val settings = now()
  val context = LocalContext.current
  val sorted = folders.groupBy { Places.of(it.videos.first(), settings.places) }
  Rows(title = tr("Choose folders"), onBack = onBack) {
    whole("look") { LookAgain(folders) }
    whole("how") { Note(tr("Tap a folder to say where its videos show up. The files themselves stay where they are.")) }
    if (folders.isEmpty()) whole("none") { Middle { Instead(Glyphs.Folder, tr("There are no videos on this phone yet.")) } }
    listOf(Spot.MAIN to tr("On the main pages"), Spot.PERSONAL to tr("Under “Personal”"), Spot.NOWHERE to tr("Not shown")).forEach { (place, name) ->
      val some = sorted[place].orEmpty()
      if (some.isEmpty()) return@forEach
      whole("place $place") { Section(name, some.size) }
      items(some, { it.id }, contentType = { "folder" }) { folder ->
        var choosing by remember { mutableStateOf(false) }
        Row(
          Modifier.animateItem(null, Motion.settle(), null).fillMaxWidth().inRow { choosing = true }.padding(horizontal = Space.l, vertical = Space.s),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
        ) {
          Still(folder.videos.first(), Modifier.width(Size.thumbSmall).aspectRatio(16f / 9f), corner = Corner.small)
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs / 2)) {
            Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(videos(folder.videos.size) + ", " + Places.keyOf(folder.videos.first()), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Box {
            Icon(when (place) { Spot.MAIN -> Glyphs.Home; Spot.PERSONAL -> Glyphs.Personal; Spot.NOWHERE -> Glyphs.Hidden }, null, Modifier.size(Size.icon), tint = colours.muted)
            PlaceMenu(folder, choosing) { choosing = false }
          }
        }
      }
    }
    whole("lock") { Grouped(Modifier.padding(top = Space.l)) { LockPersonal(context, settings.lockPersonal) } }
  }
}

@Composable
internal fun HeartsPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, go: Go) = SomePage(tr("Favourites"), videos, seen, onBack, go) {
  Instead(Glyphs.Heart, tr("There are no favourites yet."), detail = tr("Open the options of a video and tap the heart."), action = tr("Go back"), onAction = onBack)
}

/** A few videos that belong together, under their name. */
@Composable
internal fun SomePage(
  title: String, videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, go: Go, end: @Composable () -> Unit = {},
  none: @Composable () -> Unit = { Instead(Glyphs.Folder, tr("This is empty now."), action = tr("Go back"), onAction = onBack) },
) = BoxWithConstraints {
  Pictures(rememberLazyGridState(), columnsOf(maxWidth - Space.xxl, Size.cell), title = title, onBack = onBack, end = end) {
    if (videos.isEmpty()) across("nothing") { Middle(none) }
    items(videos, { it.address }, contentType = { "card" }) { video -> VideoCard(video, seen[video.key], Modifier.padding(bottom = Space.l).animateItem(null, Motion.settle(), null), dayOf(video.added), { go.hold(video) }) { go.play(video, videos) } }
  }
}

/** Everything one has watched, the last one first. Only what is still on the phone, because nothing else could be opened. */
@Composable
internal fun HistoryPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, go: Go) {
  val days = remember(videos, seen) { videos.filter { (seen[it.key]?.at ?: 0) > 0 }.sortedByDescending { seen.getValue(it.key).at }.groupBy { dayOf(seen.getValue(it.key).at / 1000) } }
  Rows(title = tr("History"), onBack = onBack) {
    if (days.isEmpty()) whole("nothing") { Middle { Instead(Glyphs.History, tr("You haven't watched anything yet."), action = tr("Go back"), onAction = onBack) } }
    days.forEach { (day, some) ->
      whole("day $day") { Section(day) }
      items(some, { it.address }, contentType = { "row" }) { video -> VideoRow(video, seen[video.key], onHold = { go.hold(video) }) { go.play(video) } }
    }
  }
}

/** Like [VideoCard]. */
@Composable
internal fun CardBones(columns: Int, count: Int = 4) = Column(Modifier.padding(horizontal = Space.l).semantics { contentDescription = tr("Loading") }, verticalArrangement = Arrangement.spacedBy(Space.l)) {
  repeat(count) { n ->
    Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      repeat(columns) { k ->
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
          Bone(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
          BoneLine(if ((n + k) % 2 == 0) 0.7f else 0.5f)
        }
      }
    }
  }
}
