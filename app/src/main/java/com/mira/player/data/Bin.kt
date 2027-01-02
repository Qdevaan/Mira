package com.mira.player.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import com.mira.player.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Videos that were thrown away, by whichever app. Since Android 11 the phone keeps them for a month before they are gone. Mira only ever
 * throws away: what goes for good is what one asked for in so many words.
 */
class Bin(private val context: Context, private val library: Library, private val scope: CoroutineScope) {
  /** [goesAt] is when Android deletes it, in ms since 1970. */
  data class Thrown(val video: Video, val goesAt: Long) {
    /** How many days it still has. The last one counts as one. */
    fun days(now: Long): Int = ((goesAt - now + DAY_MS - 1) / DAY_MS).toInt().coerceAtLeast(1)
  }

  /** What lies in it, the last one first. Not on the main thread. */
  fun all(): List<Thrown> {
    if (!THERE) return emptyList()
    val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(
      MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.WIDTH,
      MediaStore.Video.Media.HEIGHT, MediaStore.Video.Media.DATE_EXPIRES,
    )
    val how = Bundle().apply {
      putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
      putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Video.Media.DATE_EXPIRES} DESC")
    }
    val found = ArrayList<Thrown>()
    context.contentResolver.query(collection, columns, how, null)?.use { row ->
      while (row.moveToNext()) {
        val name = row.getString(1)?.let(::named) ?: continue
        found += Thrown(
          Video(
            address = ContentUris.withAppendedId(collection, row.getLong(0)).toString(), name = name, folder = row.getString(2) ?: tr("Phone"), durationMs = row.getLong(3), size = row.getLong(4), width = row.getInt(5), height = row.getInt(6),
          ),
          row.getLong(7) * 1000,
        )
      }
    }
    return found
  }

  /** Throws them away, or takes them back out, without Android asking once more. Only who may change all files can. Returns those that went. Not on the main thread. */
  fun move(videos: List<Video>, into: Boolean): List<Video> {
    if (Build.VERSION.SDK_INT < 30) return emptyList()
    val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, if (into) 1 else 0) }
    // Else Android doesn't find what lies in it
    val how = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
    return videos.filter { video -> runCatching { context.contentResolver.update(video.uri, values, how) > 0 }.onFailure { Log.w("Mira", "one video stays where it is", it) }.getOrDefault(false) }
  }

  /** For good, and also only for who may change all files. Returns how many went. Not on the main thread. */
  fun delete(videos: List<Video>): Int {
    if (Build.VERSION.SDK_INT < 30) return 0
    val how = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
    return videos.count { video -> runCatching { context.contentResolver.delete(video.uri, how) > 0 }.onFailure { Log.w("Mira", "one video stays in the bin", it) }.getOrDefault(false) }
  }

  /** One changed one's mind. */
  fun giveBack(videos: List<Video>) {
    scope.launch(Dispatchers.IO) {
      move(videos, into = false)
      library.refresh()
    }
  }

  companion object {
    private const val DAY_MS = 86_400_000L

    /** Whether the phone has one. */
    val THERE: Boolean get() = Build.VERSION.SDK_INT >= 30

    private val MARK = Regex("""^\.(?:trashed|pending)-\d+-(.+)$""")

    /** Without what Android writes in front of the name meanwhile. */
    internal fun named(name: String): String = MARK.find(name)?.groupValues?.get(1) ?: name
  }
}
