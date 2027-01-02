package com.mira.player.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import com.mira.player.data.Video
import com.mira.player.data.Web
import com.mira.player.held
import com.mira.player.listed
import com.mira.player.tr
import java.text.SimpleDateFormat
import java.util.Date

internal val SORTS get() = listOf(SortBy.NEWEST to tr("Newest first"), SortBy.NAME to tr("By name"), SortBy.LONGEST to tr("Longest first"), SortBy.LARGEST to tr("Largest first"))

@Composable
internal fun FolderPage(videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, go: Go) {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val key = remember(videos) { videos.firstOrNull()?.let(Places::keyOf) }
  val pace = key?.let { settings.lectures[it] }
  // Lectures are watched one after the other
  val by = if (pace != null) SortBy.NAME else settings.sortBy
  val sorted = remember(videos, by) { Library.sorted(videos, by) }
  // What a camera made is a wall of pictures: the names say nothing there
  val wall = pace == null && videos.isNotEmpty() && remember(videos, settings.places) { Places.of(videos.first(), settings.places) == Spot.PERSONAL }
  val title = titleOf(videos.firstOrNull()?.folder ?: tr("Folder"))
  val end: @Composable () -> Unit = {
    if (LocalChosen.current != null) Round(Glyphs.Close, tr("Close")) { go.choose(null) } else Capsule {
      if (videos.isNotEmpty()) Tap(Glyphs.Done, tr("Select")) { go.choose(emptySet()) }
      SortButton { close ->
        if (key != null) MenuRow(tr("These are lectures"), Glyphs.Learn, chosen = pace != null) {
          App.app.settings.change { it.copy(lectures = if (pace != null) it.lectures - key else it.lectures + (key to it.startSpeed)) }
          close()
        }
      }
    }
  }
  if (wall) return WallOf(videos, seen, rememberLazyGridState(), go, title, onBack, end) {}
  if (pace == null) return SomePage(title, sorted, seen, onBack, go, end)
  // The title is the first thing in the list
  Rows(title = title, onBack = onBack, end = end, says = { n -> sorted.getOrNull((n - 2).coerceAtLeast(0))?.let { placeOf(it, by) } }) {
    whole("course") {
      val course = remember(sorted, seen) { Course.of(sorted, seen) }
      OnItsCard(Modifier.padding(bottom = Space.m)) {
        Column(Modifier.onCard().padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.s)) {
          Text(tr("{0} of {1} watched", course.watched, course.all) + if (course.leftMs > 0) ", " + left(course.leftMs) else "")
          Progress(course.part, Modifier.padding(vertical = Space.xs))
          Text(
            if (pace != 1.0 && course.leftMs > 0) tr("At {0}: {1}", times(pace), left((course.leftMs / pace).toLong())) else tr("The speed you choose in the player stays the same for the whole folder."),
            style = Type.caption, color = colours.muted,
          )
        }
      }
    }
    items(sorted, { it.address }, contentType = { "row" }) { VideoRow(it, seen[it.key], onHold = { go.hold(it) }) { go.play(it, sorted) } }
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
internal fun CollectionPage(name: String, videos: List<Video>, seen: Map<String, Seen>, onBack: () -> Unit, go: Go) {
  var asking by remember { mutableStateOf(false) }
  SomePage(name, videos, seen, onBack, go, { Round(Glyphs.Delete, tr("Delete the collection")) { asking = true } })
  if (asking) {
    Question(tr("Delete “{0}”?", name), { asking = false }, tr("Delete"), {
      asking = false
      App.app.collections.change { it - name }
      onBack()
    }, tr("Keep it")) { Text(tr("Only the collection goes. The videos stay on your phone.")) }
  }
}

/** A show: a large picture of it, the way to go on with it, and all its episodes. */
@Composable
internal fun ShowPage(show: Show, seen: Map<String, Seen>, front: Boolean, onBack: () -> Unit, go: Go) = BoxWithConstraints {
  val next = Shows.upNext(show, seen)
  val seasons = remember(show) { show.episodes.groupBy { it.tidy.season ?: 1 } }
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val known by App.app.posters.all.collectAsStateWithLifecycle()
  val poster = known[Posters.keyOf(show)]?.takeIf { settings.posters }
  val dark = colours.dark
  val wide = maxWidth >= Size.wide
  val density = LocalDensity.current
  val screen = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
  val picture = screen * if (dark) (if (wide) 0.8f else 0.462f) else if (wide) 0.56f else 0.372f
  val state = rememberLazyGridState()
  val banner = rememberBanner(state, picture, BAR)
  val done = show.episodes.count { seen[it.key]?.done == true }
  var gathering by remember { mutableStateOf(false) }

  Box(Modifier.fillMaxSize().leavesAbove(banner)) {
    Rows(state, Dp.Hairline) {
      whole("picture") {
        Box(Modifier.fillMaxWidth()) {
          Box(Modifier.toTheEdges().fillMaxWidth().height(picture).melts(banner)) { Still(next, Modifier.fillMaxSize().staysBehind(banner), cut = if (wide) Cut.FULL else Cut.TALL, corner = Dp.Hairline) }
          val high = with(density) { Type.display.atMost(1.3f).lineHeight.toDp() }
          val from = (if (!dark) picture + Space.m else picture - (if (wide) high * 3 + Size.button else high * 1.7f)).coerceAtLeast(Dp.Hairline)
          SideEffect { banner.words = with(density) { from.roundToPx() } }
          Column(
            Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = from),
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
          ) {
            Text(show.title, Modifier.semantics { heading() }, style = Type.display.atMost(1.3f).even, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = if (wide) TextAlign.Start else TextAlign.Center)
            Text(episodes(show.episodes.size) + if (done > 0) ", " + tr("{0} watched", done) else "", Modifier.padding(top = Space.xs), style = Type.label, color = colours.muted)
            Solid(if (seen[next.key]?.begun == true) tr("Resume {0}", next.tidy.inside) else tr("Play {0}", next.tidy.inside), Modifier.padding(top = Space.l, bottom = Space.xl), Glyphs.Play) { go.play(next, show.episodes) }
          }
        }
      }
      if (poster != null && poster.text.isNotEmpty()) whole("about") { AboutIt(poster, { App.app.posters.wrong(Posters.keyOf(show)) }, Modifier.padding(horizontal = Space.l).padding(bottom = Space.s)) }
      seasons.forEach { (season, inside) ->
        if (seasons.size > 1) whole("season $season") { Section(tr("Season {0}", season), inside.size) }
        items(inside, { it.address }, contentType = { "episode" }) { video -> EpisodeRow(video, seen[video.key], video.address == next.address, { go.hold(video) }) { go.play(video, show.episodes) } }
      }
    }
  }
  val over by remember(banner) { derivedStateOf { banner.underBar } }
  Bar(show.title, onBack, { ShowMenu(show, done == show.episodes.size, over, { gathering = true }, go) }, over) { banner.gone }
  ClockOnPicture(front, banner::underClock)
  if (gathering) CollectionsOf(show.episodes) { gathering = false }
}

/** What one can do with all episodes at once. */
@Composable
private fun ShowMenu(show: Show, done: Boolean, over: Boolean, onGather: () -> Unit, go: Go) = Box {
  var open by remember { mutableStateOf(false) }
  Staying(Glyphs.Options, tr("Options"), over) { open = true }
  Menu(open, { open = false }) {
    MenuRow(tr("Play from the start"), Glyphs.Replay) {
      open = false
      go.play(show.episodes.first(), show.episodes, fromStart = true)
    }
    MenuRow(if (done) tr("Mark as not watched") else tr("Mark as watched"), if (done) Glyphs.Hidden else Glyphs.Eye) {
      open = false
      App.app.seen.change { all ->
        val now = System.currentTimeMillis()
        if (done) all - show.episodes.map { it.key }.toSet() else all + show.episodes.associate { it.key to (all[it.key] ?: Seen()).copy(positionMs = 0, durationMs = it.durationMs, at = now, done = true) }
      }
    }
    MenuRow(tr("Add to a collection"), Glyphs.Collection) {
      open = false
      onGather()
    }
  }
}

/** Number and name, with a picture that says how far one has come. */
@Composable
private fun EpisodeRow(video: Video, seen: Seen?, upNext: Boolean, onHold: () -> Unit, onPlay: () -> Unit) {
  val now = LocalPlaying.current == video.address
  val tidy = video.tidy
  val about = when {
    now -> tr("Playing")
    seen?.begun == true -> left(seen.durationMs - seen.positionMs)
    seen?.done == true -> tr("Watched")
    upNext -> tr("Up next")
    video.durationMs > 0 -> brief(video.durationMs)
    else -> size(video.size)
  }
  Row(
    Modifier.fillMaxWidth().inRow(holdLabel = tr("Options"), onHold = onHold, onClick = onPlay).padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    Still(video, Modifier.width(Size.episode).aspectRatio(16f / 9f), seen, marks = if (seen?.begun == true) Marks.ALL else Marks.NONE)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(tr("Episode {0}", tidy.episode), color = if (now) colours.word else colours.text, style = if (upNext || now) Type.body.strong else Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(about, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Tap(Glyphs.Options, tr("Options"), tint = colours.muted, onClick = onHold)
  }
}

/** What one can do with a video. Comes up when it is held. [onSelect] is null where one can't choose several. */
@Composable
internal fun Options(video: Video, seen: Seen?, onClose: () -> Unit, onSend: () -> Unit, onShrink: () -> Unit, onSound: () -> Unit, onSelect: (() -> Unit)?, onFromStart: () -> Unit) {
  val context = LocalContext.current
  val delete = rememberDelete { onClose() }
  val hide = rememberHide(onClose)
  var gathering by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf(false) }
  if (gathering) return CollectionsOf(listOf(video), onClose)
  if (renaming) return RenameSheet(video, onClose)
  // On the phone and not out of sight, so that it is there again the next time
  val own = !video.far && !video.hidden && video.id == null
  Sheet("", onClose) { leave ->
    val hearts by App.app.hearts.flow.collectAsStateWithLifecycle()
    val later by App.app.later.flow.collectAsStateWithLifecycle()
    val settings by App.app.settings.flow.collectAsStateWithLifecycle()
    val known by App.app.posters.all.collectAsStateWithLifecycle()
    Column(Modifier.weight(1f, fill = false).scrolls()) {
      Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, bottom = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        Still(video, Modifier.width(Size.thumb).aspectRatio(16f / 9f), seen, corner = Corner.small)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
          Text(video.title, Modifier.semantics { heading() }, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
          Text(aboutFile(video), style = Type.caption, color = colours.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
      if (!video.hidden) Row(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        val each = Modifier.weight(1f)
        if (own) {
          Tile(Glyphs.Heart, tr("Favourite"), each, video.key in hearts, toggles = true) { App.app.heart(video) }
          Tile(Glyphs.Bookmark, tr("Later"), each, video.key in later, toggles = true) { App.app.later.change { if (video.key in it) it - video.key else listOf(video.key) + it } }
        }
        Tile(Glyphs.Cast, tr("On a TV"), each) { leave { onClose(); App.app.tv.ask(video) } }
        if (own) Tile(Glyphs.Share, tr("Share"), each) { leave { onClose(); share(context, listOf(video)) } }
        if (video.web) {
          if (Web.isWeb(video.address)) Tile(Glyphs.Download, tr("Download"), each) { leave { onClose(); App.app.wanted.value = video.address } }
          Tile(Glyphs.Share, tr("Share"), each) {
            leave {
              onClose()
              context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, video.address), null))
            }
          }
        }
      }
      if (settings.posters && Posters.isFilm(video)) {
        val key = Posters.keyOf(video)
        known[key]?.takeIf { it.text.isNotEmpty() }?.let { poster -> AboutIt(poster, { App.app.posters.wrong(key) }, Modifier.padding(horizontal = Space.l).padding(top = Space.s)) }
      }
      Does(tr("Play from the start"), Glyphs.Replay) { leave { onClose(); onFromStart() } }
      val done = seen?.done == true
      Does(if (done) tr("Mark as not watched") else tr("Mark as watched"), if (done) Glyphs.Hidden else Glyphs.Eye) {
        App.app.seen.change { all -> if (done) all - video.key else all + (video.key to (seen ?: Seen()).copy(positionMs = 0, durationMs = video.durationMs, at = System.currentTimeMillis(), done = true)) }
        leave(onClose)
      }
      if (video.web) Does(tr("Remove from recent links"), Glyphs.Close) {
        App.app.unlink(video)
        leave(onClose)
      }
      if (own) {
        Does(tr("Add to a collection"), Glyphs.Collection) { gathering = true }
        Does(tr("Make it private"), Glyphs.Finger) { hide(listOf(video)) }
        Does(tr("Rename"), Glyphs.Edit) { renaming = true }
        if (onSelect != null) Does(tr("Select more"), Glyphs.Done) { leave { onClose(); onSelect() } }
        Unfolds(tr("Convert and send"), Glyphs.Convert) {
          Does(tr("Make it smaller"), Glyphs.Shrink) { leave { onClose(); onShrink() } }
          Does(tr("Save only the sound"), Glyphs.Music) { leave { onClose(); onSound() } }
          Does(tr("Send to another phone"), Glyphs.Phone) { leave { onClose(); onSend() } }
        }
      }
      if (video.hidden) Does(tr("Move back to its folder"), Glyphs.Folder) {
        App.app.vault.giveBack(video)
        leave(onClose)
      }
      if (own || video.hidden) Does(tr("Delete"), Glyphs.Delete, ink = colours.error) { delete(listOf(video)) }
    }
  }
}

private fun aboutFile(video: Video): String {
  if (video.id != null) return video.address
  return listOfNotNull(
    brief(video.durationMs).takeIf { video.durationMs > 0 }, size(video.size).takeIf { video.size > 0 }, sharpness(video).ifEmpty { null }, "HDR".takeIf { video.hdr }, video.folder.ifEmpty { null }.takeIf { !video.hidden },
  ).listed()
}

/** How sharp a video is, as it stands on the box of a TV. */
internal fun sharpness(video: Video): String {
  val lines = minOf(video.width, video.height)
  val long = maxOf(video.width, video.height)
  return when {
    lines <= 0 -> ""
    long >= 7000 -> "8K"
    long >= 3600 -> "4K"
    long >= 2400 && lines >= 1300 -> "1440p"
    long >= 1900 -> "1080p"
    long >= 1200 -> "720p"
    else -> held("${lines}p")
  }
}

/** Whether Mira may look into every folder. Android's page for that is another app, so it is asked again each time one comes back. */
@Composable
internal fun rememberSeesAll(): Boolean {
  val context = LocalContext.current
  var may by remember { mutableStateOf(Library.mayLookEverywhere(context)) }
  LifecycleResumeEffect(Unit) {
    may = Library.mayLookEverywhere(context)
    onPauseOrDispose { }
  }
  return may
}

/** The page where Android asks whether the app may see all files. */
fun allFilesPage(packageName: String): Intent =
  Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))

/** The page where the permissions of this app are. */
fun appPage(packageName: String): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
