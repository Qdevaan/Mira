package com.mira.player.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mira.player.App
import com.mira.player.data.FileKind
import com.mira.player.data.Finds
import com.mira.player.data.Links
import com.mira.player.data.Loadable
import com.mira.player.data.Many
import com.mira.player.data.Offering
import com.mira.player.data.Offerings
import com.mira.player.data.Pages
import com.mira.player.data.Sight
import com.mira.player.data.Web
import com.mira.player.listed
import com.mira.player.loading.Fetch
import com.mira.player.tr
import com.mira.player.trn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app's own browser: only here, only for the page one opened, and gone with it. Whoever signs in does so with the page itself. */
internal object Browser {
  /** Null if the phone's part for showing web pages is missing or just being renewed. */
  @SuppressLint("SetJavaScriptEnabled")
  fun make(context: Context): WebView? = runCatching {
    WebView(context).apply {
      settings.apply {
        // These pages are nothing but script
        javaScriptEnabled = true
        domStorageEnabled = true
        // The video that is on the page should begin by itself, as in any browser, so that one needn't look for its button
        mediaPlaybackRequiresUserGesture = false
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        // Nothing of the phone, and no other windows
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        setSupportMultipleWindows(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      }
      CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
    }
  }.getOrNull()

  /** Signs out everywhere. */
  fun forget() {
    runCatching {
      CookieManager.getInstance().apply {
        removeAllCookies(null)
        flush()
      }
      WebStorage.getInstance().deleteAllData()
    }
  }
}

/** What a finger rests on: a link, a picture, or a picture with a link. */
private class Pressed(val link: String?, val picture: String?)

/** What is said above the address for a moment. */
private sealed interface Word {
  data object Found : Word
  class Begun(val name: String) : Word
  class Wrong(val text: String) : Word
}

/** An address without the moment at which the video is to begin. */
private fun String.bare() = substringBefore('#')

/** "4 videos, 2 files" */
private fun countOf(some: List<Loadable>): String {
  val videos = some.count { it.kind == FileKind.VIDEO }
  val others = some.size - videos
  return listOfNotNull(videos(videos).takeIf { videos > 0 }, trn(others, "1 file", "{0} files").takeIf { others > 0 }).listed()
}

/**
 * A page of the web as it is. What Mira finds on it can be downloaded: the video one looks at, and all files the page shows or leads to.
 * [times] is how often somebody asked for a page so far, and [onDownloads] leads to where the files are.
 */
@Composable
internal fun BrowsePage(address: String, times: Int, onBack: () -> Unit, onDownloads: () -> Unit) {
  val context = LocalContext.current
  val life = LocalLifecycleOwner.current.lifecycle
  val scope = rememberCoroutineScope()
  fun script(name: String) = context.assets.open("page/$name.js").use { it.readBytes().decodeToString() }
  val looks = remember { script("look") }
  val lists = remember { script("all") }
  val finds = remember { Finds() }
  var again by remember { mutableIntStateOf(0) }
  val web = remember(again) { Browser.make(context) }
  var here by remember { mutableStateOf(address) }
  var part by remember { mutableFloatStateOf(0f) }
  var look by remember { mutableStateOf<Sight?>(null) }
  var files by remember { mutableStateOf(emptyList<Loadable>()) }

  /** The page asked for a video. That may be long after it was shown, and nothing else on it has to change with it. */
  var asked by remember { mutableStateOf(false) }

  /** Why there is no page. */
  var wrong by remember { mutableStateOf<String?>(null) }
  var asking by remember { mutableStateOf<Job?>(null) }
  var word by remember { mutableStateOf<Word?>(null) }
  var writing by remember { mutableStateOf(address == WEB) }
  var choosing by remember { mutableStateOf(false) }
  var pressed by remember { mutableStateOf<Pressed?>(null) }

  fun to(there: String) {
    writing = false
    wrong = null
    web?.loadUrl(there)
  }

  BackHandler { if (web?.canGoBack() == true && wrong == null) web.goBack() else onBack() }

  // Only while one looks at it. In the background, the page rests too
  LaunchedEffect(web) {
    if (web == null) return@LaunchedEffect
    life.repeatOnLifecycle(Lifecycle.State.STARTED) {
      web.onResume()
      try {
        var round = 0
        while (true) {
          delay(LOOK_MS)
          web.evaluateJavascript(looks) { answer -> Sight.read(answer)?.let { look = it } }
          // A page may have a thousand links
          if (round++ % 3 == 0) web.evaluateJavascript(lists) { answer -> scope.launch { withContext(Dispatchers.Default) { Loadable.read(answer) }.let { new -> if (new != files) files = new } } }
          asked = finds.any
        }
      } finally {
        // It may be gone already
        runCatching {
          web.evaluateJavascript(REST, null)
          web.onPause()
        }
      }
    }
  }

  val there = look?.let { it.source.isNotEmpty() || asked || it.others.isNotEmpty() } == true
  val some = remember(files) { files.filter { it.kind != FileKind.PICTURE } }
  val pictures = remember(files) { files.filter { it.kind == FileKind.PICTURE } }

  /** Whether there is more than the video one looks at, which is one of them too. */
  val more = remember(some, look) { some.size > 1 || some.any { one -> (look?.others.orEmpty() + look?.source.orEmpty()).none { it.bare() == one.address.bare() } } }
  val found = there || some.isNotEmpty()
  // Who asks for the same page again wants to hear again what is on it
  val first = remember { times }
  LaunchedEffect(times) { if (times != first && here.bare() != address.bare()) to(address) }
  LaunchedEffect(found, here, times) { if (found) word = Word.Found else if (word == Word.Found) word = null }
  LaunchedEffect(word) {
    if (word == null) return@LaunchedEffect
    delay(SAID_MS)
    word = null
  }

  // What one began from here
  val downloads by App.app.downloads.all.collectAsStateWithLifecycle()
  val before = remember { App.app.downloads.all.value.mapTo(HashSet()) { it.id } }
  LaunchedEffect(downloads) {
    val new = downloads.filter { before.add(it.id) }
    if (new.isNotEmpty()) word = Word.Begun(new.singleOrNull()?.name ?: trn(new.size, "1 file", "{0} files"))
  }

  fun offer(what: () -> Offering) {
    word = null
    asking?.cancel()
    asking = scope.launch {
      try {
        App.app.offered.value = withContext(Dispatchers.IO) { what() }
      } catch (stopped: CancellationException) {
        throw stopped
      } catch (failed: Exception) {
        word = Word.Wrong(Fetch.why(failed))
      }
      asking = null
    }
  }

  /** The same as if one had tapped it: the page's own server gets it asked from the page. */
  fun file(link: String) {
    if (Web.isWeb(link)) offer {
      Web.belongs(link, here, web?.settings?.userAgentString)
      Offerings.of(link, Build.VERSION.SDK_INT >= 34)
    } else {
      word = Word.Wrong(tr("The page keeps this file to itself."))
    }
  }

  fun list(all: List<Loadable>) {
    val agent = web?.settings?.userAgentString
    all.distinctBy { Pages.host(it.address) }.forEach { Web.belongs(it.address, here, agent) }
    App.app.listed.value = Many(all, here)
  }

  fun download() {
    val now = look
    val ways = listOf(there, if (there) more else some.isNotEmpty(), pictures.isNotEmpty() && !there && some.isEmpty()).count { it }
    if (ways > 1) choosing = true else if (there && now != null) offer { finds.offer(now, Build.VERSION.SDK_INT >= 34) } else if (some.isNotEmpty()) list(some) else if (pictures.isNotEmpty()) list(pictures)
  }

  Column(Modifier.fillMaxSize().background(colours.background).imePadding()) {
    Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
    Box(Modifier.weight(1f).fillMaxWidth()) {
      if (web == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Instead(Glyphs.Error, tr("This phone can't show web pages right now."), detail = tr("Look for an update of “Android System WebView” or Chrome in the Play Store."), action = tr("Try again")) { again++ }
        }
      } else {
        AndroidView(
          {
            web.apply {
              webViewClient = object : WebViewClient() {
                // Not on the main thread
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                  if (request.method == "GET") finds.ask(request.url.toString())
                  return null
                }

                // No page opens other apps from here
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !Web.isWeb(request.url.toString())

                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                  if (url != here) {
                    files = emptyList()
                    word = null
                  }
                  here = url
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                  if (!request.isForMainFrame) return
                  if (error.errorCode == ERROR_HOST_LOOKUP && Fetch.isOnline()) wrong = tr("This address can't be found. Check it, and your connection.")
                  else if (error.errorCode in setOf(ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_TIMEOUT, ERROR_IO)) wrong = tr("No connection. Try again when you are online.")
                }

                @SuppressLint("WebViewClientOnReceivedSslError")
                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                  handler.cancel()
                  if (error.url == view.url || error.url == here) wrong = tr("Nobody can say for sure whose page this is, so Mira didn't open it.")
                }

                // Android ended it, such as when it ran out of memory. Without this, it would take the app with it
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                  onBack()
                  return true
                }
              }
              webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, progress: Int) {
                  part = progress / 100f
                }
              }
              // A file instead of a page
              setDownloadListener { url, _, _, _, _ -> file(url) }
              setOnLongClickListener {
                val hit = hitTestResult
                when (hit.type) {
                  WebView.HitTestResult.SRC_ANCHOR_TYPE -> pressed = Pressed(hit.extra, null)
                  WebView.HitTestResult.IMAGE_TYPE -> pressed = Pressed(null, hit.extra)
                  // Where the picture leads to has to be asked for
                  WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> requestFocusNodeHref(Handler(Looper.getMainLooper()) { told ->
                    pressed = Pressed(told.data.getString("url"), told.data.getString("src") ?: hit.extra)
                    true
                  }.obtainMessage())
                  else -> return@setOnLongClickListener false
                }
                true
              }
              loadUrl(address)
            }
          },
          Modifier.fillMaxSize(),
          onRelease = {
            it.stopLoading()
            it.destroy()
          },
        )
        wrong?.let { text ->
          Box(Modifier.fillMaxSize().background(colours.background), contentAlignment = Alignment.Center) { Instead(Glyphs.Error, text, action = tr("Try again")) { to(here) } }
        }
      }
      androidx.compose.animation.AnimatedVisibility(part < 1f && web != null && wrong == null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(Motion.QUICK)), exit = fadeOut(tween(Motion.SLOW))) { Progress(part, rest = Color.Transparent) }
      Bubble(word, look?.name?.takeIf { there && some.isEmpty() && it.isNotBlank() } ?: if (some.isNotEmpty()) countOf(some) else tr("A video"), asking != null, Modifier.align(Alignment.BottomCenter), { word = null }, ::download, onDownloads)
    }
    Row(
      Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = Space.l, vertical = Space.s),
      horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
      if (writing) {
        Address(if (here.startsWith(WEB)) "" else here, { writing = false }) { text -> to(Links.find(text) ?: text.trim().takeIf { SITE.matches(it) }?.let { "https://$it" } ?: "$WEB?q=${Uri.encode(text.trim())}") }
      } else {
        Row(Modifier.weight(1f).height(Size.dock).lies(Radius.play).clip(Radius.play).padding(horizontal = Space.s), verticalAlignment = Alignment.CenterVertically) {
          Tap(Glyphs.Close, tr("Close the page"), onClick = onBack)
          Box(Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = tr("Write an address"), role = Role.Button) { writing = true }, contentAlignment = Alignment.Center) {
            Text(Pages.nameOf(here).ifEmpty { here }, Modifier.padding(horizontal = Space.xs).semantics { heading() }, style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Tap(Glyphs.Replay, tr("Load again")) { if (web == null) again++ else if (wrong != null) to(here) else web.reload() }
        }
        Box {
          val ready = found || pictures.isNotEmpty()
          Box(
            Modifier.size(Size.dock).magnetic().then(if (found) Modifier.background(colours.pill, Radius.play) else Modifier.lies(Radius.play)).clip(Radius.play).clickable(ready && asking == null, role = Role.Button, onClick = ::download)
              .semantics { if (!ready) stateDescription = tr("Nothing found yet") },
            contentAlignment = Alignment.Center,
          ) {
            val ink = if (found) colours.onPill else if (ready) colours.text else colours.faint
            if (asking != null) Turning(ink)
            Icon(Glyphs.Download, tr("Download"), Modifier.size(Size.icon), tint = ink)
          }
          Menu(choosing, { choosing = false }) {
            if (there) MenuRow(tr("This video"), Glyphs.Movie) {
              choosing = false
              look?.let { now -> offer { finds.offer(now, Build.VERSION.SDK_INT >= 34) } }
            }
            if (some.isNotEmpty()) MenuRow(countOf(some), Glyphs.File) {
              choosing = false
              list(some)
            }
            if (pictures.isNotEmpty()) MenuRow(trn(pictures.size, "1 picture", "{0} pictures"), Glyphs.Poster) {
              choosing = false
              list(pictures)
            }
          }
        }
      }
    }
  }
  pressed?.let { on -> PressedSheet(on, { pressed = null }, ::file, ::to) }
}

/** What Mira found, what begins, or what went wrong, for a moment above the address. A push downwards takes it away. */
@Composable
private fun Bubble(word: Word?, what: String, busy: Boolean, modifier: Modifier, onGone: () -> Unit, onTake: () -> Unit, onDownloads: () -> Unit) {
  // Kept while it goes
  var last by remember { mutableStateOf(word) }
  if (word != null) last = word
  AnimatedVisibility(word != null, modifier, enter = slideInVertically(Motion.settle()) { it } + fadeIn(tween(Motion.NORMAL)), exit = slideOutVertically(Motion.settle()) { it } + fadeOut(tween(Motion.QUICK))) {
    val now = last ?: return@AnimatedVisibility
    Row(
      Modifier.widthIn(max = Size.dockWide).fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s).lifted(Radius.control).clip(Radius.control).background(colours.sheet).rim(colours.bright, colours.dim, Corner.control)
        .pointerInput(Unit) { detectVerticalDragGestures { _, by -> if (by > 0) onGone() } }.semantics { liveRegion = LiveRegionMode.Polite }.heightIn(min = Size.dock).padding(start = Space.l, end = Space.s, top = Space.s, bottom = Space.s),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Icon(if (now is Word.Wrong) Glyphs.Error else if (now is Word.Begun) Glyphs.Done else Glyphs.Download, null, Modifier.size(Size.icon), tint = if (now is Word.Wrong) colours.error else colours.text)
      if (now is Word.Wrong) Text(now.text, Modifier.weight(1f).padding(end = Space.s), style = Type.label) else Column(Modifier.weight(1f)) {
        Text(if (now is Word.Begun) now.name else what, style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (now is Word.Begun) tr("Download started") else tr("found on this page"), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      if (now is Word.Begun) Solid(tr("Show"), high = Size.touch, onClick = onDownloads) else if (now is Word.Found) Solid(tr("Download"), high = Size.touch, enabled = !busy, onClick = onTake)
    }
  }
}

/** Goes round while one waits. */
@Composable
private fun Turning(ink: Color) {
  val turn by rememberInfiniteTransition(label = "turns").animateFloat(0f, 360f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "turn")
  Canvas(Modifier.size(Size.touch)) { drawArc(ink, turn, 90f, false, style = Stroke(Size.circleLine.toPx(), cap = StrokeCap.Round)) }
}

/** An address, or words to look for. It is ready to write as soon as it is there. */
@Composable
private fun Address(at: String, onClose: () -> Unit, onGo: (String) -> Unit) {
  var text by remember { mutableStateOf(TextFieldValue(at, TextRange(0, at.length))) }
  val ready = remember { FocusRequester() }
  BackHandler(onBack = onClose)
  LaunchedEffect(Unit) { ready.requestFocus() }
  Row(Modifier.fillMaxWidth().height(Size.dock).lies(Radius.play).clip(Radius.play).padding(start = Space.l + Space.xs, end = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
    Icon(Glyphs.Search, null, Modifier.size(Size.icon))
    Box(Modifier.weight(1f)) {
      val hint = tr("Search or address")
      if (text.text.isEmpty()) Text(hint, Modifier.padding(start = Size.caret), color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      BasicTextField(
        text, { text = it }, Modifier.fillMaxWidth().focusRequester(ready).semantics { contentDescription = hint }, singleLine = true, textStyle = Type.body.copy(color = colours.text), cursorBrush = SolidColor(colours.accent),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions { if (text.text.isNotBlank()) onGo(text.text) else onClose() },
      )
    }
    Tap(Glyphs.Close, tr("Close"), tint = colours.muted, onClick = onClose)
  }
}

/** What one can do with what a finger rests on. */
@Composable
private fun PressedSheet(on: Pressed, onClose: () -> Unit, onFile: (String) -> Unit, onOpen: (String) -> Unit) {
  val context = LocalContext.current
  val address = on.link ?: on.picture ?: return
  Sheet(Loadable.of(address).name, onClose) { leave ->
    Text(address, Modifier.padding(horizontal = Space.l).padding(bottom = Space.s), style = Type.caption.code, color = colours.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (on.link != null) Does(tr("Download what is there"), Glyphs.Download) { leave { onClose(); onFile(on.link) } }
    if (on.picture != null) Does(tr("Download the picture"), Glyphs.Poster) { leave { onClose(); onFile(on.picture) } }
    if (on.link != null && Web.isWeb(on.link)) Does(tr("Open"), Glyphs.Open) { leave { onClose(); onOpen(on.link) } }
    Does(tr("Copy link"), Glyphs.Link) {
      context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, address))
      leave(onClose)
    }
  }
}

private const val LOOK_MS = 1_000L

/** So long something is said above the address. */
private const val SAID_MS = 6_000L

/** An address as people write it. */
private val SITE = Regex("""(?i)(?:[a-z0-9-]+\.)+[a-z]{2,}(?::\d+)?""")

/** Nothing goes on playing behind other apps. */
private const val REST = "document.querySelectorAll('video,audio').forEach(function (one) { one.pause(); })"
