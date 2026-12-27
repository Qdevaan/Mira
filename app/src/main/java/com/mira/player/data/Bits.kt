package com.mira.player.data

import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** What is in a file, wherever that lies. */
interface Bits : Closeable {
  val size: Long

  /** Returns how much there was, and nothing or less at the end. */
  fun read(into: ByteBuffer, from: Long): Int
}

fun FileChannel.bits(): Bits = object : Bits {
  override val size = this@bits.size()
  override fun read(into: ByteBuffer, from: Long) = this@bits.read(into, from)
  override fun close() = this@bits.close()
}
