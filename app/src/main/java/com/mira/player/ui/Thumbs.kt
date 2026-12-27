package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Base64
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.data.file
import com.mira.player.data.forAndroid
import com.mira.player.player.Bars
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** A picture of each video, as Android keeps them. */
@OptIn(ExperimentalCoroutinesApi::class)
object Thumbs {
  private val kept = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
  }

  /** There is none. Asked once is enough. */
  private val none = java.util.Collections.synchronizedSet(HashSet<String>())
  private val few = Dispatchers.IO.limitedParallelism(4)

  private fun key(video: Video, large: Boolean) = if (large) "${video.key}|large" else video.key

  /** The small one will do until the large one is there. */
  fun now(video: Video, large: Boolean): Bitmap? = (if (large) kept.get(key(video, true)) else null) ?: kept.get(video.key)

  suspend fun of(context: Context, video: Video, large: Boolean): Bitmap? {
    val key = key(video, large)
    kept.get(key)?.let { return it }
    // For one of these, half of it would have to be loaded first
    if (key in none || video.address.startsWith("http")) return null
    val made = withContext(few) { runCatching { make(context, video, if (large) LARGE else SMALL)?.let(::withoutBars) }.getOrNull() }
    if (made != null) kept.put(key, made) else none += key
    return made
  }

  /** For a page that another phone opens: the picture is in the page itself. Not on the main thread. */
  fun forPage(context: Context, video: Video): String {
    val picture = runBlocking { of(context, video, false) } ?: return ""
    val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    return """<img alt="" width="${picture.width}" height="${picture.height}" src="data:image/jpeg;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}">"""
  }

  /** Many films have their black bars in the picture itself. In a small one they would only look like a mistake. */
  private fun withoutBars(picture: Bitmap): Bitmap = runCatching {
    val small = Bitmap.createScaledBitmap(picture, Bars.SIZE, Bars.SIZE, true)
    val pixels = IntArray(Bars.SIZE * Bars.SIZE).also { small.getPixels(it, 0, Bars.SIZE, 0, 0, Bars.SIZE, Bars.SIZE) }
    Bars.of(pixels)?.inside(picture.width, picture.height)?.let { (x, y, wide, high) -> Bitmap.createBitmap(picture, x, y, wide, high) }
  }.getOrNull() ?: picture

  private val SMALL = Size(512, 320)
  private val LARGE = Size(1280, 800)

  private fun make(context: Context, video: Video, size: Size): Bitmap? {
    if (Build.VERSION.SDK_INT >= 29 && video.uri.scheme == "content" && !video.far) {
      runCatching { context.contentResolver.loadThumbnail(video.uri, size, null) }.getOrNull()?.let { return it }
    }
    val bits = if (video.hidden) App.app.vault.bits(video.path!!) else App.app.pcs.file(video.uri)
    val reader = MediaMetadataRetriever()
    return try {
      if (bits != null) reader.setDataSource(bits.forAndroid()) else reader.setDataSource(context, video.uri)
      val at = (video.durationMs * 1000 / 5).coerceAtMost(60_000_000)
      if (Build.VERSION.SDK_INT >= 27) {
        reader.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size.width, size.height)
      } else {
        reader.getFrameAtTime(at)
      }
    } finally {
      reader.release()
      bits?.close()
    }
  }
}

/** The picture of a video, or the sign for one where there is none. */
@Composable
fun Thumb(video: Video, modifier: Modifier = Modifier, large: Boolean = false) {
  val context = LocalContext.current
  val picture by produceState(Thumbs.now(video, large), video.key, large) {
    // The small one is there much sooner
    if (large && value == null) value = Thumbs.of(context, video, false)
    value = Thumbs.of(context, video, large) ?: value
  }
  // Comes in softly where it had to be fetched, and is simply there where it was seen before
  val there by animateFloatAsState(if (picture != null) 1f else 0f, tween(Motion.NORMAL), label = "picture")
  Box(modifier.background(colours.high), contentAlignment = Alignment.Center) {
    val shown = picture
    if (there < 1f) Icon(if (video.address.startsWith("http")) Glyphs.Link else Glyphs.Movie, null, Modifier.size(ICON), tint = colours.muted)
    if (shown != null) Image(shown.asImageBitmap(), null, Modifier.matchParentSize().graphicsLayer { alpha = there }, contentScale = ContentScale.Crop)
  }
}

private val ICON = com.mira.player.ui.Size.icon
