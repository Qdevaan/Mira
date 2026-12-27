package com.mira.player.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mira.player.data.FAR
import com.mira.player.data.Video
import `is`.xyz.mpv.Utils
import java.io.File
import java.nio.channels.FileChannel

/** What the engine opens for a video: its path if the app may read that, else the file as Android hands it over. */
internal fun Video.source(context: Context, closeAfter: Boolean = false): String? {
  path?.let { if (runCatching { File(it).canRead() }.getOrDefault(false)) return it }
  return uri.source(context, closeAfter)
}

internal fun Uri.source(context: Context, closeAfter: Boolean = false): String? = when (scheme) {
  "content" -> runCatching {
    context.contentResolver.openFileDescriptor(this, "r")?.detachFd()?.let { number ->
      // A file on a PC has a path too, but only for as long as it is open
      val far = authority == FAR
      (if (far) null else Utils.findRealPath(number)?.also { ParcelFileDescriptor.adoptFd(number).close() })
        ?: if (closeAfter || far) "fdclose://$number" else "fd://$number"
    }
  }.getOrNull()
  "file" -> path
  null -> null
  else -> toString()
}

/** The file itself, to read in it. Null for what isn't on the phone. */
internal fun Video.channel(context: Context): FileChannel? = runCatching {
  val file = path?.let(::File)
  if (file != null && file.canRead()) {
    file.inputStream().channel
  } else if (uri.scheme == "content") {
    context.contentResolver.openFileDescriptor(uri, "r")?.let { ParcelFileDescriptor.AutoCloseInputStream(it).channel }
  } else {
    null
  }
}.getOrNull()
