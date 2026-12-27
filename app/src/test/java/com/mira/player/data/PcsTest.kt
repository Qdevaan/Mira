package com.mira.player.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcsTest {
  private val file = ByteArray(1000) { (it % 251).toByte() }

  @Test
  fun `small pieces come out of large ones, and each is fetched once`() {
    var asked = 0
    val ahead = Ahead(1000, piece = 300, keep = 2) { from, into, length ->
      asked++
      file.copyInto(into, 0, from.toInt(), from.toInt() + length)
    }
    val out = ByteArray(400)
    assertEquals(400, ahead.read(250, 400, out))
    assertArrayEquals(file.copyOfRange(250, 650), out)
    assertEquals(3, asked)
    ahead.read(310, 100, out)
    ahead.read(610, 100, out)
    assertEquals(3, asked)
    // The first one had to go
    ahead.read(0, 10, out)
    assertEquals(4, asked)
  }

  @Test
  fun `a file ends where it ends`() {
    val ahead = Ahead(1000, piece = 300) { from, into, length -> file.copyInto(into, 0, from.toInt(), from.toInt() + length) }
    val out = ByteArray(100)
    assertEquals(40, ahead.read(960, 100, out))
    assertArrayEquals(file.copyOfRange(960, 1000), out.copyOf(40))
    assertEquals(0, ahead.read(1000, 100, out))
  }

  /** As a PC answers: names, kinds, remarks. */
  private fun answer(vararg shares: Triple<String, Int, String>): ByteArray {
    val out = ByteBuffer.allocate(4000).order(ByteOrder.LITTLE_ENDIAN)
    out.putInt(1).putInt(1).putInt(0x20000).putInt(shares.size).putInt(0x20004).putInt(shares.size)
    shares.forEachIndexed { i, share -> out.putInt(0x20008 + i * 8).putInt(share.second).putInt(0x2000C + i * 8) }
    fun text(it: String) {
      out.putInt(it.length + 1).putInt(0).putInt(it.length + 1).put("$it\u0000".toByteArray(Charsets.UTF_16LE))
      while (out.position() % 4 != 0) out.put(0)
    }
    shares.forEach {
      text(it.first)
      text(it.third)
    }
    out.putInt(shares.size).putInt(0).putInt(0)
    return out.array().copyOf(out.position())
  }

  private fun part(inside: ByteArray, last: Boolean): ByteArray =
    ByteBuffer.allocate(24 + inside.size).order(ByteOrder.LITTLE_ENDIAN).put(5).put(0).put(2).put(if (last) 2 else 0).putInt(0x10)
      .putShort((24 + inside.size).toShort()).putShort(0).putInt(1).putInt(inside.size).putInt(0).put(inside).array()

  private val some = answer(Triple("Videos", 0, "Mine"), Triple("C$", Int.MIN_VALUE, "Default share"), Triple("IPC$", 0x80000003.toInt(), ""), Triple("Printer", 1, "x"), Triple("Filme für alle", 0, ""))

  @Test
  fun `only the folders one can use are listed`() {
    assertEquals(listOf("Filme für alle", "Videos"), Shares.read(some))
    assertEquals(emptyList<String>(), Shares.read(answer()))
  }

  @Test
  fun `an answer may come in parts, and those in pieces`() {
    val all = part(some.copyOf(100), last = false) + part(some.copyOfRange(100, some.size), last = true)
    val rest = all.drop(30).chunked(50).map { it.toByteArray() }.iterator()
    assertArrayEquals(some, Shares.answer(all.copyOf(30), { rest.next() }, 2))
  }

  @Test
  fun `a refusal is no list`() {
    val no = part(some, last = true).also { it[2] = 3 }
    assertTrue(runCatching { Shares.answer(no, { ByteArray(0) }, 2) }.exceptionOrNull() is IOException)
    assertTrue(runCatching { Shares.answer(ByteArray(5), { ByteArray(0) }, 2) }.exceptionOrNull() is IOException)
  }

  @Test
  fun `the messages have the length they claim`() {
    for (message in listOf(Shares.hello(), Shares.question("192.168.1.5"), Shares.question("PC"))) {
      val head = ByteBuffer.wrap(message).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals(message.size, head.getShort(8).toInt())
      assertEquals(0, message.size % 4)
    }
    val question = Shares.question("PC")
    assertEquals(question.size - 24, ByteBuffer.wrap(question).order(ByteOrder.LITTLE_ENDIAN).getInt(16))
  }

  @Test
  fun `the PC tells its name`() {
    assertEquals(50, PcName.QUESTION.size)
    fun entry(name: String, kind: Int, group: Boolean) = name.padEnd(15).toByteArray() + byteArrayOf(kind.toByte(), if (group) 0x84.toByte() else 4, 0)
    val answer = ByteArray(56) + byteArrayOf(3) + entry("WORKGROUP", 0, true) + entry("LIVINGROOM", 0x20, false) + entry("LIVINGROOM", 0, false)
    assertEquals("LIVINGROOM", PcName.read(answer, answer.size))
    assertNull(PcName.read(answer, 80))
    assertNull(PcName.read(ByteArray(10), 10))
  }
}
