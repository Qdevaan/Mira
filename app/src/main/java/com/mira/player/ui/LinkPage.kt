package com.mira.player.ui

import android.content.ClipboardManager
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.IsPage
import com.mira.player.data.Links
import com.mira.player.data.Offerings
import com.mira.player.data.Pages
import com.mira.player.data.Seen
import com.mira.player.data.Trouble
import com.mira.player.data.Video
import com.mira.player.loading.Download
import com.mira.player.loading.Fetch
import com.mira.player.loading.Stage
import com.mira.player.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything that comes from the internet: a field for a new link, what is on its way, and what came before. As one of the tabs it has no
 * way back. [onBrowse] opens a page with a video in it, [onChoose] asks what of a video one wants.
 */
@Composable
internal fun LinkPage(seen: Map<String, Seen>, onBrowse: (String) -> Unit, onChoose: () -> Unit, onPlay: (Video) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val focus = LocalFocusManager.current
  val recent by App.app.links.flow.collectAsStateWithLifecycle()
  var typed by rememberSaveable { mutableStateOf("") }
  var trouble by remember { mutableStateOf<String?>(null) }

  /** What is there can't be downloaded, and asking again won't change that. */
  var never by remember { mutableStateOf(false) }
  var checking by remember { mutableStateOf<Job?>(null) }
  var held by remember { mutableStateOf<Video?>(null) }
  val wanted by App.app.wanted.collectAsStateWithLifecycle()
  val downloads by App.app.downloads.all.collectAsStateWithLifecycle()
  val now by App.app.downloads.now.collectAsStateWithLifecycle()
  val videos by App.app.library.videos.collectAsStateWithLifecycle()
  var looking by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf<Download?>(null) }
  var forgetting by remember { mutableStateOf(false) }

  fun change(text: String) {
    typed = text
    trouble = null
    never = false
    checking?.cancel()
    checking = null
    looking = false
  }

  fun address(): String? {
    trouble = null
    // Otherwise the keyboard is still there when one comes back
    focus.clearFocus()
    return Links.find(typed) ?: null.also { trouble = tr("This isn't a link. It has to begin with something like https://") }
  }

  /** Asks what can be downloaded there. If it is a page, one sees it, because only the page itself knows where its video is. */
  fun load() {
    val address = address() ?: return
    if (Pages.isClosed(address)) {
      trouble = tr("YouTube keeps its videos to itself, so Mira can't download them.")
      never = true
      App.app.wanted.value = null
      return
    }
    if (Pages.isOne(address) && !Links.isMedia(address)) {
      App.app.wanted.value = null
      return onBrowse(address)
    }
    looking = true
    App.app.offered.value = null
    checking = scope.launch {
      try {
        App.app.offered.value = withContext(Dispatchers.IO) { Offerings.of(address, Build.VERSION.SDK_INT >= 34) }
      } catch (stopped: CancellationException) {
        throw stopped
      } catch (page: IsPage) {
        App.app.wanted.value = null
        return@launch onBrowse(address)
      } catch (failed: Exception) {
        trouble = Fetch.why(failed)
        never = failed is Trouble
      }
      checking = null
      looking = false
      // Not before: turning the phone in the meantime makes this page anew, which then has to know
      App.app.wanted.value = null
      if (App.app.offered.value != null) onChoose()
    }
  }

  val place = rememberLazyGridState()
  LaunchedEffect(wanted) {
    val link = wanted ?: return@LaunchedEffect
    // The field, and what comes of the link, are at the top. A coroutine of its own, because this one ends as soon as the link is taken
    scope.launch { place.scrollToItem(0) }
    App.app.offered.value = null
    if (link.isEmpty()) {
      App.app.wanted.value = null
    } else {
      change(link)
      load()
    }
  }

  fun go() {
    val address = address() ?: return
    if (Pages.isOne(address) && !Links.isMedia(address)) return onBrowse(address)
    checking = scope.launch {
      val found = withContext(Dispatchers.IO) { Links.check(address) }
      checking = null
      if (found == null) onPlay(App.app.link(address)) else if (found == tr(Links.PAGE)) onBrowse(address) else trouble = found
    }
  }

  /** Once more, from where it came. */
  fun again(one: Download) {
    if (one.page != null) onBrowse(one.page) else App.app.wanted.value = one.address
  }

  val going = downloads.filter { it.stage != Stage.DONE }
  val done = remember(downloads) { downloads.filter { it.stage == Stage.DONE }.sortedByDescending { it.at } }
  val known = remember(videos) { videos?.associateBy { it.address } }
  Rows(place) {
    whole("field") {
      Column(Modifier.padding(horizontal = Space.l).padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        val busy = checking != null
        val empty = typed.isEmpty()
        Field(
          typed, tr("Address of a video"), icon = Glyphs.Link, keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), actions = KeyboardActions { go() },
          end = {
            if (empty) Round(Glyphs.Paste, tr("Paste"), Modifier.padding(end = Space.xs), ground = colours.accent, ink = colours.onAccent) {
              // Only when asked: Android tells everyone when an app looks there
              val text = context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
              change(Links.find(text) ?: text.trim())
              if (text.isBlank()) trouble = tr("Nothing was copied yet.")
            }
          },
          onChange = ::change,
        )
        AnimatedVisibility(!empty, enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(tween(Motion.NORMAL)), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.NORMAL))) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Loads(tr("Play"), if (busy && !looking) -1f else null, tr("Checking the link"), Modifier.weight(1f), Glyphs.Play, enabled = !busy && typed.isNotBlank(), onClick = ::go)
            Loads(tr("Download"), if (looking) -1f else null, tr("Checking what is available"), Modifier.weight(1f), Glyphs.Download, enabled = !busy && !never && typed.isNotBlank(), plays = true, onClick = ::load)
          }
        }
        // What went wrong stands in the place of the hint, so that nothing moves under a finger
        Box(Modifier.padding(horizontal = Space.s)) {
          val wrong = trouble
          Text(
            tr("Works with posts, pages with a video, video files and streams. Or tap “Share” in any app and choose Mira."),
            if (wrong == null) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}, style = Type.label, color = colours.muted,
          )
          if (wrong != null) Text(wrong, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.label, color = colours.error)
        }
        Doors(Pages.KNOWN.map { it.first }, Logos::of, { tr("Open {0}", it) }, Modifier.padding(top = Space.s)) { name -> onBrowse(Pages.KNOWN.first { it.first == name }.second) }
      }
    }
    if (going.isNotEmpty()) whole("going") { Section(tr("On the way"), going.size) }
    items(going, { "download " + it.id }) { one ->
      GoingRow(one, now[one.id], { if (one.stage == Stage.PAUSED || one.stage == Stage.FAILED) App.app.downloads.goOn(one.id) else App.app.downloads.pause(one.id) }) { removing = one }
    }
    if (done.isNotEmpty()) whole("done") { Section(tr("Downloaded"), done.size) }
    items(done, { "download " + it.id }) { one ->
      DoneRow(one, known?.get(one.saved), one.page?.let { page -> { onBrowse(page) } }, { again(one) }, { removing = one }) { onPlay(known?.get(one.saved) ?: App.app.library.outside(Uri.parse(one.saved))) }
    }
    if (done.size > SOME) whole("forget") { Quiet(tr("Clear the history"), Modifier.wrapContentWidth(Alignment.Start)) { forgetting = true } }
    if (downloads.isEmpty()) whole("none") { Instead(Glyphs.Download, tr("Nothing downloaded yet."), detail = tr("Everything you download is listed here.")) }
    if (recent.isNotEmpty()) whole("recent") { Section(tr("Recent links"), recent.size) }
    items(recent, { it.address }) { link ->
      val video = link.video(seen[link.address]?.durationMs ?: 0)
      VideoRow(video, seen[video.key], onHold = { held = video }) { onPlay(App.app.link(link.address)) }
    }
  }
  removing?.takeIf { it.stage == Stage.DONE }?.let { one ->
    var too by remember(one.id) { mutableStateOf(false) }
    Question(tr("Clear this from the list?"), { removing = null }, if (too) tr("Delete") else tr("Clear"), {
      App.app.downloads.remove(one.id, too)
      removing = null
    }, tr("Keep it"), final = too) {
      Quoted(if (too) tr("“{0}” is deleted from your phone.", one.name) else tr("“{0}” stays on your phone.", one.name))
      Choice(tr("Only clear the list"), chosen = !too) { too = false }
      Choice(tr("Delete the file too"), chosen = too) { too = true }
    }
  }
  removing?.takeIf { it.stage != Stage.DONE }?.let { one ->
    Question(tr("Stop this download?"), { removing = null }, tr("Stop it"), {
      App.app.downloads.remove(one.id)
      removing = null
    }, tr("Keep it"), final = true) { Text(tr("What is there of “{0}” already is deleted.", one.name)) }
  }
  if (forgetting) Question(tr("Clear the history?"), { forgetting = false }, tr("Clear"), {
    App.app.downloads.forget()
    forgetting = false
  }, tr("Keep it")) { Text(tr("The files stay on your phone.")) }
  held?.let { video -> Options(video, seen[video.key], { held = null }, onSend = {}, onShrink = {}) { onPlay(App.app.link(video.address)) } }
}

/** From so many on, one may want to empty the list. */
private const val SOME = 3
