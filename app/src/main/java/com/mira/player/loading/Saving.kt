package com.mira.player.loading

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException

/** Files in "Movies" or "Music", in the folder "Mira". Until they are finished, no other app sees them. */
internal object Saving {
  @Suppress("DEPRECATION")
  fun folder(sound: Boolean): File =
    Environment.getExternalStoragePublicDirectory(if (sound) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES).resolve("Mira")

  fun make(context: Context, name: String, extension: String, sound: Boolean): Uri {
    val known = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    val values = ContentValues().apply {
      put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$extension")
      put(MediaStore.MediaColumns.MIME_TYPE, known?.takeIf { it.startsWith(if (sound) "audio/" else "video/") } ?: if (sound) "audio/mpeg" else "video/mp4")
      if (Build.VERSION.SDK_INT >= 29) {
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${if (sound) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES}/Mira")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      } else {
        val folder = folder(sound).apply { mkdirs() }
        val free = generateSequence(1) { it + 1 }.map { folder.resolve(if (it == 1) "$name.$extension" else "$name ($it).$extension") }.first { !it.exists() }
        @Suppress("DEPRECATION")
        put(MediaStore.MediaColumns.DATA, free.path)
      }
    }
    return context.contentResolver.insert(if (sound) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
      ?: throw IOException("no place for the file")
  }

  fun open(context: Context, place: Uri): ParcelFileDescriptor = context.contentResolver.openFileDescriptor(place, "rw") ?: throw IOException("the file is gone")

  /** Now everybody may see it. Returns its name, which Android may have changed so that there aren't two. */
  fun finish(context: Context, place: Uri): String {
    val all = context.contentResolver
    val values = ContentValues().apply {
      if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.IS_PENDING, 0) else put(MediaStore.MediaColumns.SIZE, open(context, place).use { it.statSize })
    }
    all.update(place, values, null, null)
    return all.query(place, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
  }

  fun discard(context: Context, place: Uri) {
    runCatching { context.contentResolver.delete(place, null, null) }
  }

  /** Next to the video, where the engine finds it by itself, and other players do too. If Android won't have that, inside of the app. */
  fun subtitles(context: Context, video: String, language: String, text: String): File {
    val name = "${video.substringBeforeLast('.')}.$language.srt"
    return runCatching { folder(false).apply { mkdirs() }.resolve(name).apply { writeText(text) } }
      .getOrElse { context.filesDir.resolve("subtitles").apply { mkdirs() }.resolve(name).apply { writeText(text) } }
  }
}
