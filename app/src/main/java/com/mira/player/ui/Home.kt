package com.mira.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.SortBy
import com.mira.player.data.Video
import com.mira.player.player.PlayerActivity

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val FOLDER = "folder:"
private const val SHOW = "show:"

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

  BackHandler(page != HOME || asked.isNotEmpty()) { if (page != HOME) page = HOME else asked = "" }

  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val videos = all
    when {
      !allowed -> Ask(onAllow)
      videos == null -> Unit
      else -> AnimatedContent(page, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { where ->
        when {
          where == SETTINGS -> SettingsPage { page = HOME }
          where.startsWith(FOLDER) -> {
            val id = where.removePrefix(FOLDER).toLongOrNull()
            FolderPage(videos.filter { it.folderId == id }, seen, { page = HOME }, { held = it }, ::play)
          }
          where.startsWith(SHOW) -> {
            val shows = remember(videos) { Shows.of(videos) }
            shows.firstOrNull { it.key == where.removePrefix(SHOW) }?.let { ShowPage(it, seen, { page = HOME }, { held = it }, ::play) }
          }
          else -> Start(
            videos, seen, asked, { asked = it }, { page = SETTINGS }, { page = FOLDER + it }, { page = SHOW + it }, { held = it }, ::play,
          )
        }
      }
    }
  }
  held?.let { video -> Options(video, seen[video.key], { held = null }) { play(video, listOf(video), fromStart = true) } }
}

@Composable
private fun spacing(): PaddingValues {
  val bars = WindowInsets.safeDrawing.asPaddingValues()
  val direction = LocalLayoutDirection.current
  return PaddingValues(
    start = bars.calculateStartPadding(direction) + 16.dp, end = bars.calculateEndPadding(direction) + 16.dp,
    top = bars.calculateTopPadding() + 8.dp, bottom = bars.calculateBottomPadding() + 24.dp,
  )
}

private fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) =
  item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Section(text: String) {
  Text(text, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Start(
  videos: List<Video>, seen: Map<String, Seen>, asked: String, onAsk: (String) -> Unit, onSettings: () -> Unit,
  onFolder: (Long) -> Unit, onShow: (String) -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit,
) {
  val shows = remember(videos) { Shows.of(videos) }
  val folders = remember(videos) { Library.folders(videos) }
  val goOn = remember(videos, seen) {
    videos.distinctBy { it.key }.filter { seen[it.key]?.begun == true }.sortedByDescending { seen.getValue(it.key).at }.take(10)
  }
  val found = remember(videos, asked) { Library.search(videos, asked) }

  fun queueOf(video: Video): List<Video> = shows.firstOrNull { show -> show.episodes.any { it.address == video.address } }?.episodes ?: listOf(video)

  LazyVerticalGrid(
    GridCells.Adaptive(164.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    whole("search") { SearchField(asked, onAsk, onSettings) }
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
    if (shows.isNotEmpty()) {
      whole("shows") {
        Column {
          Section("Shows")
          LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shows, { it.key }) { show -> ShowCard(show, Shows.upNext(show, seen)) { onShow(show.key) } }
          }
        }
      }
    }
    if (folders.isNotEmpty()) whole("folders") { Section("Folders") }
    items(folders, { it.id }, span = { GridItemSpan(minOf(2, maxLineSpan)) }) { folder -> FolderRow(folder) { onFolder(folder.id) } }
  }
}

@Composable
private fun SearchField(asked: String, onAsk: (String) -> Unit, onSettings: () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Row(
      Modifier.weight(1f).height(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 18.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      Box(Modifier.weight(1f)) {
        if (asked.isEmpty()) Text("Search your videos", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
          asked, onAsk, Modifier.fillMaxWidth(), singleLine = true,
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
private fun Nothing(text: String) {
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

@Composable
private fun ShowPage(show: Show, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val next = Shows.upNext(show, seen)
  val seasons = show.episodes.groupBy { it.tidy.season ?: 1 }
  LazyVerticalGrid(
    GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    whole("title") { PageTitle(show.title, onBack) }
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
  var sure by remember { mutableStateOf(false) }
  // Android itself asks whether the file may really go
  val delete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
    App.app.library.refresh()
    onClose()
  }

  fun remove() {
    if (Build.VERSION.SDK_INT >= 30) {
      val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(video.uri))
      delete.launch(IntentSenderRequest.Builder(request.intentSender).build())
    } else {
      sure = true
    }
  }

  if (sure) {
    AlertDialog(
      { sure = false },
      confirmButton = {
        TextButton({
          runCatching { context.contentResolver.delete(video.uri, null, null) }
          App.app.library.refresh()
          onClose()
        }) { Text("Delete") }
      },
      dismissButton = { TextButton({ sure = false }) { Text("Keep it") } },
      title = { Text("Delete this video?") },
      text = { Text("“${video.title}” is removed from the phone for good.") },
    )
    return
  }
  ModalBottomSheet(onClose) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
      Text(video.title, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      Text(
        "${video.name}\n${clock(video.durationMs)}, ${size(video.size)}" + if (video.height > 0) ", ${video.width} × ${video.height}" else "",
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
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
      Option("Share") {
        val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, video.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
        onClose()
      }
      Option("Delete", ::remove)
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
