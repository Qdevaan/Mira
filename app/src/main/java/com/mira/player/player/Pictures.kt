package com.mira.player.player

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/** Pictures taken out of a video, where the phone's gallery finds them. */
object Pictures {
  /** A name that tells where it is from: "Inception 1-02-03.jpg". */
  fun nameFor(title: String, atMs: Long): String {
    val seconds = atMs / 1000
    val time = listOf(seconds / 3600, seconds / 60 % 60, seconds % 60).dropWhile { it == 0L }.ifEmpty { listOf(0L) }
    val clean = title.filter { it.isLetterOrDigit() || it in " -()" }.trim().take(80).ifEmpty { "Video" }
    return "$clean ${time.joinToString("-") { it.toString().padStart(2, '0') }}.jpg"
  }

  fun add(context: Context, picture: File, name: String) {
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, name)
      put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
      if (Build.VERSION.SDK_INT >= 29) {
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Mira")
      } else {
        @Suppress("DEPRECATION")
        val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).resolve("Mira").apply { mkdirs() }
        @Suppress("DEPRECATION")
        put(MediaStore.Images.Media.DATA, folder.resolve(name).path)
      }
    }
    val all = context.contentResolver
    val new = all.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no place for the picture")
    all.openOutputStream(new)?.use { to -> picture.inputStream().use { it.copyTo(to) } } ?: throw IOException("the picture can't be written")
  }
}
