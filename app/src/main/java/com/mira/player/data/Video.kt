package com.mira.player.data

import android.net.Uri

/** A video on the phone, or one that another app asked to open. */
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
) {
  /** Stays the same when the file is moved, so what is remembered of it isn't lost. */
  val key: String get() = "$name|$size"

  val uri: Uri by lazy(LazyThreadSafetyMode.PUBLICATION) { Uri.parse(address) }

  val tidy: Tidy by lazy(LazyThreadSafetyMode.PUBLICATION) { Names.of(name) }

  val title: String get() = tidy.label
}
