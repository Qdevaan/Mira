package com.mira.player.data

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Asks a PC for the names of the folders it shares. That is the one question that isn't about files, and has a language of its own (MS-SRVS over MS-RPCE). */
object Shares {
  /** [send] passes on a message and returns the beginning of the answer, [more] what follows. */
  fun of(server: String, send: (ByteArray) -> ByteArray, more: () -> ByteArray): List<String> {
    answer(send(hello()), more, HELLO_BACK)
    return read(answer(send(question(server)), more, ANSWER))
  }

  internal fun hello(): ByteArray = message(HELLO, 56) {
    putShort(4280).putShort(4280).putInt(0)
    putInt(1) // One language is on offer
    putShort(0).putShort(1)
    put(SHARES).putInt(3)
    put(PLAIN).putInt(2)
  }

  internal fun question(server: String): ByteArray {
    val name = "\\\\$server\u0000"
    val text = name.toByteArray(Charsets.UTF_16LE)
    val inside = 4 + 12 + (text.size + 3) / 4 * 4 + 16 + 4 + 4 + 8
    return message(QUESTION, 8 + inside) {
      putInt(inside).putShort(0).putShort(15)
      putInt(0x20000)
      putInt(name.length).putInt(0).putInt(name.length).put(text)
      while (position() % 4 != 0) put(0)
      // Names, kinds and remarks. Nothing is in the list yet
      putInt(1).putInt(1).putInt(0x20004).putInt(0)
      putInt(0)
      putInt(-1)
      putInt(0x20008).putInt(0)
    }
  }

  private fun message(kind: Int, size: Int, fill: ByteBuffer.() -> Unit): ByteArray {
    val all = 16 + size
    return ByteBuffer.allocate(all).order(ByteOrder.LITTLE_ENDIAN).apply {
      put(5).put(0).put(kind.toByte()).put(3)
      putInt(0x10)
      putShort(all.toShort()).putShort(0).putInt(1)
      fill()
    }.array()
  }

  /** A long answer comes in several parts. */
  internal fun answer(first: ByteArray, more: () -> ByteArray, wanted: Int): ByteArray {
    var bytes = first
    var inside = ByteArray(0)
    fun fill(size: Int) {
      while (bytes.size < size) bytes += more().also { if (it.isEmpty()) throw IOException("the answer breaks off") }
    }
    while (true) {
      fill(24)
      val head = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      if (head.get(2).toInt() != wanted) throw IOException("the PC answers with ${head.get(2)}")
      val size = head.getShort(8).toInt() and 0xFFFF
      if (size < 24) throw IOException("an answer of $size bytes")
      fill(size)
      inside += bytes.copyOfRange(24, size)
      if (head.get(3).toInt() and 2 != 0) return inside
      bytes = bytes.copyOfRange(size, bytes.size)
    }
  }

  /** The folders, without those that Windows shares for itself. */
  internal fun read(inside: ByteArray): List<String> {
    val from = ByteBuffer.wrap(inside).order(ByteOrder.LITTLE_ENDIAN)
    from.position(8)
    if (from.getInt() == 0) return emptyList()
    val count = from.getInt()
    if (from.getInt() == 0 || count == 0) return emptyList()
    if (count !in 0..10_000) throw IOException("$count folders")
    from.getInt()
    class Entry(val name: Boolean, val kind: Int, val remark: Boolean)
    val entries = List(count) { Entry(from.getInt() != 0, from.getInt(), from.getInt() != 0) }
    fun text(): String {
      from.getInt()
      from.getInt()
      val length = from.getInt()
      if (length < 0 || length * 2 > from.remaining()) throw IOException("a name of $length letters")
      val letters = ByteArray(length * 2).also(from::get)
      while (from.position() % 4 != 0 && from.hasRemaining()) from.get()
      return letters.toString(Charsets.UTF_16LE).trimEnd('\u0000')
    }
    return entries.mapNotNull { entry ->
      val name = if (entry.name) text() else ""
      if (entry.remark) text()
      // Zero is a folder. Printers and the like have other numbers
      name.takeIf { it.isNotEmpty() && !it.endsWith("$") && entry.kind and 0x0FFFFFFF == 0 }
    }.sortedBy { it.lowercase() }
  }

  private const val HELLO = 11
  private const val HELLO_BACK = 12
  private const val QUESTION = 0
  private const val ANSWER = 2
  private val SHARES = bytes("c84f324b7016d30112785a47bf6ee188")
  private val PLAIN = bytes("045d888aeb1cc9119fe808002b104860")

  private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

/** The name of a PC, asked for the old way (NetBIOS), because there is an answer without signing in. */
object PcName {
  val QUESTION: ByteArray = ByteArray(50).also { all ->
    all[1] = 1
    all[5] = 1
    all[12] = 0x20
    "CK".plus("A".repeat(30)).toByteArray().copyInto(all, 13)
    all[47] = 0x21
    all[49] = 1
  }

  fun read(answer: ByteArray, size: Int): String? {
    if (size < 57) return null
    val count = answer[56].toInt() and 0xFF
    for (i in 0 until count) {
      val at = 57 + i * 18
      if (at + 18 > size) return null
      val isGroup = answer[at + 16].toInt() and 0x80 != 0
      if (!isGroup && answer[at + 15].toInt() == 0) return String(answer, at, 15, Charsets.ISO_8859_1).trim().ifEmpty { null }
    }
    return null
  }
}
