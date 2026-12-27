package com.mira.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.Folder
import com.mira.player.data.Library
import com.mira.player.data.Pc
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.SortBy
import com.mira.player.data.Vault
import com.mira.player.data.Video
import com.mira.player.player.PlayerActivity
import kotlinx.coroutines.delay

private val LINK = Regex("""(https?|rtsp|rtmp|ftp)://\S+""", RegexOption.IGNORE_CASE)

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val PRIVATE = "private"
private const val CLEAN_UP = "clean up"
private const val FOLDER = "folder:"
private const val SHOW = "show:"
private const val COLLECTION = "collection:"
private const val PCS = "pcs"

/** With the PC, a line, and the folder on it. */
private const val PC = "pc:"

private fun before(page: String): String = when {
  page == PRIVATE || page == CLEAN_UP || page == PCS -> SETTINGS
  page.startsWith(PC) && !page.endsWith("|") -> page.substringBefore('|') + "|" + page.substringAfter('|').substringBeforeLast('/', "")
  else -> HOME
}

/** The folders and shows of one page are asked for by name, so the page survives when Android makes the screen anew. */
@Composable
fun Home(allowed: Boolean, onAllow: () -> Unit) {
  val context = LocalContext.current
  val library = App.app.library
  val all by library.videos.collectAsState()
  val seen by App.app.seen.flow.collectAsState()
  var page by rememberSaveable { mutableStateOf(HOME) }
  var asked by rememberSaveable { mutableStateOf("") }
  var held by remember { mutableStateOf<Video?>(null) }

  fun play(video: Video, queue: List<Video>, fromStart: Boolean = false) {
    App.app.player.play(video, queue, fromStart)
    context.startActivity(Intent(context, PlayerActivity::class.java))
  }

  BackHandler(page != HOME || asked.isNotEmpty()) { if (page != HOME) page = before(page) else asked = "" }

  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val videos = all
    when {
      !allowed -> Ask(onAllow)
      videos == null -> Unit
      else -> AnimatedContent(page, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { where ->
        when {
          where == SETTINGS -> SettingsPage({ page = HOME }, { page = PCS }, { page = PRIVATE }, { page = CLEAN_UP })
          where == CLEAN_UP -> CleanUpPage(videos, seen, spacing()) { page = SETTINGS }
          where == PRIVATE -> PrivatePage(seen, { page = SETTINGS }, { held = it }, ::play)
          where == PCS -> PcsPage(spacing(), { page = SETTINGS }) { page = "$PC${it.id}|" }
          where.startsWith(PC) -> {
            val pcs by App.app.pcs.all.flow.collectAsState()
            val pc = pcs.firstOrNull { it.id == where.removePrefix(PC).substringBefore('|') }
            if (pc != null) PcPage(pc, where.substringAfter('|'), seen, { page = before(where) }, { page = "$PC${pc.id}|$it" }, { page = HOME }, { held = it }, ::play)
          }
          where.startsWith(FOLDER) -> {
            val id = where.removePrefix(FOLDER).toLongOrNull()
            FolderPage(videos.filter { it.folderId == id }, seen, { page = HOME }, { held = it }, ::play)
          }
          where.startsWith(COLLECTION) -> {
            val name = where.removePrefix(COLLECTION)
            val collections by App.app.collections.flow.collectAsState()
            CollectionPage(name, inOrder(collections[name].orEmpty(), videos), seen, { page = HOME }, { held = it }, ::play)
          }
          where.startsWith(SHOW) -> {
            val shows = remember(videos) { Shows.of(videos) }
            shows.firstOrNull { it.key == where.removePrefix(SHOW) }?.let { ShowPage(it, seen, { page = HOME }, { held = it }, ::play) }
          }
          else -> Start(
            videos, seen, asked, { asked = it }, { page = SETTINGS }, { page = FOLDER + it }, { page = SHOW + it }, { page = COLLECTION + it }, { page = "$PC${it.id}|" }, { held = it }, ::play,
          )
        }
      }
    }
  }
  val trouble by App.app.vault.trouble.collectAsState()
  trouble?.let { text ->
    AlertDialog(App.app.vault::forgetTrouble, confirmButton = { TextButton(App.app.vault::forgetTrouble) { Text("OK") } }, text = { Text(text) })
  }
  held?.let { video -> Options(video, seen[video.key], { held = null }) { play(video, listOf(video), fromStart = true) } }
}

@Composable
fun spacing(): PaddingValues {
  val bars = WindowInsets.safeDrawing.asPaddingValues()
  val direction = LocalLayoutDirection.current
  return PaddingValues(
    start = bars.calculateStartPadding(direction) + 16.dp, end = bars.calculateEndPadding(direction) + 16.dp,
    top = bars.calculateTopPadding() + 8.dp, bottom = bars.calculateBottomPadding() + 24.dp,
  )
}

internal fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) =
  item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Section(text: String) {
  Text(text, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Start(
  videos: List<Video>, seen: Map<String, Seen>, asked: String, onAsk: (String) -> Unit, onSettings: () -> Unit,
  onFolder: (Long) -> Unit, onShow: (String) -> Unit, onCollection: (String) -> Unit, onPc: (Pc) -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit,
) {
  val shows = remember(videos) { Shows.of(videos) }
  val folders = remember(videos) { Library.folders(videos) }
  val later by App.app.later.flow.collectAsState()
  val goOn = remember(videos, seen) {
    videos.distinctBy { it.key }.filter { seen[it.key]?.begun == true }.sortedByDescending { seen.getValue(it.key).at }.take(10)
  }
  val collections by App.app.collections.flow.collectAsState()
  val pcs by App.app.pcs.all.flow.collectAsState()
  val gathered = remember(videos, collections) {
    collections.map { (name, keys) -> Folder(0, name, inOrder(keys, videos)) }.filter { it.videos.isNotEmpty() }
  }
  val settings by App.app.settings.flow.collectAsState()
  val known by App.app.posters.all.collectAsState()
  val films = remember(videos, settings.posters) { if (settings.posters) videos.filter(Posters::isFilm).distinctBy(Posters::keyOf) else emptyList() }
  // Once begun, a video moves up to the ones to continue
  val wanted = remember(videos, seen, later) {
    inOrder(later, videos).filter { seen[it.key]?.begun != true && seen[it.key]?.done != true }
  }
  val found = remember(videos, asked) { Library.search(videos, asked) }

  fun queueOf(video: Video): List<Video> = shows.firstOrNull { show -> show.episodes.any { it.address == video.address } }?.episodes ?: listOf(video)

  LazyVerticalGrid(
    GridCells.Adaptive(164.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    whole("search") { SearchField(asked, onAsk, onSettings) }
    // An address instead of a name
    if (LINK.matches(asked.trim())) {
      whole("link") {
        Button({ App.app.library.outside(Uri.parse(asked.trim())).let { onPlay(it, listOf(it)) } }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(54.dp)) {
          Icon(Icons.Rounded.PlayArrow, null, Modifier.padding(end = 8.dp))
          Text("Play this link")
        }
      }
      return@LazyVerticalGrid
    }
    if (asked.isNotBlank()) {
      if (found.isEmpty()) whole("nothing") { Nothing("Nothing found for “${asked.trim()}”.") }
      items(found, { it.address }) { VideoCard(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, queueOf(it)) } }
      return@LazyVerticalGrid
    }
    if (videos.isEmpty()) whole("empty") { Nothing("There are no videos on this phone yet.") }
    if (goOn.isNotEmpty()) {
      whole("continue") {
        Column {
          Section("Continue watching")
          LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(goOn, { it.address }) { video ->
              ContinueCard(video, seen.getValue(video.key), if (goOn.size == 1) 340.dp else 290.dp, { onHold(video) }) { onPlay(video, queueOf(video)) }
            }
          }
        }
      }
    }
    if (wanted.isNotEmpty()) {
      whole("later") {
        Column {
          Section("Watch later")
          LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(wanted, { it.address }) { video ->
              Box(Modifier.width(210.dp)) { VideoCard(video, null, onHold = { onHold(video) }) { onPlay(video, queueOf(video)) } }
            }
          }
        }
      }
    }
    if (shows.isNotEmpty()) {
      whole("shows") {
        Column {
          Section("Shows")
          LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shows, { it.key }) { show ->
              val next = Shows.upNext(show, seen)
              if (settings.posters) {
                PosterCard(known[Posters.keyOf(show)], next, show.title, episodes(show.episodes.size)) { onShow(show.key) }
              } else {
                ShowCard(show, next) { onShow(show.key) }
              }
            }
          }
        }
      }
    }
    if (films.isNotEmpty()) {
      whole("films") {
        Column {
          Section("Films")
          LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(films, { it.address }) { film ->
              PosterCard(known[Posters.keyOf(film)], film, film.tidy.title, listOfNotNull(film.tidy.year, clock(film.durationMs)).joinToString(", "), { onHold(film) }) { onPlay(film, listOf(film)) }
            }
          }
        }
      }
    }
    if (gathered.isNotEmpty()) whole("collections") { Section("Collections") }
    items(gathered, { COLLECTION + it.name }, span = { GridItemSpan(minOf(2, maxLineSpan)) }) { one -> FolderRow(one) { onCollection(one.name) } }
    if (folders.isNotEmpty()) whole("folders") { Section("Folders") }
    items(folders, { it.id }, span = { GridItemSpan(minOf(2, maxLineSpan)) }) { folder -> FolderRow(folder) { onFolder(folder.id) } }
    if (pcs.isNotEmpty()) whole("pcs") { Section("On your PC") }
    items(pcs, { it.id }, span = { GridItemSpan(minOf(2, maxLineSpan)) }) { pc -> PlaceRow(Icons.Rounded.Computer, pc.name) { onPc(pc) } }
  }
}

@Composable
private fun SearchField(asked: String, onAsk: (String) -> Unit, onSettings: () -> Unit) {
  // With a keyboard connected, Android picks the first thing on the page when the app opens. That must not bring up the other keyboard
  val touch = LocalInputModeManager.current.inputMode == InputMode.Touch
  val here = LocalWindowInfo.current.isWindowFocused
  var settled by remember { mutableStateOf(false) }
  LaunchedEffect(here) {
    delay(500)
    settled = here
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f).height(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 18.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      Box(Modifier.weight(1f)) {
        if (asked.isEmpty()) Text("Search your videos", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
          asked, onAsk, Modifier.fillMaxWidth().focusProperties { canFocus = touch || settled }.semantics { contentDescription = "Search your videos" }, singleLine = true,
          textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        )
      }
      if (asked.isNotEmpty()) IconButton({ onAsk("") }) { Icon(Icons.Rounded.Close, "Clear") }
    }
    IconButton(onSettings, Modifier.padding(start = 6.dp)) { Icon(Icons.Rounded.Settings, "Settings") }
  }
}

@Composable
fun Nothing(text: String) {
  Column(Modifier.fillMaxWidth().padding(vertical = 90.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
  }
}

@Composable
private fun Ask(onAllow: () -> Unit) {
  Column(
    Modifier.fillMaxSize().padding(32.dp).navigationBarsPadding(),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
  ) {
    Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Text("Your videos, nicely sorted", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Text(
      "Mira needs your permission to show the videos on this phone. They stay on it.",
      Modifier.widthIn(max = 380.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    Button(onAllow, Modifier.padding(top = 10.dp).height(52.dp)) { Text("Show my videos") }
  }
}

@Composable
fun PageTitle(text: String, onBack: () -> Unit, end: @Composable () -> Unit = {}) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
    Text(text, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    end()
  }
}

private val SORTS = listOf(SortBy.NEWEST to "Newest first", SortBy.NAME to "By name", SortBy.LONGEST to "Longest first", SortBy.LARGEST to "Largest first")

@Composable
private fun FolderPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val settings by App.app.settings.flow.collectAsState()
  val sorted = remember(videos, settings.sortBy) { Library.sorted(videos, settings.sortBy) }
  var choosing by remember { mutableStateOf(false) }
  LazyVerticalGrid(
    GridCells.Adaptive(164.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    whole("title") {
      PageTitle(videos.firstOrNull()?.folder ?: "Folder", onBack) {
        Box {
          IconButton({ choosing = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
          DropdownMenu(choosing, { choosing = false }) {
            SORTS.forEach { (by, text) ->
              DropdownMenuItem(
                { Text(text, color = if (by == settings.sortBy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                {
                  App.app.settings.change { it.copy(sortBy = by) }
                  choosing = false
                },
              )
            }
          }
        }
      }
    }
    if (sorted.isEmpty()) whole("nothing") { Nothing("There is nothing in here any more.") }
    items(sorted, { it.address }) { VideoCard(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, sorted) } }
  }
}

/** The videos with these keys, as far as they are still on the phone. */
private fun inOrder(keys: List<String>, videos: List<Video>): List<Video> {
  if (keys.isEmpty()) return emptyList()
  val byKey = videos.associateBy { it.key }
  return keys.mapNotNull(byKey::get)
}

@Composable
private fun CollectionPage(name: String, videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  var asking by remember { mutableStateOf(false) }
  LazyVerticalGrid(
    GridCells.Adaptive(164.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    whole("title") { PageTitle(name, onBack) { IconButton({ asking = true }) { Icon(Icons.Rounded.Delete, "Delete the collection") } } }
    if (videos.isEmpty()) whole("nothing") { Nothing("There is nothing in here any more.") }
    items(videos, { it.address }) { VideoCard(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, videos) } }
  }
  if (asking) {
    AlertDialog(
      { asking = false },
      confirmButton = {
        TextButton({
          asking = false
          App.app.collections.change { it - name }
          onBack()
        }) { Text("Delete") }
      },
      dismissButton = { TextButton({ asking = false }) { Text("Keep it") } },
      title = { Text("Delete “$name”?") },
      text = { Text("Only the collection goes. The videos stay on your phone.") },
    )
  }
}

@Composable
private fun ShowPage(show: Show, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val next = Shows.upNext(show, seen)
  val seasons = show.episodes.groupBy { it.tidy.season ?: 1 }
  val settings by App.app.settings.flow.collectAsState()
  val known by App.app.posters.all.collectAsState()
  val poster = known[Posters.keyOf(show)]?.takeIf { settings.posters && it.file != null }
  LazyVerticalGrid(
    GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    whole("title") { PageTitle(show.title, onBack) }
    if (poster != null) whole("about") { ShowHeader(poster, next) { App.app.posters.wrong(Posters.keyOf(show)) } }
    whole("go on") {
      Button({ onPlay(next, show.episodes) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(54.dp)) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.padding(end = 8.dp))
        Text((if (seen[next.key]?.begun == true) "Continue " else "Play ") + next.tidy.number.lowercase())
      }
    }
    seasons.forEach { (season, inside) ->
      if (seasons.size > 1) whole("season $season") { Section("Season $season") }
      items(inside, { it.address }) { EpisodeRow(it, seen[it.key], it.address == next.address, { onHold(it) }) { onPlay(it, show.episodes) } }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Options(video: Video, seen: Seen?, onClose: () -> Unit, onFromStart: () -> Unit) {
  val context = LocalContext.current
  val delete = rememberDelete { onClose() }
  var needsLeave by remember { mutableStateOf(false) }
  var gathering by remember { mutableStateOf(false) }

  fun hide() {
    if (!Vault.mayMove(context)) {
      needsLeave = true
      return
    }
    App.app.vault.hide(listOf(video))
    onClose()
  }

  if (needsLeave) {
    AlertDialog(
      { needsLeave = false },
      confirmButton = {
        TextButton({
          needsLeave = false
          runCatching { context.startActivity(if (Build.VERSION.SDK_INT >= 30) allFilesPage(context.packageName) else appPage(context.packageName)) }
        }) { Text("Allow it") }
      },
      dismissButton = { TextButton({ needsLeave = false }) { Text("Not now") } },
      title = { Text("Android has to allow this") },
      text = { Text("To put videos out of sight, Mira needs access to your files. Come back here afterwards and try again.") },
    )
    return
  }
  if (gathering) return CollectionsOf(video, onClose)
  ModalBottomSheet(onClose) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
      Text(video.title, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      Text(
        "${video.name}\n${clock(video.durationMs)}, ${size(video.size)}" + (if (video.height > 0) ", ${video.width} × ${video.height}" else "") + if (video.hdr) ", HDR" else "",
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      val settings by App.app.settings.flow.collectAsState()
      val known by App.app.posters.all.collectAsState()
      if (settings.posters && Posters.isFilm(video)) {
        val key = Posters.keyOf(video)
        known[key]?.takeIf { it.file != null }?.let { poster -> AboutIt(poster, { App.app.posters.wrong(key) }, Modifier.padding(horizontal = 12.dp)) }
      }
      Option("Play from the start") {
        onClose()
        onFromStart()
      }
      Option(if (seen?.done == true) "Mark as not watched" else "Mark as watched") {
        App.app.seen.change { all ->
          if (seen?.done == true) {
            all - video.key
          } else {
            all + (video.key to (seen ?: Seen()).copy(positionMs = 0, durationMs = video.durationMs, at = System.currentTimeMillis(), done = true))
          }
        }
        onClose()
      }
      if (video.far) return@Column
      if (video.hidden) {
        Option("Put it back where it was") {
          App.app.vault.giveBack(video)
          onClose()
        }
        Option("Delete") { delete(listOf(video)) }
        return@Column
      }
      val later by App.app.later.flow.collectAsState()
      Option(if (video.key in later) "Not on “Watch later” any more" else "Watch later") {
        App.app.later.change { if (video.key in it) it - video.key else listOf(video.key) + it }
        onClose()
      }
      Option("Collections") { gathering = true }
      Option("Make it private", ::hide)
      Option("Share") {
        val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, video.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
        onClose()
      }
      Option("Delete") { delete(listOf(video)) }
    }
  }
}

@Composable
private fun Option(text: String, onClick: () -> Unit) {
  Text(text, Modifier.fillMaxWidth().clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
}

/** The page where Android asks whether the app may see all files. */
fun allFilesPage(packageName: String): Intent =
  Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))

/** The page where the permissions of this app are. */
fun appPage(packageName: String): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

@Composable
private fun PrivatePage(seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val unlocked by App.app.unlocked.collectAsState()
  if (!unlocked) return Locked("Private videos", spacing(), onBack) { App.app.unlocked.value = true }

  // Neither in pictures of the screen nor among the recent apps
  val window = LocalActivity.current?.window
  DisposableEffect(window) {
    window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }
  LaunchedEffect(Unit) { App.app.vault.refresh() }
  val videos by App.app.vault.videos.collectAsState()
  LazyVerticalGrid(
    GridCells.Adaptive(164.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    whole("title") { PageTitle("Private videos", onBack) }
    if (videos.isEmpty()) whole("nothing") { Nothing("Hold a video and choose “Make it private”. It then only shows up here.") }
    items(videos, { it.address }) { VideoCard(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, videos) } }
    if (videos.isNotEmpty()) {
      whole("about") {
        Text(
          "Hidden from your gallery and other apps, but not encrypted.",
          Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
