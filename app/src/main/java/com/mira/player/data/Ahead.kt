package com.mira.player.data

/**
 * Reads large pieces from far away and hands out small ones, because every question takes its time.
 * [fetch] fills the array from the given place in the file, as far as told.
 */
class Ahead(private val size: Long, private val piece: Int = 1 shl 20, private val keep: Int = 6, private val fetch: (Long, ByteArray, Int) -> Unit) {
  private val pieces = object : LinkedHashMap<Long, ByteArray>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<Long, ByteArray>) = size > keep
  }

  /** Returns how much there was. Less than asked for only at the end of the file. */
  fun read(from: Long, length: Int, into: ByteArray, place: Int = 0): Int {
    var done = 0
    while (done < length && from + done < size) {
      val at = from + done
      val number = at / piece
      val start = number * piece
      val here = pieces[number] ?: ByteArray(minOf(piece.toLong(), size - start).toInt()).also {
        fetch(start, it, it.size)
        pieces[number] = it
      }
      val inside = (at - start).toInt()
      val part = minOf(length - done, here.size - inside)
      here.copyInto(into, place + done, inside, inside + part)
      done += part
    }
    return done
  }
}
