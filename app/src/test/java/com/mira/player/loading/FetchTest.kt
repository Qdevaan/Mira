package com.mira.player.loading

import com.mira.player.data.Offerings
import com.mira.player.data.Piece
import com.mira.player.data.Trouble
import com.mira.player.data.Web
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random

class FetchTest {
  private val file = Random(1).nextBytes(3_000_000)

  /** How it behaves. */
  private var ranges = true
  private var most = 100
  private var breaks = 0
  private var perSecond = Int.MAX_VALUE
  private var tag = "\"one\""

  private val now = AtomicInteger()
  private var peak = 0
  private val asked = AtomicInteger()
  private val door = ServerSocket(0)
  private val address = "http://127.0.0.1:${door.localPort}/video.mp4"

  init {
    thread(isDaemon = true) {
      while (!door.isClosed) runCatching { door.accept() }.getOrNull()?.let { guest -> thread(isDaemon = true) { runCatching { guest.use(::answer) } } }
    }
  }

  private fun answer(guest: Socket) {
    val words = guest.getInputStream().bufferedReader()
    val rows = generateSequence { words.readLine()?.takeIf { it.isNotEmpty() } }.toList()
    val path = rows.first().split(' ')[1]
    val out = guest.getOutputStream()
    fun head(status: String, vararg more: String) = out.write((listOf("HTTP/1.1 $status", *more, "Connection: close").joinToString("\r\n") + "\r\n\r\n").toByteArray())
    if (path == "/moved") return head("302 Found", "Location: /video.mp4", "Content-Length: 0")
    if (path == "/round") return head("302 Found", "Location: /round", "Content-Length: 0")
    if (path == "/gone") return head("404 Not Found", "Content-Length: 0")
    if (path == "/silent") return Thread.sleep(20_000)
    val range = rows.firstOrNull { it.startsWith("Range:", ignoreCase = true) }?.substringAfter("bytes=")?.trim()
    val same = rows.firstOrNull { it.startsWith("If-Range:", ignoreCase = true) }?.substringAfter(':')?.trim()
    val here = now.incrementAndGet()
    try {
      if (here > most) return head("503 Too many", "Content-Length: 0")
      synchronized(this) { peak = maxOf(peak, here) }
      val count = asked.incrementAndGet()
      val part = ranges && range != null && (same == null || same == tag)
      val from = if (part) range!!.substringBefore('-').toInt() else 0
      val to = if (part) range!!.substringAfter('-').toIntOrNull()?.coerceAtMost(file.size - 1) ?: (file.size - 1) else file.size - 1
      if (part) head("206 Part", "Content-Range: bytes $from-$to/${file.size}", "Content-Length: ${to - from + 1}", "ETag: $tag", "Content-Type: video/mp4") else head("200 OK", "Content-Length: ${file.size}", "ETag: $tag", "Content-Type: video/mp4")
      var at = from
      // Breaks off in the middle a few times
      val end = if (count <= breaks) from + (to - from) / 2 else to + 1
      while (at < end) {
        val step = minOf(20_000, end - at)
        // Before, so that a connection is over as soon as the other side has everything
        if (perSecond < Int.MAX_VALUE) Thread.sleep(step * 1000L / perSecond)
        out.write(file, at, step)
        at += step
      }
      out.flush()
    } finally {
      now.decrementAndGet()
    }
  }

  @After
  fun close() = door.close()

  private inner class Memory(size: Int) {
    val bytes = ByteArray(size)
    val held = LongArray(1000)
    fun place(part: Part) = object : Place {
      override val held get() = this@Memory.held[part.index]
      override fun write(bytes: ByteArray, count: Int) {
        System.arraycopy(bytes, 0, this@Memory.bytes, (part.from + held).toInt(), count)
        this@Memory.held[part.index] += count.toLong()
      }
      override fun done() = Unit
      override fun close() = Unit
    }
  }

  private fun parts(each: Int, tag: String? = this.tag) = (file.indices step each).mapIndexed { n, from -> Part(n, address, from.toLong(), minOf(from + each, file.size) - 1L, tag) }
  private fun fetch(connections: Int) = Fetch(connections, wait = { 20 })

  @Test
  fun `several connections get the same file`() {
    val into = Memory(file.size)
    perSecond = 2_000_000
    runBlocking { fetch(6).run(parts(200_000), into::place) }
    assertArrayEquals(file, into.bytes)
    assertTrue("only $peak at once", peak in 4..8)
  }

  @Test
  fun `several are faster where each is slow`() {
    perSecond = 2_000_000
    fun time(connections: Int): Long {
      val start = System.nanoTime()
      runBlocking { fetch(connections).run(parts(200_000), Memory(file.size)::place) }
      return (System.nanoTime() - start) / 1_000_000
    }
    val one = time(1)
    val eight = time(8)
    assertTrue("$eight ms with eight, $one ms with one", eight * 2 < one)
  }

  @Test
  fun `goes on while the phone changes its network`() {
    perSecond = 3_000_000
    val into = Memory(file.size)
    val changes = thread(isDaemon = true) {
      repeat(8) {
        Thread.sleep(60)
        Web.anew()
      }
    }
    runBlocking { fetch(6).run(parts(100_000), into::place) }
    changes.join()
    assertArrayEquals(file, into.bytes)
  }

  @Test
  fun `stops at once while the server says nothing`() = runBlocking {
    val job = launch(Dispatchers.IO) { fetch(2).run(listOf(Part(0, address.replace("video.mp4", "silent"))), Memory(file.size)::place) }
    delay(500)
    val start = System.nanoTime()
    job.cancelAndJoin()
    val took = (System.nanoTime() - start) / 1_000_000
    assertTrue("$took ms", took < 3_000)
  }

  @Test
  fun `goes on where it broke off`() {
    breaks = 5
    val into = Memory(file.size)
    runBlocking { fetch(3).run(parts(500_000), into::place) }
    assertArrayEquals(file, into.bytes)
  }

  @Test
  fun `does with fewer where a server wants that`() {
    most = 2
    perSecond = 5_000_000
    val into = Memory(file.size)
    runBlocking { fetch(8).run(parts(200_000), into::place) }
    assertArrayEquals(file, into.bytes)
    assertTrue(peak <= 2)
  }

  @Test
  fun `a server that knows no parts still gives the file`() {
    ranges = false
    assertTrue(!Offerings.sizeOf(address).parts)
    val into = Memory(file.size)
    runBlocking { fetch(8).run(listOf(Part(0, address)), into::place) }
    assertArrayEquals(file, into.bytes)
    // Only a part is wanted, and all of it comes
    val part = Memory(100)
    runBlocking { fetch(1).run(listOf(Part(0, address, 1000, 1099)), { part.place(it.copy(from = 0)) }) }
    assertArrayEquals(file.copyOfRange(1000, 1100), part.bytes)
  }

  @Test
  fun `another file in the same place isn't mixed with the first`() {
    try {
      val old = parts(500_000)
      tag = "\"two\""
      runBlocking { fetch(2).run(old, Memory(file.size)::place) }
      fail("nobody noticed")
    } catch (told: Trouble) {
      assertTrue(told.message!!.contains("changed"))
    }
  }

  @Test
  fun `a pause ends it at once, and it goes on later`() {
    perSecond = 300_000
    val into = Memory(file.size)
    runBlocking {
      val job = CoroutineScope(Dispatchers.IO).launch { fetch(4).run(parts(500_000), into::place) }
      delay(700)
      val start = System.nanoTime()
      job.cancelAndJoin()
      assertTrue("took too long", System.nanoTime() - start < 2_000_000_000)
      val held = into.held.sum()
      assertTrue("$held", held in 1 until file.size)
      perSecond = Int.MAX_VALUE
      fetch(4).run(parts(500_000), into::place)
    }
    assertArrayEquals(file, into.bytes)
  }

  @Test
  fun `says what is wrong`() {
    assertEquals(200, Web.open(address.replace("/video.mp4", "/moved")).run { responseCode.also { disconnect() } })
    for (path in listOf("/round", "/gone")) {
      try {
        runBlocking { fetch(2).run(listOf(Part(0, address.replace("/video.mp4", path))), Memory(10)::place) }
        fail(path)
      } catch (told: Trouble) {
        assertTrue(Fetch.why(told).isNotEmpty())
      }
    }
    assertTrue(Fetch.why(java.net.UnknownHostException("x")).startsWith("No connection"))
    val broken = java.io.IOException("connection reset")
    assertTrue(Fetch.why(broken, online = false).startsWith("No connection"))
    assertTrue(Fetch.why(broken, online = true).startsWith("The connection breaks off"))
    assertTrue(Fetch.why(broken).startsWith("The connection breaks off"))
  }

  @Test
  fun `a long file is split without a gap`() {
    val pieces = Offerings.split(Piece(address, seconds = 100.0), 25, 10)
    assertEquals(listOf(0L to 10L, 10L to 10L, 20L to 5L), pieces.map { it.from to it.length })
    assertEquals(100.0, pieces.sumOf { it.seconds }, 0.001)
  }

  @Test
  fun `many files are read as one`() {
    val files = listOf("abc", "", "defgh", "i").map { text -> File.createTempFile("piece", null).apply { writeText(text); deleteOnExit() } }
    val note = File.createTempFile("piece", null).apply { writeBytes(byteArrayOf(73, 68, 51, 4, 0, 0, 0, 0, 0, 5) + "xxxxxjk".toByteArray()); deleteOnExit() }
    Joined(files + note).use { all ->
      assertEquals(11, all.size)
      val into = ByteArray(11)
      var at = 0
      while (at < 11) at += all.read(at.toLong(), into, at, 11 - at)
      assertEquals("abcdefghijk", String(into))
      assertEquals(-1, all.read(11, into, 0, 1))
      assertEquals(1, all.read(8, into, 0, 5))
    }
  }

  @Test
  fun `reads the clock of a stream`() {
    val bytes = ByteArray(188 * 3) { -1 }
    for (n in 0..2) bytes[n * 188] = 0x47
    bytes[1] = 0x40; bytes[2] = 0; bytes[3] = 0x10
    val at = 188
    // 900 000, as Apple's tools begin
    val time = 900_000L
    listOf(
      0x47, 0x41, 0x00, 0x10, 0, 0, 1, 0xE0, 0, 0, 0x80, 0x80, 5,
      0x21 or (time shr 30 shl 1).toInt(), (time shr 22 and 0xFF).toInt(), (time shr 15 and 0x7F shl 1 or 1).toInt(), (time shr 7 and 0xFF).toInt(), (time and 0x7F shl 1 or 1).toInt(),
    ).forEachIndexed { n, value -> bytes[at + n] = value.toByte() }
    assertEquals(900_000L, Clock.first(bytes))
    assertNull(Clock.first(ByteArray(1000)))
  }

  @Test
  fun `pieces of sound follow each other`() {
    val first = Beat(1000.0, null)
    // Three that came together claim the same time, then one says when it really is
    assertEquals(listOf(5000L, 6000L, 7000L, 8000L, 9000L), listOf(5000L, 5000L, 5001L, 8010L, 8010L).map(first::at))
    // Silence stays silence
    assertEquals(20_000L, first.at(20_000))
    // The next part begins before this one has ended
    val second = Beat(1000.0, 20_000)
    assertEquals(listOf(null, 21_000L, 22_000L), listOf(20_200L, 20_900L, 21_900L).map(second::at))
  }

  @Test
  fun `several pieces of sound in one are taken apart`() {
    fun piece(size: Int): ByteArray {
      val whole = size + 7
      return byteArrayOf(-1, 0xF1.toByte(), 0x50, (0x80 or (whole shr 11)).toByte(), (whole shr 3 and 0xFF).toByte(), (whole and 7 shl 5 or 0x1F).toByte(), 0xFC.toByte()) + ByteArray(size) { size.toByte() }
    }
    val all = piece(100) + piece(300) + piece(2100)
    val found = Adts.pieces(all.size) { all[it] }
    assertEquals(listOf(100, 300, 2100), found.map { it.size })
    assertEquals(listOf(7, 114, 421), found.map { it.at })
    // Without the notes nothing can be told apart, and what is cut off isn't one
    assertEquals(emptyList<Adts.Piece>(), Adts.pieces(100) { 0x21 })
    assertEquals(2, Adts.pieces(all.size - 1) { all[it] }.size)
  }
}
