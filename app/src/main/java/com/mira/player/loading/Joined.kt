package com.mira.player.loading

import android.media.MediaDataSource
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile

/** Many files read as if they were one. */
internal class Joined(files: List<File>) : Closeable {
  private class One(val file: File, val at: Long, val skip: Long, val length: Long)

  private val all: List<One>
  val size: Long
  private var last: Pair<One, RandomAccessFile>? = null

  init {
    var at = 0L
    all = files.map { file ->
      // In a stream that is only sound, each piece begins with a note about its time, which is in the way
      val skip = if (file.length() > 10) file.inputStream().use { stream -> ByteArray(10).also { stream.read(it) } }.let(::note) else 0
      One(file, at, skip, file.length() - skip).also { at += it.length }
    }.filter { it.length > 0 }
    size = at
  }

  private fun note(head: ByteArray): Long {
    if (head[0] != 'I'.code.toByte() || head[1] != 'D'.code.toByte() || head[2] != '3'.code.toByte()) return 0
    return 10L + (6..9).fold(0) { sum, i -> (sum shl 7) or (head[i].toInt() and 0x7F) }
  }

  /** How much there was. -1 at the end. */
  @Synchronized
  fun read(position: Long, into: ByteArray, offset: Int, count: Int): Int {
    if (count == 0) return 0
    if (position >= size) return -1
    var low = 0
    var high = all.size - 1
    while (low < high) {
      val middle = (low + high + 1) / 2
      if (all[middle].at <= position) low = middle else high = middle - 1
    }
    val one = all[low]
    val open = last?.takeIf { it.first === one }?.second ?: RandomAccessFile(one.file, "r").also {
      last?.second?.close()
      last = one to it
    }
    val inside = position - one.at
    open.seek(one.skip + inside)
    return open.read(into, offset, minOf(count.toLong(), one.length - inside).toInt())
  }

  @Synchronized
  override fun close() {
    last?.second?.close()
    last = null
  }

  fun forAndroid(): MediaDataSource = object : MediaDataSource() {
    override fun getSize() = this@Joined.size
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int) = read(position, buffer, offset, size)
    override fun close() = this@Joined.close()
  }
}

/** The clock of transport streams (.ts), which subtitles of HLS go by. */
internal object Clock {
  private const val PACKET = 188

  /** What it says at the first picture or sound, in 90 000ths of a second. Null for other files. */
  fun first(bytes: ByteArray): Long? {
    if (bytes.size < PACKET * 2 || bytes[0] != 0x47.toByte() || bytes[PACKET] != 0x47.toByte()) return null
    var at = 0
    fun of(place: Int) = bytes[place].toInt() and 0xFF
    while (at + PACKET <= bytes.size && of(at) == 0x47) {
      val begins = of(at + 1) and 0x40 != 0
      val control = of(at + 3) shr 4 and 3
      var place = at + 4
      if (control and 2 != 0) place += 1 + of(place)
      if (begins && control and 1 != 0 && place + 14 <= at + PACKET && of(place) == 0 && of(place + 1) == 0 && of(place + 2) == 1) {
        val stream = of(place + 3)
        if (stream in 0xC0..0xEF || stream == 0xBD || stream == 0xFD) {
          if (of(place + 7) and 0x80 != 0) {
            return (of(place + 9).toLong() shr 1 and 7 shl 30) or (of(place + 10).toLong() shl 22) or (of(place + 11).toLong() shr 1 shl 15) or
              (of(place + 12).toLong() shl 7) or (of(place + 13).toLong() shr 1)
          }
        }
      }
      at += PACKET
    }
    return null
  }
}
