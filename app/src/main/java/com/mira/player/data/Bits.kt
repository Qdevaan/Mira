package com.mira.player.data

import android.media.MediaDataSource
import java.io.Closeable
import java.io.IOException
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

/** For what Android itself does with videos. */
fun Bits.forAndroid(): MediaDataSource = object : MediaDataSource() {
  override fun getSize() = this@forAndroid.size

  override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = try {
    if (size == 0) 0 else read(ByteBuffer.wrap(buffer, offset, size), position).let { if (it <= 0) -1 else it }
  } catch (e: IOException) {
    throw e
  } catch (e: Exception) {
    throw IOException(e)
  }

  override fun close() = this@forAndroid.close()
}
