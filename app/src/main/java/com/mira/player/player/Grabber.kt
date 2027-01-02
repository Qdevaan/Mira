package com.mira.player.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.mira.player.data.Facts
import com.mira.player.data.Video
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

import `is`.xyz.mpv.MPV

/** What frames of a video can be taken from: Android, or Mira's own engine. */
interface Reel {
  val durationMs: Long

  /** The whole one at [atUs] or next to it, no larger than [wide] times [high]. */
  suspend fun frame(atUs: Long, wide: Int, high: Int): Bitmap?
}

/**
 * Frames of the videos that Android can't read, such as those of a DVD or an old camera. What can play them can also give a picture of them.
 * One video at a time, and the engine goes again as soon as nobody wants any more.
 */
object Grabber {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val turn = Mutex()
  private var mpv: MPV? = null
  private var leaving: Job? = null

  /** Null if the engine can't read it either. Not on the main thread. */
  suspend fun <T> open(context: Context, video: Video, use: suspend (Opened) -> T?): T? = turn.withLock {
    leaving?.cancel()
    try {
      val source = video.source(context, closeAfter = true)
      val folder = context.cacheDir.resolve("grabber").apply { mkdirs() }
      val engine = mpv ?: engine(context, folder).also { mpv = it }
      if (source != null && engine.does("loadfile", source)) use(Opened(engine, folder.resolve("frame.jpg"), video.hidden)) else null
    } finally {
      mpv?.command("stop")
      leaving = scope.launch {
        delay(IDLE_MS)
        turn.withLock {
          mpv?.close()
          mpv = null
        }
      }
    }
  }

  class Opened internal constructor(private val mpv: MPV, private val file: File, private val hidden: Boolean) : Reel {
    val facts = Facts(((mpv.getPropertyDouble("duration") ?: 0.0) * 1000).toLong(), mpv.getPropertyInt("dwidth") ?: 0, mpv.getPropertyInt("dheight") ?: 0)
    override val durationMs: Long get() = facts.durationMs

    override suspend fun frame(atUs: Long, wide: Int, high: Int): Bitmap? {
      if (!mpv.does("seek", String.format(Locale.ROOT, "%.3f", atUs / 1_000_000.0), "absolute+keyframes")) return null
      // Nothing of a private video is written down, not even for a moment. In this way only its middle comes, as a square
      if (hidden) return mpv.grabThumbnail(minOf(high, facts.height.coerceAtLeast(LEAST)))
      return try {
        if (mpv.command("screenshot-to-file", file.path, "video") < 0) null else read(wide, high)
      } finally {
        file.delete()
      }
    }

    private fun read(wide: Int, high: Int): Bitmap? {
      val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.path, size)
      if (size.outWidth <= 0 || size.outHeight <= 0) return null
      val part = minOf(1f, wide.toFloat() / size.outWidth, high.toFloat() / size.outHeight)
      val whole = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = (1 / part).toInt().takeHighestOneBit() }) ?: return null
      if (part == 1f) return whole
      return Bitmap.createScaledBitmap(whole, (size.outWidth * part).toInt().coerceAtLeast(1), (size.outHeight * part).toInt().coerceAtLeast(1), true)
    }
  }

  /** Waits until there is a new frame. */
  private suspend fun MPV.does(vararg what: String): Boolean = withTimeoutOrNull(WAIT_MS) {
    eventFlow.onSubscription { command(*what) }.first { (event, about) ->
      event == MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART || (event == MPV.mpvEvent.MPV_EVENT_END_FILE && about["reason"]?.asString() == "error")
    }.first == MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART
  } ?: false

  private fun engine(context: Context, folder: File) = MPV(context, configDir = folder.path, cacheDir = folder.path).apply {
    withoutExtras()
    setOptionString("msg-level", "all=error")
    setPropertyString("idle", "yes")
    setPropertyBoolean("pause", true)
    setOptionString("keep-open", "always")
    setOptionString("vo", "null")
    setOptionString("aid", "no")
    setOptionString("sid", "no")
    setOptionString("sub-auto", "no")
    setOptionString("osd-level", "0")
    // The chips of a phone know fewer kinds, and there are only a few frames to read
    setOptionString("hwdec", "no")
    setOptionString("hr-seek", "no")
    setOptionString("screenshot-sw", "yes")
    setOptionString("screenshot-jpeg-quality", "92")
    setOptionString("demuxer-max-bytes", "8MiB")
    setOptionString("demuxer-max-back-bytes", "1MiB")
    setOptionString("demuxer-readahead-secs", "0")
  }

  private const val WAIT_MS = 6_000L
  private const val IDLE_MS = 3_000L

  /** As high as the smallest picture on a page. */
  private const val LEAST = 240
}
