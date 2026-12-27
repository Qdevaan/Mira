package com.mira.player.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.Tongue
import com.mira.player.data.Course
import com.mira.player.data.Library
import com.mira.player.data.Places
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.SortBy
import com.mira.player.data.Spot
import com.mira.player.data.Vault
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.tr
import java.text.SimpleDateFormat
import java.util.Date

internal val SORTS get() = listOf(SortBy.NEWEST to tr("Newest first"), SortBy.NAME to tr("By name"), SortBy.LONGEST to tr("Longest first"), SortBy.LARGEST to tr("Largest first"))

@Composable
internal fun FolderPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) = BoxWithConstraints {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val key = remember(videos) { videos.firstOrNull()?.let(Places::keyOf) }
  val pace = key?.let { settings.lectures[it] }
  // Lectures are watched one after the other
  val by = if (pace != null) SortBy.NAME else settings.sortBy
  val sorted = remember(videos, by) { Library.sorted(videos, by) }
  // What a camera made is a wall of pictures: the names say nothing there
  val wall = pace == null && videos.isNotEmpty() && remember(videos, settings.places) { Places.of(Places.keyOf(videos.first()), settings.places) == Spot.PERSONAL }
  val target = (maxWidth / Size.mosaic).coerceAtLeast(2f)
  val rows = remember(sorted, target, wall) { if (wall) mosaic(sorted, target) else emptyList() }
  var choosing by remember { mutableStateOf(false) }
  // The title is the first thing in the list
  Rows(says = { n -> (if (wall) rows.getOrNull((n - 1).coerceAtLeast(0))?.first() else sorted.getOrNull((n - 1).coerceAtLeast(0)))?.let { placeOf(it, by) } }) {
    whole("title") {
      PageTitle(videos.firstOrNull()?.folder ?: tr("Folder"), onBack) {
        Box {
          Round(Glyphs.Sort, tr("Sort"), ground = colours.raised) { choosing = true }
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
      Column(Modifier.padding(horizontal = Space.l).padding(bottom = Space.m).fillMaxWidth().clip(Radius.control).background(colours.raised).padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(tr("{0} of {1} watched", course.watched, course.all) + if (course.leftMs > 0) ", " + left(course.leftMs) else "", style = Type.body.strong)
        Progress(course.part)
        Text(
          if (pace != 1.0 && course.leftMs > 0) tr("At {0}: {1}", times(pace), left((course.leftMs / pace).toLong())) else tr("The speed you choose in the player stays the same for the whole folder."),
          style = Type.label, color = colours.muted,
        )
      }
    }
    if (sorted.isEmpty()) whole("nothing") { Middle { Instead(Glyphs.Folder, tr("This is empty now."), action = tr("Go back"), onAction = onBack) } }
    if (wall) {
      items(rows.size, { "row " + rows[it].first().address }, { GridItemSpan(maxLineSpan) }) { n -> MosaicRow(rows[n], widthOf(rows, n, target), seen, onHold) { onPlay(it, sorted) } }
    } else {
      items(sorted, { it.address }) { VideoRow(it, seen[it.key], onHold = { onHold(it) }) { onPlay(it, sorted) } }
    }
  }
}

/** What one looks for while one runs through a long list. */
internal fun placeOf(video: Video, by: SortBy): String = when (by) {
  SortBy.NEWEST -> SimpleDateFormat("LLL yyyy", Tongue.locale).format(Date(video.added * 1000))
  SortBy.NAME -> video.title.trim().take(1).uppercase()
  SortBy.LONGEST -> clock(video.durationMs)
  SortBy.LARGEST -> size(video.size)
}

@Composable
internal fun CollectionPage(name: String, videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  var asking by remember { mutableStateOf(false) }
  Rows {
    whole("title") { PageTitle(name, onBack) { Round(Glyphs.Delete, tr("Delete the collection"), ground = colours.raised) { asking = true } } }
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
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val known by App.app.posters.all.collectAsStateWithLifecycle()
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
  Sheet(video.title, onClose) {
    val hearts by App.app.hearts.flow.collectAsStateWithLifecycle()
    val later by App.app.later.flow.collectAsStateWithLifecycle()
    val settings by App.app.settings.flow.collectAsStateWithLifecycle()
    val known by App.app.posters.all.collectAsStateWithLifecycle()
    Column(Modifier.verticalScroll(rememberScrollState())) {
      Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = Space.m, bottom = Space.m), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Thumb(video, Modifier.width(Size.thumbSmall).aspectRatio(16f / 10f).clip(Radius.small))
        Text(aboutFile(video), Modifier.weight(1f), style = Type.caption, color = colours.muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
        // Only what is on the phone and may be seen can be found again as a favourite
        if (!video.far && !video.hidden && video.id == null) Heart(video.key in hearts) { App.app.heart(video) }
      }
      if (settings.posters && Posters.isFilm(video)) {
        val key = Posters.keyOf(video)
        known[key]?.takeIf { it.file != null }?.let { poster -> AboutIt(poster, { App.app.posters.wrong(key) }, Modifier.padding(horizontal = Space.xl).padding(bottom = Space.m)) }
      }
      Grouped(gap = Space.xs) {
        Option(tr("Play from the start"), Glyphs.Replay) {
          onClose()
          onFromStart()
        }
        if (!video.hidden) {
          Option(tr("Play on a TV"), Glyphs.Tv) {
            onClose()
            App.app.tv.ask(video)
          }
        }
        Option(if (seen?.done == true) tr("Mark as not watched") else tr("Mark as watched"), if (seen?.done == true) Glyphs.Hidden else Glyphs.Eye) {
          App.app.seen.change { all ->
            if (seen?.done == true) {
              all - video.key
            } else {
              all + (video.key to (seen ?: Seen()).copy(positionMs = 0, durationMs = video.durationMs, at = System.currentTimeMillis(), done = true))
            }
          }
          onClose()
        }
        if (video.address.startsWith("http")) {
          Option(tr("Share"), Glyphs.Share) {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, video.address), null))
            onClose()
          }
          Option(tr("Download"), Glyphs.Download) {
            App.app.wanted.value = video.address
            onClose()
          }
          Option(tr("Remove from recent links"), Glyphs.Close) {
            App.app.links.change { all -> all.filter { it.address != video.address } }
            onClose()
          }
        }
        if (video.far || video.id != null) return@Grouped
        Apart()
        if (video.hidden) {
          Option(tr("Move back to its folder"), Glyphs.Folder) {
            App.app.vault.giveBack(video)
            onClose()
          }
        } else {
          Option(if (video.key in later) tr("Remove from “Watch later”") else tr("Watch later"), Glyphs.Bookmark) {
            App.app.later.change { if (video.key in it) it - video.key else listOf(video.key) + it }
            onClose()
          }
          Option(tr("Collections"), Glyphs.Collection) { gathering = true }
          Option(tr("Make it private"), Glyphs.Finger, onClick = ::hide)
          Apart()
          Option(tr("Send to another phone"), Glyphs.Phone) {
            onClose()
            onSend()
          }
          Option(tr("Make it smaller"), Glyphs.Shrink) {
            onClose()
            onShrink()
          }
        }
        Apart()
        Option(tr("Delete"), Glyphs.Delete, colours.error) { delete(listOf(video)) }
      }
    }
  }
}

/** Ends a card, so that the next row begins one of its own. */
@Composable
private fun Apart() = Spacer(Modifier.height(Space.xs))

private fun aboutFile(video: Video): String {
  if (video.id != null) return video.address
  val about = listOfNotNull(
    clock(video.durationMs).takeIf { video.durationMs > 0 }, size(video.size), held("${video.width} × ${video.height}").takeIf { video.height > 0 }, "HDR".takeIf { video.hdr },
  )
  return video.name + "\n" + about.joinToString(", ")
}

@Composable
private fun Option(text: String, icon: ImageVector, ink: Color = colours.text, onClick: () -> Unit) {
  Row(
    Modifier.onCard(Space.l + Size.icon + Space.l).fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = Size.button).padding(horizontal = Space.l, vertical = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Icon(icon, null, Modifier.size(Size.icon), tint = ink)
    Text(text, color = ink)
  }
}

/** The page where Android asks whether the app may see all files. */
fun allFilesPage(packageName: String): Intent =
  Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))

/** The page where the permissions of this app are. */
fun appPage(packageName: String): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

@Composable
internal fun PrivatePage(seen: Map<String, Seen>, onBack: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  val unlocked by App.app.unlocked.collectAsStateWithLifecycle()
  if (!unlocked) return Locked(tr("Private videos"), spacing(), onBack) { App.app.unlocked.value = true }

  // Neither in pictures of the screen nor among the recent apps
  val window = LocalActivity.current?.window
  DisposableEffect(window) {
    window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }
  val context = LocalContext.current
  val looked by App.app.vault.looked.collectAsStateWithLifecycle()
  LaunchedEffect(Unit) { App.app.vault.refresh() }
  val videos by App.app.vault.videos.collectAsStateWithLifecycle()
  val shut by App.app.vault.shut.collectAsStateWithLifecycle()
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
