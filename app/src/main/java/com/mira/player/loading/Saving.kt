package com.mira.player.loading

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import com.mira.player.data.FileKind
import com.mira.player.data.Kinds
import java.io.File
import java.io.IOException

/**
 * Files in the folder "Mira" of wherever their kind belongs: films among the films, music in the music, and everything else in the downloads.
 * Until they are finished, no other app sees them. One can also pick a folder of one's own, such as on a memory card.
 */
internal object Saving {
  private fun home(kind: FileKind): String = when (kind) {
    FileKind.VIDEO -> Environment.DIRECTORY_MOVIES
    FileKind.SOUND -> Environment.DIRECTORY_MUSIC
    FileKind.PICTURE -> Environment.DIRECTORY_PICTURES
    else -> Environment.DIRECTORY_DOWNLOADS
  }

  @Suppress("DEPRECATION")
  fun folder(kind: FileKind): File = Environment.getExternalStoragePublicDirectory(home(kind)).resolve("Mira")

  /** What to call the place, such as "Movies, Mira". [into] is a folder that one picked oneself. */
  fun nameOf(context: Context, kind: FileKind, into: String?): String =
    into?.let { runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(it)) }.getOrNull() }?.let { id -> id.substringAfter(':').trim('/').split('/').filter { it.isNotEmpty() }.takeLast(2).ifEmpty { listOf(id.substringBefore(':')) }.joinToString(" › ") }
      ?: "${home(kind)} › Mira"

  /** Whether the folder that one picked is still there, and still Mira's to write to. */
  fun mayUse(context: Context, into: String): Boolean = context.contentResolver.persistedUriPermissions.any { it.isWritePermission && it.uri.toString() == into }

  fun make(context: Context, name: String, extension: String, kind: FileKind, into: String? = null): Uri {
    val known = Kinds.typeOf(extension)
    val type = when (kind) {
      FileKind.VIDEO -> known?.takeIf { it.startsWith("video/") } ?: "video/mp4"
      FileKind.SOUND -> known?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
      FileKind.PICTURE -> known?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
      else -> known ?: "application/octet-stream"
    }
    if (into != null && mayUse(context, into)) {
      val tree = Uri.parse(into)
      val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
      return DocumentsContract.createDocument(context.contentResolver, folder, type, "$name.$extension") ?: throw IOException("no place for the file")
    }
    val values = ContentValues().apply {
      put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$extension")
      put(MediaStore.MediaColumns.MIME_TYPE, type)
      if (Build.VERSION.SDK_INT >= 29) {
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${home(kind)}/Mira")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      } else {
        val folder = folder(kind).apply { mkdirs() }
        val free = generateSequence(1) { it + 1 }.map { folder.resolve(if (it == 1) "$name.$extension" else "$name ($it).$extension") }.first { !it.exists() }
        @Suppress("DEPRECATION")
        put(MediaStore.MediaColumns.DATA, free.path)
      }
    }
    val all = when (kind) {
      FileKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
      FileKind.SOUND -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
      FileKind.PICTURE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
      else -> if (Build.VERSION.SDK_INT >= 29) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
    }
    return context.contentResolver.insert(all, values) ?: throw IOException("no place for the file")
  }

  fun open(context: Context, place: Uri): ParcelFileDescriptor = context.contentResolver.openFileDescriptor(place, "rw") ?: throw IOException("the file is gone")

  /** Now everybody may see it. Returns its name, which Android may have changed so that there aren't two. */
  fun finish(context: Context, place: Uri): String {
    val all = context.contentResolver
    if (!DocumentsContract.isDocumentUri(context, place)) {
      val values = ContentValues().apply {
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.IS_PENDING, 0) else put(MediaStore.MediaColumns.SIZE, open(context, place).use { it.statSize })
      }
      all.update(place, values, null, null)
    }
    return all.query(place, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
  }

  fun discard(context: Context, place: Uri) {
    runCatching { if (DocumentsContract.isDocumentUri(context, place)) DocumentsContract.deleteDocument(context.contentResolver, place) else context.contentResolver.delete(place, null, null) }
  }

  /** How much room there is where this file is. */
  fun room(open: ParcelFileDescriptor): Long? = runCatching { Os.fstatvfs(open.fileDescriptor).let { it.f_bavail * it.f_frsize } }.getOrNull()

  /** Next to the video, where the engine finds it by itself, and other players do too. If Android won't have that, inside of the app. */
  fun subtitles(context: Context, video: String, language: String, text: String): File {
    val name = "${video.substringBeforeLast('.')}.$language.srt"
    return runCatching { folder(FileKind.VIDEO).apply { mkdirs() }.resolve(name).apply { writeText(text) } }
      .getOrElse { context.filesDir.resolve("subtitles").apply { mkdirs() }.resolve(name).apply { writeText(text) } }
  }
}
