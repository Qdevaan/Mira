package com.mira.player.loading

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.mira.player.data.FileKind
import com.mira.player.data.Links
import com.mira.player.data.Web
import com.mira.player.player.FarGrabber
import java.io.ByteArrayOutputStream
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/**
 * A first look at what isn't on the phone yet: the picture that its page shows for it, or one out of the video itself. Each is fetched once, and
 * kept until Android needs the room.
 */
internal object Peeks {
  private const val WIDE = 480
  private const val MOST_BYTES = 12 * 1024 * 1024
  private val held = LruCache<String, Bitmap>(48)
  private val none = Collections.synchronizedSet(HashSet<String>())

  @OptIn(ExperimentalCoroutinesApi::class)
  private val few = Dispatchers.IO.limitedParallelism(3)

  private fun key(still: String?, address: String) = still ?: address

  fun now(still: String?, address: String): Bitmap? = held.get(key(still, address))

  /** [still] is a picture of it, and [address] is the file. To look into a video takes some of its data, so that is only done where that is [free]. */
  suspend fun of(context: Context, still: String?, address: String, kind: FileKind, free: Boolean): Bitmap? {
    val key = key(still, address)
    held.get(key)?.let { return it }
    if (key in none || still == null && kind == FileKind.VIDEO && !free) return null
    val made = withContext(few) {
      held.get(key) ?: runCatching {
        val file = context.cacheDir.resolve("peeks").apply { mkdirs() }.resolve(key.hashCode().toUInt().toString(16) + "-" + key.length)
        if (file.exists()) return@runCatching BitmapFactory.decodeFile(file.path)
        val new = when {
          still != null -> picture(still)
          kind == FileKind.PICTURE -> picture(address)
          kind == FileKind.VIDEO && Web.isWeb(address) && Links.isMedia(address) && !address.substringBefore('?').endsWith(".m3u8") && !address.substringBefore('?').endsWith(".mpd") -> frame(context, address)
          else -> null
        }
        new?.also { one -> file.outputStream().use { one.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
      }.onFailure { Log.i("Mira", "no first look: ${it.javaClass.simpleName}") }.getOrNull()
    }
    if (made != null) held.put(key, made) else none += key
    return made
  }

  private fun picture(address: String): Bitmap? {
    val connection = Web.open(address)
    val bytes = try {
      if (connection.responseCode !in 200..299 || connection.contentLengthLong > MOST_BYTES) return null
      connection.inputStream.use { from ->
        val into = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
          val read = from.read(buffer)
          if (read < 0) break
          into.write(buffer, 0, read)
          if (into.size() > MOST_BYTES) return null
        }
        into.toByteArray()
      }
    } finally {
      connection.disconnect()
    }
    val about = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, about)
    var part = 1
    while (about.outWidth / (part * 2) >= WIDE) part *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = part })
  }

  /** Only the parts of the file that it takes for that are fetched. Most videos begin in the dark. */
  private suspend fun frame(context: Context, address: String): Bitmap? =
    FarGrabber.open(context, address, Web.headers(address)) { reel -> reel.frame((reel.durationMs * 1000 / 8).coerceAtMost(60_000_000), WIDE, WIDE) }
}
