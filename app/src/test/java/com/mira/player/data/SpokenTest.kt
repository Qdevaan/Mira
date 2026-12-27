package com.mira.player.data

import com.mira.player.data.Spoken.Part
import com.mira.player.data.Spoken.Said
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenTest {
  private val hour = 3_600_000L

  @Test
  fun `it begins where one watches, goes on to the end, and then does the beginning`() {
    var spoken = Spoken()
    assertEquals(Part(120_000, 150_000), spoken.next(120_000, 200_000, whole = true))
    spoken = spoken.with(120_000, 180_000, emptyList(), "en")
    assertEquals(Part(180_000, 200_000), spoken.next(130_000, 200_000, whole = true))
    spoken = spoken.with(180_000, 200_000, emptyList(), "en")
    assertEquals(listOf(Part(120_000, 200_000)), spoken.parts)
    assertEquals(Part(0, 60_000), spoken.next(130_000, 200_000, whole = true))
    assertNull(spoken.next(130_000, 200_000, whole = false))
    assertFalse(spoken.isWhole(200_000))
    spoken = spoken.with(0, 60_000, emptyList(), null).with(60_000, 120_000, emptyList(), null)
    assertNull(spoken.next(130_000, 200_000, whole = true))
    assertTrue(spoken.isWhole(200_000))
    assertEquals("en", spoken.language)
  }

  @Test
  fun `who goes elsewhere gets that part first`() {
    val spoken = Spoken().with(0, 60_000, emptyList(), "en")
    assertEquals(Part(hour / 2, hour / 2 + 30_000), spoken.next(hour / 2, hour, whole = false))
    // And not twice what is there already
    assertEquals(Part(60_000, 80_000), spoken.with(80_000, 150_000, emptyList(), null).next(10_000, hour, whole = false))
  }

  @Test
  fun `it rests when it is far ahead`() {
    val spoken = Spoken().with(0, 700_000, emptyList(), "en")
    assertNull(spoken.next(10_000, hour, whole = false))
    assertEquals(Part(700_000, 760_000), spoken.next(10_000, hour, whole = true))
    assertEquals(Part(700_000, 760_000), spoken.next(200_000, hour, whole = false))
  }

  @Test
  fun `noise is not written down`() {
    fun said(vararg texts: String) = texts.mapIndexed { n, text -> Said(n * 1_000L, n * 1_000L + 900, text) }
    assertEquals(listOf("Go! (He laughs) Now", "No.", "No.", "Yes."), Spoken.tidy(said("[Music]", "Go! (He laughs) Now", "♪ ♪", "...", "No.", "No.", "No.", "No.", "Yes.", "(laughs)")).map { it.text })
  }

  @Test
  fun `a line begins when somebody speaks, not in the silence before`() {
    // 40 s of which somebody speaks from 22 s to 30 s, over a faint noise
    val samples = ShortArray(40 * 16_000) { n -> (if (n / 16_000 in 22..29) (if (n % 2 == 0) 9_000 else -9_000) else if (n / 16_000 in 0..9) 0 else 200).toShort() }
    val from = 100_000L
    fun tight(fromMs: Long, toMs: Long) = Spoken.tight(listOf(Said(from + fromMs, from + toMs, "And so")), from, samples).map { it.fromMs - from to it.toMs - from }
    assertEquals(listOf(21_900L to 29_700L), tight(500, 29_700))
    assertEquals(listOf(21_900L to 30_200L), tight(15_000, 40_000))
    // What is right already stays as it is, and so does what is only faint
    assertEquals(listOf(23_000L to 25_000L), tight(23_000, 25_000))
    assertEquals(listOf(12_000L to 15_000L), tight(12_000, 15_000))
    // Made up
    assertEquals(emptyList<Pair<Long, Long>>(), tight(1_000, 8_000))
    assertTrue(Spoken.isSilent(ShortArray(100) { 100 }))
  }

  @Test
  fun `a line that may go on is listened to again`() {
    val lines = listOf(Said(1_000, 30_000, "a"), Said(50_000, 59_900, "b"))
    assertEquals(lines.take(1) to 50_000L, Spoken.whole(lines, 0, 60_000, last = false))
    assertEquals(lines to 60_000L, Spoken.whole(lines, 0, 60_000, last = true))
    // One long line would never end otherwise
    val long = listOf(Said(1_000, 60_000, "a"))
    assertEquals(long to 60_000L, Spoken.whole(long, 0, 60_000, last = false))
  }

  @Test
  fun `the file can be read again`() {
    val spoken = Spoken().with(0, 60_000, listOf(Said(3_723_004, 3_724_000, "Later"), Said(1_000, 1_100, "Ask not"), Said(1_500, 4_000, " ")), "en")
    assertEquals("1\n00:00:01,000 --> 00:00:01,900\nAsk not\n\n2\n01:02:03,004 --> 01:02:04,000\nLater\n\n", spoken.srt())
    assertEquals(listOf("Ask not", "Later"), Lines.read(spoken.srt().toByteArray()).map { it.text })
  }
}
