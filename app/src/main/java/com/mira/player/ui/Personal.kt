package com.mira.player.ui

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Folder
import com.mira.player.data.Places
import com.mira.player.data.Seen
import com.mira.player.data.Vault
import com.mira.player.data.Video
import com.mira.player.tr
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * What the camera and the messengers left on the phone. Their names say nothing, so they are a wall of pictures, by when they came.
 */

/** Where videos come from: the camera, or one of the messengers, however many folders that has. */
@Immutable
internal class Source(val name: String, val videos: List<Video>)

internal fun sourceOf(key: String, folder: String): String {
  val name = key.lowercase()
  return when {
    "whatsapp" in name -> "WhatsApp"
    "telegram" in name -> "Telegram"
    "instagram" in name -> "Instagram"
    "snapchat" in name -> "Snapchat"
    "screen" in name && "record" in name -> tr("Screen")
    else -> folder
  }
}

/** The one with the newest video first. */
internal fun sourcesOf(folders: List<Folder>): List<Source> = folders.groupBy { sourceOf(Places.keyOf(it.videos.first()), it.name) }
  .map { (name, some) -> Source(name, if (some.size == 1) some[0].videos else some.flatMap { it.videos }) }
  .sortedByDescending { one -> one.videos.maxOf { it.added } }

/** What stands in a wall: a name over a part of it, its first few pictures, of which one is large, or a single picture. */
internal sealed interface Brick {
  val key: String

  /** When the first of them came. */
  val at: Long

  class Name(val text: String, override val at: Long) : Brick {
    override val key get() = "name $text"
  }

  class Large(val videos: List<Video>) : Brick {
    override val key get() = "large ${videos[0].address}"
    override val at get() = videos[0].added
  }

  class One(val video: Video) : Brick {
    override val key get() = video.address
    override val at get() = video.added
  }
}

/** [columns] is how many pictures stand side by side. */
internal fun bricksOf(videos: List<Video>, columns: Int, today: LocalDate = LocalDate.now()): List<Brick> {
  val all = ArrayList<Brick>(videos.size + 24)
  videos.sortedByDescending { it.added }.groupBy { monthOf(it.added, today) }.forEach { (name, some) ->
    all += Brick.Name(name, some.first().added)
    // One large picture with two rows of small ones beside it, at the top of the wall only
    val first = 1 + (columns - 2) * 2
    val large = all.size == 1 && some.size >= first
    if (large) all += Brick.Large(some.take(first))
    some.drop(if (large) first else 0).forEach { all += Brick.One(it) }
  }
  return all
}

/** The first one is four times as large, and the others stand beside it. Every line fits to those of the pictures below. */
@Composable
private fun LargeFirst(videos: List<Video>, columns: Int, seen: Map<String, Seen>, onHold: (Video) -> Unit, onPlay: (Video) -> Unit) = Layout({
  videos.forEachIndexed { n, video -> WallCell(video, seen[video.key], large = n == 0, onHold = { onHold(video) }) { onPlay(video) } }
}) { parts, room ->
  val seam = Size.seam.roundToPx()
  // As the grid below cuts its width
  val free = room.maxWidth - seam * (columns - 1)
  val wide = IntArray(columns) { free / columns + if (it < free % columns) 1 else 0 }
  val left = IntArray(columns).also { all -> for (n in 1 until columns) all[n] = all[n - 1] + wide[n - 1] + seam }
  val small = wide[0]
  val high = small * 2 + seam
  val placed = parts.mapIndexed { n, part ->
    if (n == 0) return@mapIndexed Triple(part.measure(Constraints.fixed(wide[0] + seam + wide[1], high)), 0, 0)
    val column = 2 + (n - 1) % (columns - 2)
    Triple(part.measure(Constraints.fixed(wide[column], small)), left[column], (n - 1) / (columns - 2) * (small + seam))
  }
  layout(room.maxWidth, high + seam) { placed.forEach { (part, x, y) -> part.placeRelative(x, y) } }
}

/** A wall of all [videos]. */
@Composable
internal fun WallOf(videos: List<Video>, seen: Map<String, Seen>, state: LazyGridState, go: Go, title: String? = null, onBack: (() -> Unit)? = null, end: @Composable () -> Unit = {}, none: @Composable () -> Unit) = BoxWithConstraints {
  val columns = columnsOf(maxWidth, Size.still, Size.seam, 3)
  val bricks by produceState<List<Brick>?>(null, videos, columns) { value = withContext(Dispatchers.Default) { bricksOf(videos, columns) } }
  val some = bricks
  if (some == null) return@BoxWithConstraints Box(Modifier.fillMaxSize())
  val shift = if (title != null) 1 else 0
  Pictures(state, columns, Size.seam, androidx.compose.ui.unit.Dp.Hairline, title = title, onBack = onBack, end = end, says = { n -> some.getOrNull((n - shift).coerceAtLeast(0))?.let { monthOf(it.at) } }) {
    if (some.isEmpty()) whole("none") { Middle(none) }
    items(some, { it.key }, { if (it is Brick.One) GridItemSpan(1) else GridItemSpan(maxLineSpan) }, { it.javaClass }) { brick ->
      when (brick) {
        is Brick.Name -> Text(brick.text, Modifier.padding(start = Space.l, end = Space.l, top = if (brick === some.first()) Space.s else Space.xl, bottom = Space.m).semantics { heading() }, style = Type.title)
        is Brick.Large -> LargeFirst(brick.videos, columns, seen, go.hold) { go.play(it) }
        is Brick.One -> WallCell(brick.video, seen[brick.video.key], Modifier.animateItem(null, Motion.settle(), null).padding(bottom = Size.seam).aspectRatio(1f), onHold = { go.hold(brick.video) }) { go.play(brick.video) }
      }
    }
  }
}

private sealed interface Shelf {
  data object All : Shelf
  class From(val source: Source) : Shelf
  data object Folders : Shelf
  data object Private : Shelf
}

@Composable
internal fun PersonalTab(side: Side, seen: Map<String, Seen>, shut: Boolean, settled: Boolean, go: Go, onList: (LazyGridState) -> Unit) {
  if (shut) {
    // Not already asked for while one only swipes past
    if (settled) Locked(tr("Personal"), spacing(), null) { App.app.unlocked.value = true } else Box(Modifier.fillMaxSize())
    return
  }
  val parts = remember(side) {
    val sources = sourcesOf(side.folders)
    val more = sources.size > 2 || side.hearts.isNotEmpty() || side.wanted.isNotEmpty() || side.gathered.isNotEmpty() || side.goOn.isNotEmpty()
    buildList {
      add(Shelf.All)
      // With only one source, it is the same as all of them
      if (sources.size > 1) sources.take(if (more) 1 else 2).forEach { add(Shelf.From(it)) }
      if (more) add(Shelf.Folders)
      add(Shelf.Private)
    }
  }
  val state = rememberPagerState { parts.size }
  val lists = List(4) { rememberLazyGridState() }
  val scope = rememberCoroutineScope()
  SideEffect { onList(lists[state.currentPage.coerceIn(lists.indices)]) }
  val names = parts.mapIndexed { n, part ->
    n to when (part) {
      Shelf.All -> tr("All")
      is Shelf.From -> part.source.name
      Shelf.Folders -> tr("Folders")
      Shelf.Private -> tr("Private")
    }
  }
  Titled(
    titleOf(tr("Personal")), { goneIn(state, lists.take(parts.size), it) },
    actions = {
      if (LocalChosen.current != null) Round(Glyphs.Close, tr("Close")) { go.choose(null) } else Capsule {
        if (parts.getOrNull(state.targetPage).let { it == Shelf.All || it is Shelf.From } && side.all.isNotEmpty()) Tap(Glyphs.Done, tr("Select")) { go.choose(emptySet()) }
        Tap(Glyphs.Settings, tr("Settings"), onClick = go::settings)
      }
    },
    below = { OneOf(names, state.targetPage, at = { state.currentPage + state.currentPageOffsetFraction }) { n -> scope.launch { state.animateScrollToPage(n) } } },
  ) {
    HorizontalPager(state, Modifier.fillMaxSize()) { n ->
      OnPage(state, n) {
        when (val part = parts.getOrNull(n)) {
          Shelf.Folders -> PersonalFolders(side, lists[n], go)
          // The fingerprint is asked for where one stays, and not where one only swipes past
          Shelf.Private -> if (settled && state.settledPage == n) PrivateVideos(seen, lists[n], go) else Box(Modifier.fillMaxSize())
          is Shelf.From -> WallOf(part.source.videos, seen, lists[n], go) {}
          else -> WallOf(side.all, seen, lists[n], go) {
            Instead(Glyphs.Personal, tr("There is nothing personal here."), detail = tr("Videos from the camera and from messengers show up here, and any folder you choose."), action = tr("Choose folders"), onAction = go::places)
          }
        }
      }
    }
  }
}

@Composable
private fun PersonalFolders(side: Side, state: LazyGridState, go: Go) = BoxWithConstraints {
  val folders = remember(side) { side.folders.sortedByDescending { it.videos.maxOf(Video::added) } }
  Pictures(state, columnsOf(maxWidth - Space.xxl, Size.cell)) {
    items(folders, { it.id }, contentType = { "folder" }) { folder ->
      FolderTile(
        folder.name, videos(folder.videos.size), folder.videos, Modifier.padding(bottom = Space.xl).animateItem(null, Motion.settle(), null), signOf(Places.keyOf(folder.videos.first())), { open, close -> PlaceMenu(folder, open, close) },
      ) { go.folder(folder.id) }
    }
    val own = listOf(Triple(Mine.GO_ON, tr("Continue watching"), side.goOn), Triple(Mine.HEARTS, tr("Favourites"), side.hearts), Triple(Mine.LATER, tr("Watch later"), side.wanted)).filter { it.third.isNotEmpty() }
    if (own.isNotEmpty() || side.gathered.isNotEmpty()) across("collections") { Section(tr("Collections")) }
    items(own, { "own ${it.first}" }, contentType = { "folder" }) { (which, name, some) -> FolderTile(name, videos(some.size), some, Modifier.padding(bottom = Space.xl)) { go.mine(which) } }
    items(side.gathered, { "one ${it.name}" }, contentType = { "folder" }) { one -> FolderTile(one.name, videos(one.videos.size), one.videos, Modifier.padding(bottom = Space.xl)) { go.collection(one.name) } }
    across("more") { Grouped { Goes(tr("Choose folders"), tr("What belongs here, and what doesn't"), Glyphs.Folder, onClick = go::places) } }
  }
}

/** Those that were put behind the fingerprint. */
@Composable
internal fun PrivateVideos(seen: Map<String, Seen>, state: LazyGridState, go: Go) {
  val unlocked by App.app.unlocked.collectAsStateWithLifecycle()
  if (!unlocked) return Locked(tr("Private videos"), spacing(), null) { App.app.unlocked.value = true }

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
  BoxWithConstraints {
    Pictures(state, columnsOf(maxWidth - Space.xxl, Size.cell)) {
      if (shut) across("code") { NeedsCode() }
      if (videos.isEmpty() && !shut) {
        across("nothing") {
          if (!looked) {
            CardBones(2, 2)
          } else {
            Middle {
              if (!Vault.mayMove(context)) {
                Instead(
                  Glyphs.Lock, tr("Mira isn't allowed to open the private folder."), detail = tr("Android calls it “access to all files”. Without it, videos can't be put out of sight."), action = tr("Open settings"),
                ) { runCatching { context.startActivity(if (Build.VERSION.SDK_INT >= 30) allFilesPage(context.packageName) else appPage(context.packageName)) } }
              } else {
                Instead(Glyphs.Finger, tr("Nothing is private yet."), detail = tr("Hold a video and choose “Make it private”. It then only shows up here."))
              }
            }
          }
        }
      }
      items(videos, { it.address }, contentType = { "card" }) { video ->
        VideoCard(video, seen[video.key], Modifier.padding(bottom = Space.l).animateItem(null, Motion.settle(), null), size(video.size), { go.hold(video) }) { go.play(video, videos) }
      }
      if (looked && !shut && Vault.mayMove(context)) across("encryption") { Column { Spacer(Modifier.fillMaxWidth().padding(top = Space.s)); Encryption() } }
    }
  }
}
