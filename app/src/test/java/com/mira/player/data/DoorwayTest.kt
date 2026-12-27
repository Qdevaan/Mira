package com.mira.player.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

class DoorwayTest {
  private val inside = ByteArray(700_000) { (it % 251).toByte() }
  private val opened = AtomicInteger()

  /** Every question after the [good] first ones fails, as often as told. */
  private inner class Film(private val good: Int = Int.MAX_VALUE, private var bad: Int = 0) : Bits {
    private var asked = 0
    override val size = inside.size.toLong()
    override fun read(into: ByteBuffer, from: Long): Int {
      if (asked++ >= good && bad-- > 0) throw IOException("the Wi-Fi is gone")
      val length = minOf(into.remaining().toLong(), size - from).toInt()
      into.put(inside, from.toInt(), length)
      return length
    }

    override fun close() = Unit
  }

  private fun doorway(film: () -> Bits = { Film() }) = Doorway(patienceMs = 2_500) { path ->
    if (path != "/pc/Films/A%20film%20%231.mkv") throw IOException("no such file")
    opened.incrementAndGet()
    film()
  }

  private val path = "/pc/Films/A%20film%20%231.mkv"

  private fun ask(address: String, range: String? = null) = (URL(address).openConnection() as HttpURLConnection).apply {
    if (range != null) setRequestProperty("Range", range)
    readTimeout = 10_000
  }

  @Test
  fun `the whole file comes through, and every part of it`() {
    val address = doorway().address(path)
    val whole = ask(address)
    assertEquals(200, whole.responseCode)
    assertArrayEquals(inside, whole.inputStream.use { it.readBytes() })

    val rest = ask(address, "bytes=650000-")
    assertEquals(206, rest.responseCode)
    assertEquals("bytes 650000-699999/700000", rest.getHeaderField("Content-Range"))
    assertArrayEquals(inside.copyOfRange(650_000, 700_000), rest.inputStream.use { it.readBytes() })

    assertArrayEquals(inside.copyOfRange(10, 21), ask(address, "bytes=10-20").inputStream.use { it.readBytes() })
    assertEquals(416, ask(address, "bytes=700000-").responseCode)
  }

  @Test
  fun `who does not know the secret gets nothing`() {
    val address = doorway().address(path)
    val port = URL(address).port
    assertEquals(404, ask("http://127.0.0.1:$port$path").responseCode)
    assertEquals(404, ask("http://127.0.0.1:$port/${"0".repeat(32)}$path").responseCode)
    assertEquals(0, opened.get())
    assertFalse(doorway().address(path).substringAfter("127.0.0.1:").substringAfter('/') == address.substringAfter("127.0.0.1:").substringAfter('/'))
  }

  @Test
  fun `a file that is not there is said to be so at once`() {
    assertEquals(502, ask(doorway().address("/pc/Films/other.mkv")).responseCode)
  }

  @Test
  fun `one who skips does not wait for the file to be opened again`() {
    val address = doorway().address(path)
    repeat(5) {
      ask(address, "bytes=${it * 1000}-${it * 1000 + 9}").inputStream.use { part -> part.readBytes() }
      Thread.sleep(100)
    }
    assertEquals(1, opened.get())
  }

  @Test
  fun `two can read at once`() {
    val address = doorway().address(path)
    val first = ask(address).inputStream
    assertEquals(inside[0].toInt(), first.read())
    assertArrayEquals(inside, ask(address).inputStream.use { it.readBytes() })
    assertArrayEquals(inside.copyOfRange(1, inside.size), first.use { it.readBytes() })
  }

  @Test
  fun `a short break is waited out`() {
    val address = doorway { Film(good = 2, bad = 1) }.address(path)
    assertArrayEquals(inside, ask(address).inputStream.use { it.readBytes() })
  }

  @Test
  fun `a long break ends it, and not as if it were the end of the file`() {
    val address = doorway { Film(good = 2, bad = 1000) }.address(path)
    val answer = ask(address)
    assertEquals(inside.size, answer.contentLength)
    // Java says nothing when less comes than was promised. The engine does
    val got = runCatching { answer.inputStream.use { it.readBytes() }.size }.getOrDefault(0)
    assertTrue("$got came", got < inside.size)
  }

  @Test
  fun `another device can ask what it is, read a page and take the file, until it is shut`() {
    val door = Doorway(everyone = true, secretBytes = 6, heads = { listOf("Content-Type: video/mp4") }, answers = { if (it == "/") Doorway.Answer("text/html", "<h1>ä</h1>") else null }) { Film() }
    val about = ask(door.address("/film.mp4")).apply { requestMethod = "HEAD" }
    assertEquals(200, about.responseCode)
    assertEquals("video/mp4", about.contentType)
    assertEquals(inside.size, about.contentLength)
    assertEquals("<h1>ä</h1>", ask(door.address("/")).inputStream.use { it.readBytes() }.decodeToString())
    assertArrayEquals(inside, ask(door.address("/film.mp4")).inputStream.use { it.readBytes() })
    val before = door.address("/film.mp4")
    door.shut()
    assertTrue(runCatching { ask(before).responseCode }.isFailure)
  }
}
