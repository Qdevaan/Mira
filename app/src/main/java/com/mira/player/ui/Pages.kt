package com.mira.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import com.mira.player.Tongue
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.data.Course
import com.mira.player.data.Library
import com.mira.player.data.Places
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.SortBy
import com.mira.player.data.Vault
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.tr
import java.text.SimpleDateFormat
import java.util.Date

private val SORTS get() = listOf(SortBy.NEWEST to tr("Newest first"), SortBy.NAME to tr("By name"), SortBy.LONGEST to tr("Longest first"), SortBy.LARGEST to tr("Largest first"))

@Composable
internal fun FolderPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val settings by App.app.settings.flow.collectAsState()
  val key = remember(videos) { videos.firstOrNull()?.let(Places::keyOf) }
  val pace = key?.let { settings.lectures[it] }
  // Lectures are watched one after the other
  val by = if (pace != null) SortBy.NAME else settings.sortBy
  val sorted = remember(videos, by) { Library.sorted(videos, by) }
  var choosing by remember { mutableStateOf(false) }
  // The title is the first thing in the list
  Rows(says = { n -> sorted.getOrNull((n - 1).coerceAtLeast(0))?.let { placeOf(it, by) } }) {
    whole("title") {
      PageTitle(videos.firstOrNull()?.folder ?: tr("Folder"), onBack) {
        Box {
          Tap(Glyphs.Sort, tr("Sort")) { choosing = true }
          Menu(choosing, { choosing = false }) {
            SORTS.forEach { (by, text) ->
              MenuRow(text, chosen = by == settings.sortBy && pace == null) {
                App.app.settings.change { it.copy(sortBy = by) }
                choosing = false
              }
            }
            if (key != null) MenuRow(tr("These are lectures"), Glyphs.Chapters, chosen = pace != null) {
              App.app.settings.change { it.copy(lectures = if (pace != null) it.lectures - key else it.lectures + (key to it.startSpeed)) }
              choosing = false
            }
          }
        }
      }
    }
    if (pace != null && sorted.isNotEmpty()) whole("course") {
      val course = remember(sorted, seen) { Course.of(sorted, seen) }
      Column(Modifier.padding(horizontal = Space.l, vertical = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(tr("{0} of {1} watched", course.watched, course.all) + if (course.leftMs > 0) ", " + left(course.leftMs) else "", style = Type.body.strong)
        Progress(course.part)
        Text(
          if (pace != 1.0 && course.leftMs > 0) tr("At {0}: {1}", times(pace), left((course.leftMs / pace).toLong())) else tr("The speed you choose in the player stays the same for the whole folder."),
          style = Type.label, color = colours.muted,
        )
      }
    }
    if (sorted.isEmpty()) whole("nothing") { Middle { Instead(Glyphs.Folder, tr("This is empty now."), action = tr("Go back"), onAction = onBack) } }
    items(sorted, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, sorted) } }
  }
}

/** What one looks for while one runs through a long list. */
private fun placeOf(video: Video, by: SortBy): String = when (by) {
  SortBy.NEWEST -> SimpleDateFormat("LLL yyyy", Tongue.locale).format(Date(video.added * 1000))
  SortBy.NAME -> video.title.trim().take(1).uppercase()
  SortBy.LONGEST -> clock(video.durationMs)
  SortBy.LARGEST -> size(video.size)
}

@Composable
internal fun CollectionPage(name: String, videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  var asking by remember { mutableStateOf(false) }
  Rows {
    whole("title") { PageTitle(name, onBack) { Tap(Glyphs.Delete, tr("Delete the collection")) { asking = true } } }
    if (videos.isEmpty()) whole("nothing") { Middle { Instead(Glyphs.Folder, tr("This is empty now."), action = tr("Go back"), onAction = onBack) } }
    items(videos, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, videos) } }
  }
  if (asking) {
    Question(tr("Delete “{0}”?", name), { asking = false }, tr("Delete"), {
      asking = false
      App.app.collections.change { it - name }
      onBack()
    }, tr("Keep it")) { Text(tr("Only the collection goes. The videos stay on your phone.")) }
  }
}

@Composable
internal fun ShowPage(show: Show, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val next = Shows.upNext(show, seen)
  val seasons = show.episodes.groupBy { it.tidy.season ?: 1 }
  val settings by App.app.settings.flow.collectAsState()
  val known by App.app.posters.all.collectAsState()
  val poster = known[Posters.keyOf(show)]?.takeIf { settings.posters && it.file != null }
  Rows {
    whole("title") { PageTitle(show.title, onBack) }
    if (poster != null) whole("about") { ShowHeader(poster, next) { App.app.posters.wrong(Posters.keyOf(show)) } }
    whole("go on") {
      Solid(
        if (seen[next.key]?.begun == true) tr("Continue {0}", next.tidy.inside) else tr("Play {0}", next.tidy.inside),
        Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), Glyphs.Play, plays = true,
      ) { onPlay(next, show.episodes) }
    }
    seasons.forEach { (season, inside) ->
      if (seasons.size > 1) whole("season $season") { Section(tr("Season {0}", season), inside.size) }
      items(inside, { it.address }) { VideoRow(it, seen[it.key], tr("Episode {0}", it.tidy.episode), it.address == next.address, { onHold(it) }) { onPlay(it, show.episodes) } }
    }
  }
}

/** What one can do with a video. Comes up when it is held. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Options(video: Video, seen: Seen?, onClose: () -> Unit, onSend: () -> Unit, onShrink: () -> Unit, onFromStart: () -> Unit) {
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
    Question(tr("Android has to allow this"), { needsLeave = false }, tr("Allow it"), {
      needsLeave = false
      runCatching { context.startActivity(if (Build.VERSION.SDK_INT >= 30) allFilesPage(context.packageName) else appPage(context.packageName)) }
    }, tr("Not now")) { Text(tr("To put videos out of sight, Mira needs access to your files. Come back here afterwards and try again.")) }
    return
  }
  if (gathering) return CollectionsOf(video, onClose)
  ModalBottomSheet(onClose, shape = Radius.control, containerColor = colours.raised, tonalElevation = Dp.Hairline, scrimColor = Over.shade, dragHandle = null) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = Space.xl, bottom = Space.xl)) {
      val hearts by App.app.hearts.flow.collectAsState()
      Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(video.title, Modifier.weight(1f), style = Type.title)
        // Only what is on the phone and may be seen can be found again as a favourite
        if (!video.far && !video.hidden && video.id == null) Heart(video.key in hearts) { App.app.heart(video) }
      }
      Text(
        aboutFile(video), Modifier.padding(horizontal = Space.l, vertical = Space.s), style = Type.caption, color = colours.muted,
      )
      val settings by App.app.settings.flow.collectAsState()
      val known by App.app.posters.all.collectAsState()
      if (settings.posters && Posters.isFilm(video)) {
        val key = Posters.keyOf(video)
        known[key]?.takeIf { it.file != null }?.let { poster -> AboutIt(poster, { App.app.posters.wrong(key) }, Modifier.padding(horizontal = Space.l)) }
      }
      Option(tr("Play from the start")) {
        onClose()
        onFromStart()
      }
      Option(if (seen?.done == true) tr("Mark as not watched") else tr("Mark as watched")) {
        App.app.seen.change { all ->
          if (seen?.done == true) {
            all - video.key
          } else {
            all + (video.key to (seen ?: Seen()).copy(positionMs = 0, durationMs = video.durationMs, at = System.currentTimeMillis(), done = true))
          }
        }
        onClose()
      }
      if (!video.hidden) {
        Option(tr("Play on a TV")) {
          onClose()
          App.app.tv.ask(video)
        }
      }
      if (video.address.startsWith("http")) {
        Option(tr("Share")) {
          context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, video.address), null))
          onClose()
        }
        Option(tr("Download")) {
          App.app.wanted.value = video.address
          onClose()
        }
        Option(tr("Remove from recent links")) {
          App.app.links.change { all -> all.filter { it.address != video.address } }
          onClose()
        }
      }
      if (video.far || video.id != null) return@Column
      if (video.hidden) {
        Option(tr("Move back to its folder")) {
          App.app.vault.giveBack(video)
          onClose()
        }
        Option(tr("Delete")) { delete(listOf(video)) }
        return@Column
      }
      val later by App.app.later.flow.collectAsState()
      Option(if (video.key in later) tr("Remove from “Watch later”") else tr("Watch later")) {
        App.app.later.change { if (video.key in it) it - video.key else listOf(video.key) + it }
        onClose()
      }
      Option(tr("Collections")) { gathering = true }
      Option(tr("Make it private"), ::hide)
      Option(tr("Send to another phone")) {
        onClose()
        onSend()
      }
      Option(tr("Make it smaller")) {
        onClose()
        onShrink()
      }
      Option(tr("Delete")) { delete(listOf(video)) }
    }
  }
}

private fun aboutFile(video: Video): String {
  if (video.id != null) return video.address
  val about = listOfNotNull(
    clock(video.durationMs).takeIf { video.durationMs > 0 }, size(video.size), held("${video.width} × ${video.height}").takeIf { video.height > 0 }, "HDR".takeIf { video.hdr },
  )
  return video.name + "\n" + about.joinToString(", ")
}

@Composable
private fun Option(text: String, onClick: () -> Unit) {
  Box(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = Size.touch).padding(horizontal = Space.l, vertical = Space.m),
    contentAlignment = Alignment.CenterStart,
  ) { Text(text) }
}

/** The page where Android asks whether the app may see all files. */
fun allFilesPage(packageName: String): Intent =
  Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))

/** The page where the permissions of this app are. */
fun appPage(packageName: String): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

@Composable
internal fun PrivatePage(seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val unlocked by App.app.unlocked.collectAsState()
  if (!unlocked) return Locked(tr("Private videos"), spacing(), onBack) { App.app.unlocked.value = true }

  // Neither in pictures of the screen nor among the recent apps
  val window = LocalActivity.current?.window
  DisposableEffect(window) {
    window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }
  val context = LocalContext.current
  val looked by App.app.vault.looked.collectAsState()
  LaunchedEffect(Unit) { App.app.vault.refresh() }
  val videos by App.app.vault.videos.collectAsState()
  val shut by App.app.vault.shut.collectAsState()
  Rows {
    whole("title") { PageTitle(tr("Private videos"), onBack) }
    if (shut) whole("code") { NeedsCode() }
    if (videos.isEmpty() && !shut) {
      whole("nothing") {
        if (!looked) {
          RowBones(3)
        } else {
          Middle {
            when {
              !Vault.mayMove(context) -> Instead(
                Glyphs.Lock, tr("Mira isn't allowed to open the private folder."), detail = tr("Android calls it “access to all files”. Without it, videos can't be put out of sight."),
                action = tr("Open settings"),
              ) { runCatching { context.startActivity(if (Build.VERSION.SDK_INT >= 30) allFilesPage(context.packageName) else appPage(context.packageName)) } }
              else -> Instead(Glyphs.Lock, tr("Nothing is private yet."), detail = tr("Hold a video and choose “Make it private”. It then only shows up here."), action = tr("Go back"), onAction = onBack)
            }
          }
        }
      }
    }
    items(videos, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, videos) } }
    if (looked && !shut && Vault.mayMove(context)) whole("encryption") { Encryption() }
  }
}
