package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class LinesTest {
  private fun read(text: String) = Lines.read(text.toByteArray())

  @Test
  fun readsSrt() {
    val lines = read("\uFEFF1\r\n00:00:01,500 --> 00:00:03,000\r\n<i>Hello</i> there,\r\nfriend\r\n\r\n2\r\n01:00:00,000 --> 01:00:02,250\r\n{\\an8}Bye &amp; thanks\r\n")
    assertEquals(listOf(Line(1_500, 3_000, "Hello there,\nfriend"), Line(3_600_000, 3_602_250, "Bye & thanks")), lines)
  }

  @Test
  fun readsSrtWithoutEmptyLines() {
    assertEquals(listOf("One", "Two", "1984"), read("1\n00:00:01,000 --> 00:00:02,000\nOne\n2\n00:00:03,000 --> 00:00:04,000\nTwo\n\n3\n00:00:05,000 --> 00:00:06,000\n1984\n").map { it.text })
  }

  @Test
  fun readsVtt() {
    val lines = read("WEBVTT\n\nNOTE by someone\n\nintro\n00:01.000 --> 00:02.500 align:start\n<v Anna>Hi\n")
    assertEquals(listOf(Line(1_000, 2_500, "Hi")), lines)
  }

  @Test
  fun readsAss() {
    val lines = read(
      "[Script Info]\nTitle: x\n[V4+ Styles]\nFormat: Name, Fontname\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" +
        "Dialogue: 0,0:00:05.10,0:00:06.00,Default,,0,0,0,,{\\b1}Well, hello\\Nyou\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\\p1}m 0 0 l 1 1\n",
    )
    assertEquals(listOf(Line(5_100, 6_000, "Well, hello\nyou")), lines)
  }

  @Test
  fun readsOldLetters() {
    val bytes = "1\n00:00:01,000 --> 00:00:02,000\nCafé für dich\n".toByteArray(charset("windows-1252"))
    assertEquals("Café für dich", Lines.read(bytes).single().text)
  }

  @Test
  fun readsNothingFromSomethingElse() {
    assertTrue(Lines.read(ByteArray(400) { it.toByte() }).isEmpty())
    assertTrue(read("Just a text\n\nwith lines").isEmpty())
  }

  @Test
  fun finds() {
    val lines = listOf(Line(0, 1, "The café is closed"), Line(5, 6, "We need a bigger boat"), Line(9, 10, "Boats, everywhere"))
    assertEquals(listOf(0L), Lines.search(lines, "CAFE").map { it.startMs })
    assertEquals(listOf(5L), Lines.search(lines, "boat bigger").map { it.startMs })
    assertEquals(listOf(5L, 9L), Lines.search(lines, "boat").map { it.startMs })
    assertEquals(3, Lines.search(lines, "  ").size)
    assertEquals(listOf(-1, 0, 0, 1, 2), listOf(-1L, 0L, 4L, 5L, 100L).map { Lines.at(lines, it) })
  }

  /** The files are made by .github/scripts/make_samples.sh with FFmpeg and MKVToolNix, as the ones that people have. */
  private fun sample(name: String): File {
    val folder = System.getenv("SAMPLES")
    assumeTrue("There are no samples on this computer", folder != null)
    return File(folder, name).also { assertTrue("$name is missing", it.exists()) }
  }

  private fun inside(name: String, track: Int, useIndex: Boolean = true) = sample(name).inputStream().channel.bits().use { Inside.lines(it, track, useIndex) }

  private val expected = listOf(Line(1_000, 2_500, "The first line"), Line(4_000, 5_000, "Café, für dich\nand me"), Line(19_000, 21_000, "The last one"))

  @Test
  fun readsFromMkv() {
    for (index in listOf(true, false)) {
      assertEquals(expected, inside("ffmpeg.mkv", 3, index))
      assertEquals(expected, inside("ffmpeg.mkv", 4, index))
      assertEquals(expected, inside("mkvmerge.mkv", 2, index))
      assertEquals(expected, inside("live.mkv", 3, index))
    }
  }

  @Test
  fun readsFromMp4() = assertEquals(expected, inside("ffmpeg.mp4", 3))

  @Test
  fun readsNoTextFromOtherTracks() {
    assertNull(inside("ffmpeg.mkv", 1))
    assertNull(inside("ffmpeg.mkv", 9))
    assertNull(inside("ffmpeg.mp4", 1))
    assertNull(inside("other.avi", 1))
  }

  @Test
  fun survivesABrokenFile() {
    val whole = sample("ffmpeg.mkv").readBytes()
    val broken = File.createTempFile("broken", ".mkv").apply { writeBytes(whole.copyOf(whole.size * 2 / 3)) }
    assertNotNull(runCatching { broken.inputStream().channel.bits().use { Inside.lines(it, 3) } })
    broken.delete()
  }
}
