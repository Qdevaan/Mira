package com.mira.player.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mira.player.data.Video
import `is`.xyz.mpv.Utils
import java.io.File

/** What the engine opens for a video: its path if the app may read that, else the file as Android hands it over. */
internal fun Video.source(context: Context, closeAfter: Boolean = false): String? {
  path?.let { if (runCatching { File(it).canRead() }.getOrDefault(false)) return it }
  return uri.source(context, closeAfter)
}

internal fun Uri.source(context: Context, closeAfter: Boolean = false): String? = when (scheme) {
  "content" -> runCatching {
    context.contentResolver.openFileDescriptor(this, "r")?.detachFd()?.let { number ->
      Utils.findRealPath(number)?.also { ParcelFileDescriptor.adoptFd(number).close() }
        ?: if (closeAfter) "fdclose://$number" else "fd://$number"
    }
  }.getOrNull()
  "file" -> path
  null -> null
  else -> toString()
}
