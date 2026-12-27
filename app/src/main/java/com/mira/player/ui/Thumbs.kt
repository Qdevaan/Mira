package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.data.file
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

  fun now(video: Video): Bitmap? = kept.get(video.key)

  suspend fun of(context: Context, video: Video): Bitmap? {
    now(video)?.let { return it }
    if (video.key in none) return null
    val made = withContext(few) { runCatching { make(context, video) }.getOrNull() }
    if (made != null) kept.put(video.key, made) else none += video.key
    return made
  }

  private fun make(context: Context, video: Video): Bitmap? {
    if (Build.VERSION.SDK_INT >= 29 && video.uri.scheme == "content" && !video.far) {
      runCatching { context.contentResolver.loadThumbnail(video.uri, Size(512, 320), null) }.getOrNull()?.let { return it }
    }
    val onPc = App.app.pcs.file(video.uri)
    val reader = MediaMetadataRetriever()
    return try {
      if (onPc != null) reader.setDataSource(onPc.forAndroid()) else reader.setDataSource(context, video.uri)
      val at = (video.durationMs * 1000 / 5).coerceAtMost(60_000_000)
      if (Build.VERSION.SDK_INT >= 27) {
        reader.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 320)
      } else {
        reader.getFrameAtTime(at)
      }
    } finally {
      reader.release()
      onPc?.close()
    }
  }
}

@Composable
fun Thumb(video: Video, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val picture by produceState(Thumbs.now(video), video.key) { value = Thumbs.of(context, video) }
  Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
    val shown = picture
    if (shown != null) {
      Image(shown.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    } else {
      Icon(Icons.Rounded.Movie, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.outline)
    }
  }
}
