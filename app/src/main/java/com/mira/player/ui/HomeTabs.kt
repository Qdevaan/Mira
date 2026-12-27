package com.mira.player.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Folder
import com.mira.player.data.Library
import com.mira.player.data.Links
import com.mira.player.data.Pc
import com.mira.player.data.Places
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Spot
import com.mira.player.data.Video
import com.mira.player.loading.Updating
import com.mira.player.said
import com.mira.player.tr
import com.mira.player.trn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun now(): Settings {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  return settings
}

/** What goes on sideways under a name. The cards lean into the way they are pushed. */
private fun LazyGridScope.shelf(name: String, videos: List<Video>, seen: Map<String, Seen>, onOpen: (() -> Unit)? = null, onHold: (Video) -> Unit, onPlay: (Video) -> Unit) {
  if (videos.isEmpty()) return
  whole(name) {
    Column {
      Section(name, onOpen = onOpen)
      val state = rememberLazyListState()
      val lean = rememberLean(state)
      LazyRow(state = state, contentPadding = PaddingValues(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        items(videos, { it.address }) { video -> VideoCard(video, seen[video.key], Modifier.width(Size.card).leans(lean), onHold = { onHold(video) }) { onPlay(video) } }
      }
    }
  }
}

/** Things of the same size, side by side. Cut into rows beforehand, because with thousands of them that takes a moment. */
private fun <T> LazyGridScope.tiles(name: String, rows: List<List<T>>, columns: Int, key: (T) -> Any = { it.hashCode() }, content: @Composable (T, Modifier) -> Unit) =
  items(rows.size, { n -> "$name ${key(rows[n].first())}" }, { GridItemSpan(maxLineSpan) }) { n ->
    val some = rows[n]
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(bottom = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      some.forEach { content(it, Modifier.weight(1f)) }
      repeat(columns - some.size) { Spacer(Modifier.weight(1f)) }
    }
  }

private fun columns(room: Dp, each: Dp): Int = (room / each).toInt().coerceAtLeast(2)

/** How many films one can swipe through at the top of the first page. */
private const val HEROES = 5
private const val MOST = 12

/** The large pictures at the top: what one was watching, or else what is new. */
internal fun heroes(shelves: Shelves): List<Video> = shelves.goOn.take(HEROES).ifEmpty { shelves.fresh.take(HEROES) }

@Composable
internal fun WatchTab(
  shelves: Shelves, seen: Map<String, Seen>, front: Boolean, state: LazyGridState, films: PagerState, onLink: () -> Unit, onHearts: () -> Unit, onPersonal: () -> Unit, onAllow: () -> Unit, onShow: (String) -> Unit, onShows: () -> Unit,
  onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit,
) = BoxWithConstraints {
  val updating by App.app.updating.state.collectAsStateWithLifecycle()
  val some = Library.mayReadSome(LocalContext.current)
  val heroes = remember(shelves) { heroes(shelves) }
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  val settings = now()
  val columns = columns(maxWidth, Size.thumb + Size.play)
  val fresh = remember(shelves, columns) { shelves.fresh.filter { new -> shelves.goOn.isNotEmpty() || new !in heroes }.chunked(columns) }
  // The show one is in the middle of, or the first there is
  val show = remember(shelves, seen) { shelves.shows.maxByOrNull { show -> show.episodes.maxOf { seen[it.key]?.at ?: 0 } } }
  fun play(video: Video) = onPlay(video, shelves.queueOf(video))

  Rows(state, top = if (heroes.isEmpty()) null else Dp.Hairline) {
    if (heroes.isNotEmpty()) whole("hero") { Heroes(heroes, seen, films, maxWidth, onHold, ::play) } else whole("title") {
      // Where the names of the other pages are
      Box(Modifier.padding(start = Space.xl, end = Space.xl, top = Space.m, bottom = Space.s).height(Size.play), contentAlignment = Alignment.CenterStart) {
        Text(tr("Watch"), Modifier.semantics { heading() }, style = Type.display.atMost(1.3f))
      }
    }
    if (updating is Updating.State.Ready || updating is Updating.State.Getting) whole("update") { UpdateRow() }
    if (some) whole("some") { OnItsCard(Modifier.padding(top = Space.m)) { Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), Glyphs.Info, onClick = onAllow) } }
    if (shelves.main.empty) {
      whole("empty") {
        Middle {
          // Nothing for this page, but there is something
          if (shelves.personal.all.isNotEmpty()) {
            Instead(Glyphs.Personal, tr("All your videos are under “Personal”."), detail = tr("Videos from the camera and from messengers don't show up on this page."), action = tr("Show them"), onAction = onPersonal)
          } else {
            Instead(Glyphs.Videos, tr("There are no videos on this phone yet."), action = tr("Play a link"), onAction = onLink)
          }
        }
      }
    }
    shelf(tr("Continue watching"), shelves.goOn.drop(HEROES), seen, null, onHold, ::play)
    if (show != null) whole("show") {
      Column {
        Section(tr("Shows"), onOpen = onShows.takeIf { shelves.shows.size > 1 })
        ShowCard(show, known[Posters.keyOf(show)]?.takeIf { settings.posters && it.file != null }, seen, Modifier.padding(horizontal = Space.l), { onShow(show.key) }) { onPlay(it, show.episodes) }
      }
    }
    shelf(tr("Favourites"), shelves.main.hearts.take(MOST), seen, onHearts, onHold, ::play)
    shelf(tr("Watch later"), shelves.wanted, seen, null, onHold, ::play)
    if (fresh.isNotEmpty()) whole("fresh") { Section(tr("Recently added")) }
    tiles("fresh", fresh, columns, { it.address }) { video, modifier -> VideoCard(video, seen[video.key], modifier, onHold = { onHold(video) }) { play(video) } }
  }
  // Once the picture has gone, nothing shows through under the clock
  if (heroes.isNotEmpty()) {
    val ground = colours.background
    val away by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    val there by animateFloatAsState(if (away) 1f else 0f, tween(Motion.QUICK), label = "clock")
    Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).drawBehind { drawRect(ground, alpha = there) })
    // The page stays there while one is on the next one
    LaunchedEffect(away, front) { Film.covered.value = front && !away }
    DisposableEffect(Unit) { onDispose { Film.covered.value = false } }
  }
}

/** One film fills the upper half of the screen, and the whole app takes on its colours. The next one is a swipe away. */
@Composable
private fun Heroes(films: List<Video>, seen: Map<String, Seen>, state: PagerState, room: Dp, onHold: (Video) -> Unit, onPlay: (Video) -> Unit) {
  val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
  val wide = room >= Size.wide
  val now = films.getOrElse(state.currentPage) { films.first() }
  val settled = films.getOrElse(state.settledPage) { films.first() }
  LaunchedEffect(settled) { Film.shown.value = settled }
  val picture: @Composable (Modifier) -> Unit = { modifier ->
    HorizontalPager(state, modifier, key = { films.getOrNull(it)?.address ?: it }) { n ->
      films.getOrNull(n)?.let { film ->
        Box(Modifier.fillMaxSize().clip(if (wide) Radius.control else Radius.hero).combinedClickable(onClickLabel = tr("Play"), onLongClickLabel = tr("Options"), onLongClick = { onHold(film) }) { onPlay(film) }.semantics { contentDescription = film.title }) {
          Thumb(film, Modifier.fillMaxSize(), large = true)
        }
      }
    }
  }
  if (wide) {
    Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
      picture(Modifier.weight(1.2f).height(minOf(room * 0.32f, screen * 0.7f)))
      Column(Modifier.weight(1f)) {
        HeroWords(films, now, seen, onHold, onPlay)
        Dots(films, state, Modifier.padding(top = Space.m).align(Alignment.CenterHorizontally))
      }
    }
    return
  }
  Column {
    picture(Modifier.fillMaxWidth().height(minOf(screen * 0.56f, room * 1.18f).coerceAtLeast(minOf(Size.hero, screen * 0.6f))))
    Dots(films, state, Modifier.align(Alignment.CenterHorizontally))
    HeroWords(films, now, seen, onHold, onPlay, Modifier.padding(horizontal = Space.xl))
  }
}

@Composable
private fun HeroWords(films: List<Video>, now: Video, seen: Map<String, Seen>, onHold: (Video) -> Unit, onPlay: (Video) -> Unit, modifier: Modifier = Modifier) {
  fun nameOf(film: Video) = film.tidy.let { if (it.isEpisode && it.title.isNotEmpty()) it.title else film.title }
  val live = playing()?.address == now.address
  val known = seen[now.key]
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val measurer = rememberTextMeasurer()
    val style = Type.display.atMost(1.3f)
    val density = LocalDensity.current
    // As many lines for all of them as the longest name needs, so that nothing moves while one swipes
    val lines = remember(films, style, density, constraints.maxWidth) { films.maxOf { measurer.measure(nameOf(it), style, maxLines = 2, constraints = Constraints(maxWidth = constraints.maxWidth)).lineCount } }
    Column {
      AnimatedContent(now, transitionSpec = { fadeIn(tween(Motion.NORMAL)) togetherWith fadeOut(tween(Motion.QUICK)) }, contentKey = { it.address }, label = "film") { film ->
        Column(Modifier.fillMaxWidth()) {
          Text(nameOf(film), Modifier.semantics { heading() }, style = style, minLines = lines, maxLines = lines, overflow = TextOverflow.Ellipsis)
          val tidy = film.tidy
          Text(if (tidy.isEpisode && tidy.title.isNotEmpty()) tidy.number else film.folder.ifEmpty { tr("From the internet") }, Modifier.padding(top = Space.xs), style = Type.label, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        val rest = if (live) tr("Playing") else if (known?.begun == true) left(known.durationMs - known.positionMs) else now.durationMs.takeIf { it > 0 }?.let(::clock).orEmpty()
        GoOn(if (known?.begun == true) tr("Continue") else tr("Play"), rest, if (known?.begun == true) known.part else 0f, Modifier.weight(1f)) { onPlay(now) }
        Round(Glyphs.Options, tr("Options"), size = Size.door) { onHold(now) }
      }
    }
  }
}

/** Which of them it is. A tap goes there. */
@Composable
private fun Dots(films: List<Video>, state: PagerState, modifier: Modifier = Modifier) {
  // The place stays, so that nothing moves once there are two
  if (films.size < 2) return Spacer(modifier.height(Space.l))
  Row(modifier.height(Space.xxl).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    films.indices.forEach { n ->
      val on = n == state.targetPage
      val wide by animateDpAsState(if (on) Size.dotNow else Size.dot, Motion.settle(), label = "dot")
      Box(Modifier.size(wide, Size.dot).background(if (on) colours.accent else colours.high, Radius.play))
    }
  }
}

/** What one can look at under “Videos”. Only those there are. */
internal enum class Way(private val english: String) {
  ALL(said("All")), FILMS(said("Films")), SHOWS(said("Shows")), FOLDERS(said("Folders"));

  val text: String get() = tr(english)
}

internal fun waysOf(shelves: Shelves): List<Way> = Way.entries.filter { it != Way.FILMS || shelves.films.isNotEmpty() }.filter { it != Way.SHOWS || shelves.shows.isNotEmpty() }

/** Everything that isn't personal, in up to four ways. One goes from one to the next with a tap or a swipe. */
@Composable
internal fun VideosTab(shelves: Shelves, kinds: PagerState, seen: Map<String, Seen>, onShow: (String) -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit, folders: @Composable () -> Unit) {
  val all = waysOf(shelves)
  val scope = rememberCoroutineScope()
  Column(Modifier.fillMaxSize()) {
    OneOf(all.map { it to it.text }, all.getOrElse(kinds.targetPage) { Way.ALL }, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(bottom = Space.s)) { one -> scope.launch { kinds.animateScrollToPage(all.indexOf(one)) } }
    HorizontalPager(kinds, Modifier.weight(1f), key = { all.getOrNull(it) ?: it }) { n ->
      when (all.getOrNull(n)) {
        Way.FILMS -> Films(shelves, onHold, onPlay)
        Way.SHOWS -> ShowsList(shelves, seen, onShow, onPlay)
        Way.FOLDERS -> folders()
        else -> AllVideos(shelves, seen, onHold, onPlay)
      }
    }
  }
}

@Composable
private fun AllVideos(shelves: Shelves, seen: Map<String, Seen>, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) = BoxWithConstraints {
  val settings = now()
  val columns = columns(maxWidth, Size.thumb + Size.play)
  // With thousands of them, sorting takes a moment
  val rows by produceState<List<List<Video>>?>(null, shelves, settings.sortBy, columns) { value = withContext(Dispatchers.Default) { Library.sorted(shelves.main.all, settings.sortBy).chunked(columns) } }
  val some = rows
  if (some == null) return@BoxWithConstraints Column { RowBones(4) }
  Rows(says = { n -> some.getOrNull((n - 1).coerceAtLeast(0))?.firstOrNull()?.let { placeOf(it, settings.sortBy) } }) {
    if (some.isEmpty()) whole("none") { Middle { Instead(Glyphs.Videos, tr("There are no videos on this phone yet.")) } } else whole("sort") { SortRow(shelves.main.all.size) }
    tiles("video", some, columns, { it.address }) { video, modifier -> VideoCard(video, seen[video.key], modifier, onHold = { onHold(video) }) { onPlay(video, shelves.queueOf(video)) } }
  }
}

/** How many there are, and in which order. */
@Composable
private fun SortRow(count: Int) {
  val settings = now()
  var choosing by remember { mutableStateOf(false) }
  Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = Space.m), verticalAlignment = Alignment.CenterVertically) {
    Text(videos(count), Modifier.weight(1f), style = Type.label, color = colours.muted)
    Box {
      Row(
        Modifier.clip(Radius.play).clickable(role = Role.Button, onClickLabel = tr("Sort")) { choosing = true }.heightIn(min = Size.touch).padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
      ) {
        Text(SORTS.first { it.first == settings.sortBy }.second, style = Type.label.strong)
        Icon(Glyphs.Sort, tr("Sort"), Modifier.size(Size.icon))
      }
      Menu(choosing, { choosing = false }) {
        SORTS.forEach { (by, text) ->
          MenuRow(text, chosen = by == settings.sortBy) {
            App.app.settings.change { it.copy(sortBy = by) }
            choosing = false
          }
        }
      }
    }
  }
}

@Composable
private fun Films(shelves: Shelves, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) = BoxWithConstraints {
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  val columns = columns(maxWidth, Size.poster)
  val rows = remember(shelves, columns) { shelves.films.chunked(columns) }
  Rows {
    offer()
    tiles("film", rows, columns, { it.address }) { film, modifier ->
      val about = listOfNotNull(film.tidy.year, clock(film.durationMs)).joinToString(", ")
      PosterCard(known[Posters.keyOf(film)], film, film.tidy.title, about, modifier, { onHold(film) }) { onPlay(film, listOf(film)) }
    }
  }
}

/** Posters, for who hasn't turned them on yet. */
private fun LazyGridScope.offer() = whole("posters") {
  val settings = now()
  if (!settings.posters) {
    OnItsCard(Modifier.padding(bottom = Space.s)) {
      Goes(tr("Show posters for films and shows"), tr("Looks up their names on TVmaze and Wikipedia"), Glyphs.Poster, Hue.VIOLET) { App.app.settings.change { it.copy(posters = true) } }
    }
  }
}

@Composable
private fun ShowsList(shelves: Shelves, seen: Map<String, Seen>, onShow: (String) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val settings = now()
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  Rows {
    offer()
    items(shelves.shows, { it.key }) { show ->
      ShowCard(show, known[Posters.keyOf(show)]?.takeIf { settings.posters && it.file != null }, seen, Modifier.padding(start = Space.l, end = Space.l, bottom = Space.m), { onShow(show.key) }) { onPlay(it, show.episodes) }
    }
  }
}

/** The menu of a folder: where its videos show up. */
@Composable
internal fun PlaceMenu(folder: Folder, open: Boolean, onClose: () -> Unit) {
  val key = Places.keyOf(folder.videos.first())
  val place = Places.of(key, now().places)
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
internal fun FoldersTab(
  shelves: Shelves, onFolder: (Long) -> Unit, onCollection: (String) -> Unit, onHearts: () -> Unit, onPc: (Pc) -> Unit, onPcs: () -> Unit, onCleanUp: () -> Unit, onPlaces: () -> Unit, onAllow: () -> Unit,
) = BoxWithConstraints {
  val pcs by App.app.pcs.all.flow.collectAsStateWithLifecycle()
  val settings = now()
  val context = LocalContext.current
  val columns = columns(maxWidth, Size.thumb + Size.play)
  val some = Library.mayReadSome(context)
  val hearts = if (shelves.main.hearts.isEmpty()) emptyList() else listOf(Folder(-1, tr("Favourites"), shelves.main.hearts))
  Rows {
    tiles("folder", shelves.main.folders.chunked(columns), columns, { it.id }) { folder, modifier ->
      FolderTile(folder.name, videos(folder.videos.size), folder.videos, modifier, menu = { open, close -> PlaceMenu(folder, open, close) }) { onFolder(folder.id) }
    }
    if (shelves.main.folders.isEmpty()) whole("none") { Note(tr("There are no folders for the main pages. You can pick some below.")) }
    if (shelves.main.gathered.isNotEmpty() || shelves.main.hearts.isNotEmpty()) whole("collections") { Section(tr("Collections")) }
    tiles("collection", (hearts + shelves.main.gathered).chunked(columns), columns, { it.name }) { one, modifier ->
      FolderTile(one.name, videos(one.videos.size), one.videos, modifier) { if (one.id < 0) onHearts() else onCollection(one.name) }
    }
    if (pcs.isNotEmpty()) whole("pcs") { Section(tr("On your PC")) }
    items(pcs, { it.id }) { pc -> PlaceRow(pc.name, Glyphs.Computer) { onPc(pc) } }
    whole("more") {
      Grouped(Modifier.padding(top = Space.m)) {
        Goes(tr("Choose folders"), chosen(shelves.folders, settings.places), Glyphs.Folder, Hue.TEAL, onPlaces)
        Goes(tr("Videos on your PC"), tr("Over Wi-Fi, without copying them"), Glyphs.Computer, Hue.BLUE, onPcs)
        Goes(tr("Clean up"), tr("Watched, duplicate and very large videos"), Glyphs.Clean, Hue.ORANGE, onCleanUp)
        if (Build.VERSION.SDK_INT >= 30 && settings.tipFiles && !Library.mayReadAllFiles() && !some) {
          Goes(tr("Is a video missing?"), tr("Android hides some types, such as VOB and RMVB, until you allow it"), Glyphs.Info) { runCatching { context.startActivity(allFilesPage(context.packageName)) } }
        }
        if (some) Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), Glyphs.Info, onClick = onAllow)
      }
    }
  }
}

/** How many folders show up where. */
private fun chosen(folders: List<Folder>, places: Map<String, Spot>): String {
  val hidden = folders.count { Places.of(Places.keyOf(it.videos.first()), places) == Spot.NOWHERE }
  return if (hidden == 0) tr("All of them show up somewhere") else trn(hidden, "1 folder isn't shown", "{0} folders aren't shown")
}

@Composable
internal fun PersonalTab(
  side: Side, seen: Map<String, Seen>, shut: Boolean, settled: Boolean, onFolder: (Long) -> Unit, onCollection: (String) -> Unit, onPrivate: () -> Unit, onPlaces: () -> Unit, onHold: (Video) -> Unit,
  onPlay: (Video, List<Video>) -> Unit,
) {
  if (shut) {
    // Not already asked for while one only swipes past
    if (settled) Locked(tr("Personal"), PaddingValues(), null) { App.app.unlocked.value = true } else Box(Modifier.fillMaxSize())
    return
  }
  BoxWithConstraints {
    val settings = now()
    val context = LocalContext.current
    val columns = columns(maxWidth, Size.thumb + Size.play)
    val folders = remember(side, columns) { side.folders.sortedByDescending { it.videos.maxOf(Video::added) }.chunked(columns) }
    fun play(video: Video) = onPlay(video, listOf(video))
    Rows {
      whole("lock") {
        Grouped(Modifier.padding(bottom = Space.m)) {
          OnOff(tr("Lock “Personal”"), tr("These never show up on “Watch” or “Videos”."), settings.lockPersonal, Glyphs.Lock) { on ->
            if (!on || mayLock(context)) {
              App.app.unlocked.value = true
              App.app.settings.change { it.copy(lockPersonal = on) }
            }
          }
        }
      }
      if (side.folders.isEmpty()) {
        whole("empty") { Instead(Glyphs.Personal, tr("There is nothing personal here."), detail = tr("Videos from the camera and from messengers show up here, and any folder you choose."), action = tr("Choose folders"), onAction = onPlaces) }
      }
      tiles("folder", folders, columns, { it.id }) { folder, modifier ->
        val (icon, hue) = signOf(Places.keyOf(folder.videos.first()))
        Square(folder.name, videos(folder.videos.size), icon, hue, modifier, { open, close -> PlaceMenu(folder, open, close) }) { onFolder(folder.id) }
      }
      shelf(tr("Continue watching"), side.goOn, seen, null, onHold, ::play)
      shelf(tr("Favourites"), side.hearts, seen, null, onHold, ::play)
      shelf(tr("Watch later"), side.wanted, seen, null, onHold, ::play)
      if (side.gathered.isNotEmpty()) whole("collections") { Section(tr("Collections")) }
      tiles("collection", side.gathered.chunked(columns), columns, { it.name }) { one, modifier -> FolderTile(one.name, videos(one.videos.size), one.videos, modifier) { onCollection(one.name) } }
      whole("more") {
        Grouped(Modifier.padding(top = Space.m)) {
          Goes(tr("Private videos"), tr("Behind your fingerprint"), Glyphs.Finger, Hue.RED, onPrivate)
          if (side.folders.isNotEmpty()) Goes(tr("Choose folders"), tr("What belongs here, and what doesn't"), Glyphs.Folder, Hue.TEAL, onPlaces)
        }
      }
    }
  }
}

@Composable
internal fun Found(
  videos: List<Video>, elsewhere: List<Video>, shelves: Shelves, seen: Map<String, Seen>, asked: String, onClear: () -> Unit, onLink: (String) -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit, onElsewhere: () -> Unit,
) {
  val address = Links.find(asked)
  val found = remember(videos, asked) { if (address != null) emptyList() else Library.search(videos, asked) }
  val more = remember(elsewhere, asked) { if (address != null) 0 else Library.search(elsewhere, asked).size }
  Rows {
    // An address instead of a name
    if (address != null) {
      whole("link") { Solid(tr("Play this link"), Modifier.fillMaxWidth().padding(Space.l), Glyphs.Play, plays = true) { onLink(address) } }
    } else if (found.isEmpty() && more == 0) {
      whole("nothing") { Middle { Instead(Glyphs.Search, tr("Nothing found for “{0}”.", asked.trim()), action = tr("Clear the search"), onAction = onClear) } }
    }
    items(found, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, shelves.queueOf(it)) } }
    // Only how many. What they are called stays on their own page
    if (more > 0) whole("elsewhere") { OnItsCard(Modifier.padding(top = Space.m)) { Goes(trn(more, "1 more under “Personal”", "{0} more under “Personal”"), icon = Glyphs.Personal, onClick = onElsewhere) } }
  }
}

/** Every folder on the phone, sorted by where its videos show up. */
@Composable
internal fun PlacesPage(folders: List<Folder>, onBack: () -> Unit) {
  val settings = now()
  val context = LocalContext.current
  val sorted = folders.groupBy { Places.of(Places.keyOf(it.videos.first()), settings.places) }
  Rows {
    whole("title") { PageTitle(tr("Choose folders"), onBack) }
    whole("how") { Note(tr("Tap a folder to say where its videos show up. The files themselves stay where they are.")) }
    if (folders.isEmpty()) whole("none") { Middle { Instead(Glyphs.Folder, tr("There are no videos on this phone yet.")) } }
    listOf(Spot.MAIN to tr("On the main pages"), Spot.PERSONAL to tr("Under “Personal”"), Spot.NOWHERE to tr("Not shown")).forEach { (place, name) ->
      val some = sorted[place].orEmpty()
      if (some.isEmpty()) return@forEach
      whole("place $place") { Section(name, some.size) }
      items(some, { it.id }) { folder ->
        var choosing by remember { mutableStateOf(false) }
        Row(
          Modifier.fillMaxWidth().clickable(role = Role.Button) { choosing = true }.heightIn(min = Size.touch).padding(start = Space.l, end = Space.l, top = Space.s, bottom = Space.s),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
          Thumb(folder.videos.first(), Modifier.width(Size.thumbSmall).aspectRatio(16f / 10f).clip(Radius.small))
          Column(Modifier.weight(1f)) {
            Text(folder.name, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(videos(folder.videos.size) + ", " + Places.keyOf(folder.videos.first()), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Box {
            Icon(when (place) { Spot.MAIN -> Glyphs.Home; Spot.PERSONAL -> Glyphs.Personal; Spot.NOWHERE -> Glyphs.Hidden }, null, Modifier.size(Size.icon), tint = colours.muted)
            PlaceMenu(folder, choosing) { choosing = false }
          }
        }
      }
    }
    whole("lock") {
      Grouped(Modifier.padding(top = Space.l)) {
        LockPersonal(context, settings.lockPersonal)
      }
    }
  }
}

@Composable
internal fun HeartsPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  Rows {
    whole("title") { PageTitle(tr("Favourites"), onBack) }
    if (videos.isEmpty()) whole("nothing") { Middle { Instead(Glyphs.Heart, tr("There are no favourites yet."), detail = tr("Open the options of a video and tap the heart."), action = tr("Go back"), onAction = onBack) } }
    items(videos, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, videos) } }
  }
}
