package com.mira.player.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mira.player.App
import com.mira.player.data.Finds
import com.mira.player.data.Sight
import com.mira.player.data.Pages
import com.mira.player.data.Web
import com.mira.player.loading.Fetch
import com.mira.player.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** The app's own browser: only here, only for the page one opened, and gone with it. Whoever signs in does so with the page itself. */
internal object Browser {
  private val json = Json { ignoreUnknownKeys = true }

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

  /** What JavaScript answers is JSON, with JSON in it. */
  fun read(answer: String?): Sight? = runCatching { json.decodeFromString<Sight>(json.decodeFromString<String>(answer!!)) }
    .onFailure { Log.w("Mira", "what the page says can't be read", it) }.getOrNull()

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

/** A page with a video in it, as it is. Once Mira sees where its video comes from, it can be downloaded. */
@Composable
internal fun BrowsePage(address: String, onBack: () -> Unit, onFound: () -> Unit) {
  val context = LocalContext.current
  val life = LocalLifecycleOwner.current.lifecycle
  val scope = rememberCoroutineScope()
  val script = remember { context.assets.open("page/look.js").use { it.readBytes().decodeToString() } }
  val finds = remember { Finds() }
  var again by remember { mutableIntStateOf(0) }
  val web = remember(again) { Browser.make(context) }
  var here by remember { mutableStateOf(address) }
  var part by remember { mutableFloatStateOf(0f) }
  var look by remember { mutableStateOf<Sight?>(null) }

  /** The page asked for a video. That may be long after it was shown, and nothing else on it has to change with it. */
  var asked by remember { mutableStateOf(false) }
  var offline by remember { mutableStateOf(false) }
  var trouble by remember { mutableStateOf<String?>(null) }
  var asking by remember { mutableStateOf<Job?>(null) }

  BackHandler { if (web?.canGoBack() == true && !offline) web.goBack() else onBack() }

  // Only while one looks at it. In the background, the page rests too
  LaunchedEffect(web) {
    if (web == null) return@LaunchedEffect
    life.repeatOnLifecycle(Lifecycle.State.STARTED) {
      web.onResume()
      try {
        while (true) {
          delay(LOOK_MS)
          web.evaluateJavascript(script) { answer -> Browser.read(answer)?.let { look = it } }
          asked = finds.any
          Log.i("Mira", "page: asked $asked, look ${look != null}, source ${look?.source?.length}, others ${look?.others?.size}, ${look?.width}x${look?.height}")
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

  fun load() {
    val now = look ?: return
    trouble = null
    asking = scope.launch {
      try {
        App.app.offered.value = withContext(Dispatchers.IO) { finds.offer(now, Build.VERSION.SDK_INT >= 34) }
        onFound()
      } catch (stopped: CancellationException) {
        throw stopped
      } catch (failed: Exception) {
        trouble = Fetch.why(failed)
      }
      asking = null
    }
  }

  val there = look?.let { it.source.isNotEmpty() || asked || it.others.isNotEmpty() } == true
  Column(Modifier.fillMaxSize().imePadding()) {
    Row(
      Modifier.fillMaxWidth().background(colours.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = Space.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Tap(Glyphs.Close, tr("Close the page"), onClick = onBack)
      Text(Pages.nameOf(here), Modifier.weight(1f).padding(horizontal = Space.xs).semantics { heading() }, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Tap(Glyphs.Replay, tr("Load again")) {
        offline = false
        if (web == null) again++ else web.reload()
      }
    }
    Box(Modifier.fillMaxWidth().height(Size.progress)) { if (part < 1f && web != null && !offline) Progress(part) }
    Box(Modifier.weight(1f).fillMaxWidth()) {
      if (web == null) {
        Instead(Glyphs.Error, tr("This phone can't show web pages right now."), detail = tr("Look for an update of “Android System WebView” or Chrome in the Play Store."), action = tr("Try again")) { again++ }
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
                  here = url
                  trouble = null
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                  if (request.isForMainFrame && error.errorCode in setOf(ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_TIMEOUT, ERROR_IO)) offline = true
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
              setDownloadListener { url, _, _, _, _ -> if (Web.isWeb(url)) App.app.wanted.value = url }
              loadUrl(address)
            }
          },
          Modifier.fillMaxSize(),
          onRelease = {
            it.stopLoading()
            it.destroy()
          },
        )
        if (offline) Box(Modifier.fillMaxSize().background(colours.background), contentAlignment = Alignment.Center) {
          Instead(Glyphs.Error, tr("No connection. Try again when you are online."), action = tr("Try again")) {
            offline = false
            web.loadUrl(here)
          }
        }
      }
    }
    Column(
      Modifier.fillMaxWidth().background(colours.raised).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = Space.l, vertical = Space.m),
      verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
      val said = trouble ?: if (there) look?.name.orEmpty() else tr("Open a post and start its video. Then you can download it here.")
      Text(said, style = Type.label, color = if (trouble != null) colours.error else colours.muted, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Loads(tr("Download this video"), if (asking != null) -1f else null, tr("Checking what is available"), Modifier.fillMaxWidth(), Glyphs.Download, enabled = there && asking == null, plays = true, onClick = ::load)
    }
  }
}

private const val LOOK_MS = 1_000L

/** Nothing goes on playing behind other apps. */
private const val REST = "document.querySelectorAll('video,audio').forEach(function (one) { one.pause(); })"
