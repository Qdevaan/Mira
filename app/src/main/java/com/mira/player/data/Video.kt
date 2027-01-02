package com.mira.player.data

import android.net.Uri
import kotlinx.serialization.Serializable

/** Addresses of files on a PC begin with this. */
const val FAR = "com.mira.player.pc"

/** How long a video is, and how large its picture. */
@Serializable
data class Facts(val durationMs: Long = 0, val width: Int = 0, val height: Int = 0)

/** A video on the phone, on a PC, or one that another app asked to open. */
data class Video(
  /** Its address, as text. */
  val address: String,
  val name: String,
  /** Where the file is, if Android says so. */
  val path: String? = null,
  val folderId: Long = 0,
  val folder: String = "",
  val durationMs: Long = 0,
  val size: Long = 0,
  val width: Int = 0,
  val height: Int = 0,
  /** In seconds since 1970. */
  val added: Long = 0,
  /** Put away behind the fingerprint. Its name is shown nowhere else. */
  val hidden: Boolean = false,
  /** Android says so. Only known of videos on the phone. */
  val hdr: Boolean = false,
  /** For what has neither a name of its own nor a size. */
  val id: String? = null,
  /** In a folder that somebody put out of sight, so that it doesn't turn up by itself. */
  val tucked: Boolean = false,
) {
  /** Stays the same when the file is moved, so what is remembered of it isn't lost. */
  val key: String get() = id ?: "$name|$size"

  /** On a PC, and not on the phone. */
  val far: Boolean get() = address.startsWith("content://$FAR/")

  /** On the phone, but Android doesn't take it for a video. */
  val loose: Boolean get() = address.startsWith(LOOSE)

  /** On the internet, and nothing of it is on the phone. */
  val web: Boolean get() = "://" in address && !address.startsWith("content:") && !address.startsWith("file:")

  /** Comes through the air or the internet, so it can break off. */
  val streamed: Boolean get() = far || web

  val uri: Uri by lazy(LazyThreadSafetyMode.PUBLICATION) { Uri.parse(address) }

  val tidy: Tidy by lazy(LazyThreadSafetyMode.PUBLICATION) { Names.of(name) }

  /** For the notes that other programs can read. */
  val named: String get() = if (hidden) "a private video" else name

  val title: String get() = tidy.label

  fun knowing(facts: Facts?): Video = if (facts == null) this else copy(durationMs = facts.durationMs, width = facts.width, height = facts.height)

  companion object {
    /** Where Android keeps all files, whatever they are. */
    const val LOOSE = "content://media/external/file/"
  }
}
