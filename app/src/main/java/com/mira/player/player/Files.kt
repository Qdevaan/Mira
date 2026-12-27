package com.mira.player.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mira.player.App
import com.mira.player.data.Bits
import com.mira.player.data.FAR
import com.mira.player.data.Video
import com.mira.player.data.bits
import com.mira.player.data.file
import `is`.xyz.mpv.Utils
import java.io.File

/** What the engine opens for a video: its path if the app may read that, else the file as Android hands it over. */
internal fun Video.source(context: Context, closeAfter: Boolean = false): String? {
  if (hidden) return path?.let(App.app.vault::source)
  path?.let { if (runCatching { File(it).canRead() }.getOrDefault(false)) return it }
  return uri.source(context, closeAfter)
}

internal fun Uri.source(context: Context, closeAfter: Boolean = false): String? = when (scheme) {
  "content" -> if (authority == FAR) App.app.pcs.address(this) else runCatching {
    context.contentResolver.openFileDescriptor(this, "r")?.detachFd()?.let { number ->
      Utils.findRealPath(number)?.also { ParcelFileDescriptor.adoptFd(number).close() }
        ?: if (closeAfter) "fdclose://$number" else "fd://$number"
    }
  }.getOrNull()
  "file" -> path
  null -> null
  else -> toString()
}

/** The file itself, to read in it. Null for what is on the internet. */
internal fun Video.bits(context: Context): Bits? = runCatching {
  val file = path?.let(::File)
  if (hidden) {
    path?.let(App.app.vault::bits)
  } else if (far) {
    App.app.pcs.file(uri)
  } else if (file != null && file.canRead()) {
    file.inputStream().channel.bits()
  } else if (uri.scheme == "content") {
    context.contentResolver.openFileDescriptor(uri, "r")?.let { ParcelFileDescriptor.AutoCloseInputStream(it).channel.bits() }
  } else {
    null
  }
}.getOrNull()

/** All of a small file, such as subtitles. */
internal fun Uri.bytes(context: Context): ByteArray? = App.app.pcs.file(this)?.use { file ->
  if (file.size > 32 * 1024 * 1024) return null
  ByteArray(file.size.toInt()).also { file.read(0, it.size, it, 0) }
} ?: context.contentResolver.openInputStream(this)?.use { it.readBytes() }
