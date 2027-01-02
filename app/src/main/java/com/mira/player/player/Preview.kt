package com.mira.player.player

import android.content.Context
import android.view.Surface
import com.mira.player.data.Video
import `is`.xyz.mpv.MPV
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The small picture over the timeline: a second engine, which shows the same video wherever the finger is.
 *
 * After mpvKt's Thumbnailer (https://github.com/abdallahmehiz/mpvKt, Apache License 2.0).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Preview(private val context: Context, private val main: MPV, private val onSilence: (Video?) -> Unit) {
  // One thread for all of it, so nothing is opened, drawn on and closed at once
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

  @Volatile private var mpv: MPV? = null

  /** What it was given last. */
  @Volatile private var given: Video? = null
  @Volatile private var work: Work? = null
  private val pulse = Pulse(CoroutineScope(SupervisorJob()), simple = { mpv?.getPropertyInt("pid") }, busyMs = { work?.ms() }) { onSilence(given) }

  private fun <T> MPV.ask(what: MPV.() -> T): T {
    pulse.asked()
    return try { what() } finally { pulse.answered() }
  }

  private var surface: Surface? = null
  private var size = "0x0"
  private var open = false

  private val wanted = MutableStateFlow<Long?>(null)

  /** Whether there is a picture to show for this video. */
  private val _ready = MutableStateFlow(false)
  val ready = _ready.asStateFlow()

  init {
    // While one picture is looked for, only the latest wish is kept
    wanted.filterNotNull().onEach(::find).launchIn(scope)
  }

  fun open(video: Video) {
    scope.launch {
      _ready.value = false
      wanted.value = null
      val local = video.uri.scheme == "content" || video.uri.scheme == "file"
      val source = if (local) video.source(context, closeAfter = true) else null
      open = source != null
      given = video
      if (source == null) mpv?.ask { command("stop") } else engine().ask {
        // Up to Full HD software is quick enough for single pictures. Then the chip has only the video itself to do
        val size = if (video.width > 0) video.width * video.height else (main.getPropertyInt("video-params/w") ?: 0) * (main.getPropertyInt("video-params/h") ?: 0)
        setPropertyString("hwdec", if (size in 1..FULL_HD) "no" else main.getPropertyString("hwdec") ?: "no")
        command("loadfile", source)
      }
    }
  }

  fun close() {
    scope.launch {
      open = false
      _ready.value = false
      wanted.value = null
      mpv?.ask { command("stop") }
    }
  }

  /** Null when the finger is lifted. */
  fun show(ms: Long?) {
    // Half a second more or less can't be told on a small picture
    wanted.value = ms?.let { it / 500 * 500 }
  }

  fun attach(new: Surface, width: Int, height: Int) {
    scope.launch {
      surface = new
      size = "${width}x$height"
      mpv?.ask { draw() }
    }
  }

  fun resize(width: Int, height: Int) {
    scope.launch {
      size = "${width}x$height"
      mpv?.ask { setPropertyString("android-surface-size", size) }
    }
  }

  /** The surface may only go once nothing is drawn on it any more. */
  fun detach(old: Surface, afterwards: () -> Unit) {
    scope.launch {
      if (surface === old) {
        surface = null
        mpv?.ask {
          setPropertyString("vo", "null")
          setPropertyString("force-window", "no")
          detachSurface()
        }
      }
      old.release()
      afterwards()
    }
  }

  private fun MPV.draw() {
    attachSurface(surface ?: return)
    setPropertyString("android-surface-size", size)
    setPropertyString("force-window", "yes")
    setPropertyString("vo", "gpu")
  }

  private fun engine(): MPV = mpv ?: run {
    val folder = context.cacheDir.resolve("preview").apply { mkdirs() }.path
    val (made, thread) = Work.of("core") { MPV(context, configDir = folder, cacheDir = folder) }
    work = thread
    made.apply {
      withoutExtras()
      setOptionString("profile", "fast")
      setOptionString("msg-level", "all=error")
      setPropertyString("idle", "yes")
      setOptionString("keep-open", "always")
      setOptionString("vo", "null")
      setOptionString("gpu-context", "android")
      setOptionString("opengl-es", "yes")
      setOptionString("aid", "no")
      setOptionString("sid", "no")
      setOptionString("sub-auto", "no")
      setOptionString("osd-level", "0")
      setOptionString("vd-lavc-film-grain", "cpu")
      // Speed matters more than beauty here
      setOptionString("hr-seek", "no")
      setOptionString("vd-lavc-skiploopfilter", "all")
      setOptionString("vd-lavc-fast", "yes")
      setOptionString("demuxer-max-bytes", "8MiB")
      setOptionString("demuxer-max-back-bytes", "1MiB")
      setOptionString("demuxer-readahead-secs", "0")
      setPropertyBoolean("pause", true)
      draw()
    }.also { mpv = it }
  }

  private suspend fun find(ms: Long) {
    val engine = mpv ?: return
    if (!open) return
    val shown = withTimeoutOrNull(2_000) {
      engine.eventFlow
        .onSubscription { engine.ask { command("seek", (ms / 1000.0).toString(), "absolute+keyframes") } }
        .first { it.first == MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART }
    }
    if (shown != null) _ready.value = true
  }

  private companion object {
    /** In pixels. Some videos have a few lines more. */
    const val FULL_HD = 1920 * 1088
  }
}
