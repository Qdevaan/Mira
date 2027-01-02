package com.mira.player.ui

import android.content.ClipboardManager
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.FileKind
import com.mira.player.data.IsPage
import com.mira.player.data.Links
import com.mira.player.data.Loadable
import com.mira.player.data.Many
import com.mira.player.data.Offerings
import com.mira.player.data.Pages
import com.mira.player.data.Seen
import com.mira.player.data.Trouble
import com.mira.player.data.Video
import com.mira.player.data.Web
import com.mira.player.loading.Download
import com.mira.player.loading.Fetch
import com.mira.player.loading.Stage
import com.mira.player.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where one begins to look for something. It doesn't remember who asked for what. */
internal const val WEB = "https://duckduckgo.com/"

/**
 * Everything that comes from the internet: a field for a new link, what is on its way, and what is there already. [onBrowse] opens a page in
 * the app's own browser.
 */
@Composable
internal fun LinkPage(seen: Map<String, Seen>, state: LazyGridState, go: Go, onBrowse: (String) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val focus = LocalFocusManager.current
  val all = App.app.downloads
  val recent by App.app.links.flow.collectAsStateWithLifecycle()
  val wanted by App.app.wanted.collectAsStateWithLifecycle()
  val downloads by all.all.collectAsStateWithLifecycle()
  val now by all.now.collectAsStateWithLifecycle()
  val videos by App.app.library.videos.collectAsStateWithLifecycle()
  var typed by rememberSaveable { mutableStateOf("") }
  var trouble by remember { mutableStateOf<String?>(null) }

  /** An address that can't be downloaded, but may play. */
  var plays by remember { mutableStateOf<String?>(null) }
  var checking by remember { mutableStateOf<Job?>(null) }

  /** The same, for when Android makes the screen anew in the meantime. */
  var asks by rememberSaveable { mutableStateOf(false) }

  // What lies over the page
  var opened by remember { mutableStateOf<String?>(null) }
  var removing by remember { mutableStateOf<Download?>(null) }
  var forgetting by remember { mutableStateOf(false) }
  var held by remember { mutableStateOf<Video?>(null) }
  var only by rememberSaveable { mutableStateOf<FileKind?>(null) }

  fun change(text: String) {
    checking?.cancel()
    checking = null
    asks = false
    typed = text
    trouble = null
    plays = null
  }

  /** Looks what is there. A page is shown, because only the page itself knows where its video is. */
  fun take(text: String) {
    change(text.trim())
    // Otherwise the keyboard is still there when one comes back
    focus.clearFocus()
    val links = Links.many(text)
    val open = links.filterNot(Pages::isClosed)
    val one = open.singleOrNull()
    when {
      text.isBlank() -> trouble = tr("Nothing was copied yet.")
      text.trim().startsWith("magnet:", ignoreCase = true) -> trouble = tr("This link is for a torrent app. Mira loads files that a server has.")
      links.isEmpty() -> trouble = tr("This isn't a link. It has to begin with something like https://")
      open.isEmpty() -> trouble = tr("YouTube keeps its videos to itself, so Mira can't download them.")
      one == null -> {
        typed = ""
        App.app.listed.value = Many(open.map { Loadable.of(it) })
      }
      // There is no end to download to
      !Web.isWeb(one) -> {
        typed = ""
        go.play(App.app.link(one))
      }
      Pages.isOne(one) && !Links.isMedia(one) -> {
        typed = ""
        onBrowse(one)
      }
      else -> {
        typed = one
        asks = true
        checking = scope.launch {
          try {
            App.app.offered.value = withContext(Dispatchers.IO) { Offerings.of(one, Build.VERSION.SDK_INT >= 34) }
            typed = ""
          } catch (stopped: CancellationException) {
            throw stopped
          } catch (page: IsPage) {
            typed = ""
            onBrowse(one)
          } catch (failed: Exception) {
            trouble = Fetch.why(failed)
            plays = one.takeIf { failed is Trouble && Links.isMedia(one) }
          }
          asks = false
          checking = null
        }
      }
    }
  }

  LaunchedEffect(Unit) { if (asks && checking == null) take(typed) }
  LaunchedEffect(wanted) {
    val text = wanted ?: return@LaunchedEffect
    App.app.wanted.value = null
    // The field, and what comes of the link, are at the top. In a coroutine of its own, because this one ends now
    scope.launch { state.scrollToItem(0) }
    if (text.isNotEmpty()) take(text)
  }

  /** Once more, from where it came. */
  fun again(one: Download) {
    if (one.page != null && !one.blind) onBrowse(one.page) else take(one.address)
  }

  val known = remember(videos) { videos?.associateBy { it.address } }
  fun open(one: Download) {
    if (one.what.plays) go.play(known?.get(one.saved) ?: App.app.library.outside(Uri.parse(one.saved))) else openFile(context, one)
  }

  val going = remember(downloads) { downloads.filter { it.stage != Stage.DONE }.sortedWith(compareBy({ RANK[it.stage.ordinal] }, { it.order })) }
  val first = going.firstOrNull { it.stage == Stage.LOADING || it.stage == Stage.JOINING }
  val done = remember(downloads) { downloads.filter { it.stage == Stage.DONE }.sortedByDescending { it.at } }
  val kinds = remember(done) { done.groupingBy { it.what }.eachCount().toList().sortedByDescending { it.second }.map { it.first } }
  val shown = remember(done, only) { done.filter { only == null || it.what == only }.ifEmpty { done } }
  val works = going.count { it.stage == Stage.LOADING || it.stage == Stage.JOINING || it.stage == Stage.WAITING }
  val rests = going.count { it.stage == Stage.PAUSED }

  Titled(tr("Downloads"), { state.gone(it) }, {
    if (works > 1 || rests > 1) {
      Capsule {
        if (works > 1) Tap(Glyphs.Pause, tr("Pause all")) { all.pauseAll(null) } else Tap(Glyphs.Play, tr("Resume all"), onClick = all::goOnAll)
        Tap(Glyphs.Settings, tr("Settings"), onClick = go::settings)
      }
    } else {
      Round(Glyphs.Settings, tr("Settings"), onClick = go::settings)
    }
  }) {
    Rows(state) {
      whole("field") {
        Column(Modifier.padding(horizontal = Space.l).padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.l)) {
          val busy = checking != null
          Field(
            typed, tr("Paste any link"), icon = Glyphs.Link, clears = !busy, keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            actions = KeyboardActions { take(typed) },
            end = {
              if (busy) Ring(-1f, Glyphs.Close, tr("Stop"), true) { change(typed) } else if (typed.isNotEmpty()) Round(Glyphs.Download, tr("Download"), ground = colours.pill, ink = colours.onPill) { take(typed) } else Solid(tr("Paste"), high = Size.touch) {
                // Only when asked: Android tells everyone when an app looks there
                take(context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty())
              }
            },
            onChange = ::change,
          )
          trouble?.let { text ->
            Column(Modifier.padding(horizontal = Space.xs).semantics { liveRegion = LiveRegionMode.Polite }) {
              Text(text, style = Type.label, color = colours.error)
              plays?.let { address -> CompositionLocalProvider(LocalEdge provides Dp.Hairline) { Quiet(tr("Play it instead")) { change(""); go.play(App.app.link(address)) } } }
            }
          }
          Doors(listOf("") + Pages.KNOWN.map { it.first }, Logos::of, { if (it.isEmpty()) tr("Look on the web") else tr("Open {0}", it) }) { name -> onBrowse(Pages.KNOWN.firstOrNull { it.first == name }?.second ?: WEB) }
        }
      }
      items(going, { "download " + it.id }, contentType = { if (it === first) "card" else "going" }) { one ->
        val moves = Modifier.animateItem(null, Motion.settle(), null)
        if (one === first) GoingCard(one, now[one.id], moves) { opened = one.id } else GoingRow(one, now[one.id], if (one.stage == Stage.WAITING) going.filter { it.stage == Stage.WAITING }.indexOf(one) else 0, moves) { opened = one.id }
      }
      if (done.isNotEmpty()) whole("done") {
        Column {
          Section(tr("Finished"), done.size.takeIf { it > SOME })
          // A filter for three things would only be in the way
          if (kinds.size > 1 && done.size > MANY) OneOf<FileKind?>(listOf(null to tr("All")) + kinds.take(4).map { it to nameOf(it) }, only?.takeIf { it in kinds }, Modifier.padding(bottom = Space.s)) { only = it }
        }
      }
      items(shown, { "download " + it.id }, contentType = { "done" }) { one -> DoneRow(one, known?.get(one.saved), Modifier.animateItem(null, Motion.settle(), null), { open(one) }) { opened = one.id } }
      if (done.size > SOME) whole("forget") { Quiet(tr("Clear the history"), Modifier.wrapContentWidth(Alignment.Start), ink = colours.muted) { forgetting = true } }
      if (downloads.isEmpty() && recent.isEmpty()) whole("none") { Middle { Instead(Glyphs.Download, tr("Nothing downloaded yet"), detail = tr("Videos, music, documents: anything that has a link.")) } }
      if (recent.isNotEmpty()) whole("recent") { Section(tr("Recent links")) }
      items(recent, { it.address }, contentType = { "link" }) { link ->
        val video = link.video(seen[link.address]?.durationMs ?: 0)
        VideoRow(video, seen[video.key], onHold = { held = video }) { go.play(App.app.link(link.address)) }
      }
    }
  }

  downloads.firstOrNull { it.id == opened }?.let { one ->
    DownloadSheet(
      one, known?.get(one.saved), now[one.id], going.firstOrNull { it.stage == Stage.WAITING }?.id == one.id, { opened = null }, onPage = onBrowse, onAgain = { again(one) }, onOpen = { open(one) },
    ) { removing = one }
  }
  removing?.let { one -> Removing(one) { removing = null } }
  if (forgetting) Question(tr("Clear the history?"), { forgetting = false }, tr("Clear"), {
    all.forget()
    forgetting = false
  }, tr("Keep it")) { Text(tr("The files stay on your phone.")) }
  held?.let { video -> Options(video, seen[video.key], { held = null }, onSend = {}, onShrink = {}, onSound = {}, onSelect = null) { go.play(App.app.link(video.address)) } }
}

/** What is finished can stay on the phone. What isn't goes, with all that is there of it. */
@Composable
private fun Removing(one: Download, onClose: () -> Unit) {
  if (one.stage != Stage.DONE) return Question(tr("Stop this download?"), onClose, tr("Stop it"), {
    App.app.downloads.remove(one.id)
    onClose()
  }, tr("Keep it"), final = true) { Text(tr("What is there of “{0}” already is deleted.", one.name)) }
  var too by remember(one.id) { mutableStateOf(false) }
  Question(tr("Clear this from the list?"), onClose, if (too) tr("Delete") else tr("Clear"), {
    App.app.downloads.remove(one.id, too)
    onClose()
  }, tr("Keep it"), final = too) {
    Quoted(if (too) tr("“{0}” is deleted from your phone.", one.name) else tr("“{0}” stays on your phone.", one.name))
    Choice(tr("Only clear the list"), chosen = !too) { too = false }
    Choice(tr("Delete the file too"), chosen = too) { too = true }
  }
}

/** In which order what isn't finished stands there, by [Stage]: first what moves, then what waits, and at the end what needs somebody. */
private val RANK = IntArray(Stage.entries.size).apply {
  this[Stage.JOINING.ordinal] = 0
  this[Stage.LOADING.ordinal] = 0
  this[Stage.WAITING.ordinal] = 1
  this[Stage.PAUSED.ordinal] = 2
  this[Stage.FAILED.ordinal] = 2
}

/** From so many on, one may want to empty the list, and from so many on, to see only a part of it. */
private const val SOME = 3
private const val MANY = 8
