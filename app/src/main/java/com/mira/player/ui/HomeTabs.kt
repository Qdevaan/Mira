package com.mira.player.ui

import androidx.compose.foundation.layout.wrapContentWidth
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.data.Folder
import com.mira.player.data.Library
import com.mira.player.data.Links
import com.mira.player.data.Pc
import com.mira.player.data.Spot
import com.mira.player.data.Places
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Video
import com.mira.player.loading.Updating
import com.mira.player.tr
import com.mira.player.trn

@Composable
private fun now(): Settings {
  val settings by App.app.settings.flow.collectAsState()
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
        items(videos, { it.address }) { video -> VideoCard(video, seen[video.key], Modifier.leans(lean), onHold = { onHold(video) }) { onPlay(video) } }
      }
    }
  }
}

/** Things of the same size, as many side by side as fit. */
private fun <T> LazyGridScope.tiles(name: String, all: List<T>, columns: Int, content: @Composable (T, Modifier) -> Unit) = all.chunked(columns).forEachIndexed { n, some ->
  whole("$name $n") {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(bottom = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
      some.forEach { content(it, Modifier.weight(1f)) }
      repeat(columns - some.size) { Spacer(Modifier.weight(1f)) }
    }
  }
}

private fun columns(room: Dp, each: Dp): Int = (room / each).toInt().coerceAtLeast(2)

@Composable
internal fun WatchTab(
  shelves: Shelves, seen: Map<String, Seen>, state: LazyGridState, onLink: () -> Unit, onHearts: () -> Unit, onPersonal: () -> Unit, onAllow: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit,
) = BoxWithConstraints {
  val updating by App.app.updating.state.collectAsState()
  val some = Library.mayReadSome(LocalContext.current)
  val hero = shelves.goOn.firstOrNull()
  val wide = maxWidth >= Size.wide
  val target = maxWidth / Size.mosaic
  val rows = remember(shelves.fresh, target) { mosaic(shelves.fresh, target) }
  fun play(video: Video) = onPlay(video, shelves.queueOf(video))

  Rows(state) {
    if (hero != null) whole("hero") { Hero(hero, seen[hero.key], wide, { onHold(hero) }) { play(hero) } }
    if (updating is Updating.State.Ready || updating is Updating.State.Getting) whole("update") { UpdateRow() }
    if (some) whole("some") { Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), onClick = onAllow) }
    if (shelves.main.empty) {
      whole("empty") {
        Middle {
          // Nothing for this page, but there is something
          if (shelves.personal.all.isNotEmpty()) {
            Instead(Glyphs.Person, tr("All your videos are under “Personal”."), detail = tr("Videos from the camera and from messengers don't show up on this page."), action = tr("Show them"), onAction = onPersonal)
          } else {
            Instead(Glyphs.Videos, tr("There are no videos on this phone yet."), action = tr("Play a link"), onAction = onLink)
          }
        }
      }
    }
    shelf(tr("Continue watching"), shelves.goOn.drop(1), seen, null, onHold, ::play)
    shelf(tr("Favourites"), shelves.main.hearts.take(MOST), seen, onHearts, onHold, ::play)
    shelf(tr("Watch later"), shelves.wanted, seen, null, onHold, ::play)
    if (rows.isNotEmpty()) whole("fresh") { Section(tr("Recently added")) }
    itemsIndexed(rows, { _, row -> row.first().address }, { _, _ -> androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { n, row ->
      MosaicRow(row, widthOf(rows, n, target), seen, named = true, onHold, ::play)
    }
  }
}

private const val MOST = 12

@Composable
internal fun ShowsTab(shelves: Shelves, seen: Map<String, Seen>, onShow: (String) -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) = BoxWithConstraints {
  val settings = now()
  val known by App.app.posters.all.collectAsState()
  val columns = columns(maxWidth, Size.poster)
  Rows {
    items(shelves.shows, { it.key }) { show ->
      ShowStrip(show, known[Posters.keyOf(show)]?.takeIf { settings.posters && it.file != null }, seen, { onShow(show.key) }, onHold) { onPlay(it, show.episodes) }
    }
    if (shelves.films.isNotEmpty()) whole("films") { Section(tr("Films"), shelves.films.size) }
    tiles("film", shelves.films, columns) { film, modifier ->
      val about = listOfNotNull(film.tidy.year, clock(film.durationMs)).joinToString(", ")
      PosterCard(known[Posters.keyOf(film)], film, film.tidy.title, about, modifier, { onHold(film) }) { onPlay(film, listOf(film)) }
    }
    if (!settings.posters) whole("posters") { Quiet(tr("Show posters for films and shows"), Modifier.wrapContentWidth(Alignment.Start).padding(vertical = Space.l)) { App.app.settings.change { it.copy(posters = true) } } }
  }
}

/** The menu of a folder: where its videos show up. */
@Composable
internal fun PlaceMenu(folder: Folder, open: Boolean, onClose: () -> Unit) {
  val key = Places.keyOf(folder.videos.first())
  val place = Places.of(key, now().places)
  Menu(open, onClose) {
    listOf(Triple(Spot.MAIN, tr("On the main pages"), Glyphs.Home), Triple(Spot.PERSONAL, tr("Under “Personal”"), Glyphs.Person), Triple(Spot.NOWHERE, tr("Don't show"), Glyphs.Hidden)).forEach { (one, text, icon) ->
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
  val pcs by App.app.pcs.all.flow.collectAsState()
  val settings = now()
  val context = LocalContext.current
  val columns = columns(maxWidth, Size.thumb + Size.play)
  val some = Library.mayReadSome(context)
  Rows {
    tiles("folder", shelves.main.folders, columns) { folder, modifier ->
      FolderTile(folder.name, videos(folder.videos.size), folder.videos, modifier, menu = { open, close -> PlaceMenu(folder, open, close) }) { onFolder(folder.id) }
    }
    if (shelves.main.folders.isEmpty()) whole("none") { Note(tr("There are no folders for the main pages. You can pick some below.")) }
    if (shelves.main.gathered.isNotEmpty() || shelves.main.hearts.isNotEmpty()) whole("collections") { Section(tr("Collections")) }
    val hearts = if (shelves.main.hearts.isEmpty()) emptyList() else listOf(Folder(-1, tr("Favourites"), shelves.main.hearts))
    tiles("collection", hearts + shelves.main.gathered, columns) { one, modifier ->
      FolderTile(one.name, videos(one.videos.size), one.videos, modifier) { if (one.id < 0) onHearts() else onCollection(one.name) }
    }
    if (pcs.isNotEmpty()) whole("pcs") { Section(tr("On your PC")) }
    items(pcs, { it.id }) { pc -> PlaceRow(pc.name, Glyphs.Computer) { onPc(pc) } }
    whole("more") {
      Column(Modifier.padding(top = Space.l)) {
        Goes(tr("Choose folders"), chosen(shelves.folders, settings.places), Glyphs.Folder, onPlaces)
        Goes(tr("Videos on your PC"), tr("Over Wi-Fi, without copying them"), Glyphs.Computer, onPcs)
        Goes(tr("Clean up"), tr("Watched, duplicate and very large videos"), Glyphs.Delete, onCleanUp)
        if (Build.VERSION.SDK_INT >= 30 && settings.tipFiles && !Library.mayReadAllFiles() && !some) {
          Row(Modifier.padding(end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
              Goes(tr("Is a video missing?"), tr("Android hides some types, such as VOB and RMVB, until you allow it"), Glyphs.Info) { runCatching { context.startActivity(allFilesPage(context.packageName)) } }
            }
            Tap(Glyphs.Close, tr("Don't show this again"), tint = colours.muted) { App.app.settings.change { it.copy(tipFiles = false) } }
          }
        }
        if (some) Goes(tr("Mira only sees the videos you selected"), tr("Tap to select more, or to allow all"), Glyphs.Info, onAllow)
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
    val target = maxWidth / Size.mosaic
    // A wall for each folder, but only the first rows of it
    val walls = remember(side, target) { side.folders.sortedByDescending { it.videos.maxOf(Video::added) }.map { it to mosaic(it.videos.sortedByDescending(Video::added).take(MOST), target).take(3) } }
    fun play(video: Video) = onPlay(video, listOf(video))
    Rows {
      if (settings.tipPersonal && side.folders.isNotEmpty()) {
        whole("tip") {
          Row(Modifier.padding(end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Note(tr("Videos from the camera and from messengers are kept here, away from the main pages."), Modifier.weight(1f))
            Tap(Glyphs.Close, tr("Don't show this again"), tint = colours.muted) { App.app.settings.change { it.copy(tipPersonal = false) } }
          }
        }
      }
      if (side.folders.isEmpty()) {
        whole("empty") { Middle { Instead(Glyphs.Person, tr("There is nothing personal here."), detail = tr("Videos from the camera and from messengers show up here, and any folder you choose."), action = tr("Choose folders"), onAction = onPlaces) } }
      }
      shelf(tr("Continue watching"), side.goOn, seen, null, onHold, ::play)
      shelf(tr("Favourites"), side.hearts, seen, null, onHold, ::play)
      shelf(tr("Watch later"), side.wanted, seen, null, onHold, ::play)
      walls.forEach { (folder, rows) ->
        whole("folder ${folder.id}") { Section(folder.name, folder.videos.size) { onFolder(folder.id) } }
        rows.forEachIndexed { n, row -> whole(row.first().address) { MosaicRow(row, widthOf(rows, n, target), seen, named = false, onHold) { onPlay(it, folder.videos) } } }
      }
      if (side.gathered.isNotEmpty()) whole("collections") { Section(tr("Collections")) }
      tiles("collection", side.gathered, columns(maxWidth, Size.thumb + Size.play)) { one, modifier -> FolderTile(one.name, videos(one.videos.size), one.videos, modifier) { onCollection(one.name) } }
      whole("more") {
        Column(Modifier.padding(top = Space.l)) {
          Goes(tr("Private videos"), tr("Behind your fingerprint"), Glyphs.Lock, onPrivate)
          if (side.folders.isNotEmpty()) Goes(tr("Choose folders"), tr("What belongs here, and what doesn't"), Glyphs.Folder, onPlaces)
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
    if (more > 0) whole("elsewhere") { Goes(trn(more, "1 more under “Personal”", "{0} more under “Personal”"), icon = Glyphs.Person, onClick = onElsewhere) }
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
          Thumb(folder.videos.first(), Modifier.width(Size.thumbSmall).aspectRatio(16f / 9f).clip(Radius.art))
          Column(Modifier.weight(1f)) {
            Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(videos(folder.videos.size) + ", " + Places.keyOf(folder.videos.first()), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Box {
            Icon(when (place) { Spot.MAIN -> Glyphs.Home; Spot.PERSONAL -> Glyphs.Person; Spot.NOWHERE -> Glyphs.Hidden }, null, Modifier.size(Size.icon), tint = colours.muted)
            PlaceMenu(folder, choosing) { choosing = false }
          }
        }
      }
    }
    whole("lock") {
      Column {
        Spacer(Modifier.height(Space.l))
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
