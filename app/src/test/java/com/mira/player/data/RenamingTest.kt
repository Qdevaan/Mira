package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenamingTest {
  @Test
  fun `a name keeps its ending and loses what no file may have`() {
    assertEquals("Holiday.mp4", Renaming.whole("Holiday", "VID_20260712.mp4"))
    assertEquals("What is this.mkv", Renaming.whole("  What / is: this?  ", "a.mkv"))
    // A dot in front would put it out of sight
    assertEquals("secret.mp4", Renaming.whole("..secret", "a.mp4"))
    assertEquals("The end.mp4", Renaming.whole("The end.", "a.mp4"))
    assertEquals("no ending", Renaming.whole("no ending", "file"))
    assertNull(Renaming.whole(" /:* ", "a.mp4"))
    assertNull(Renaming.whole("", "a.mp4"))
    // Long enough for every name, and short enough for every memory card
    listOf("ہ", "न", "a").forEach { letter -> assertTrue(Renaming.whole(letter.repeat(500), "a.webm")!!.toByteArray().size in 200..255) }
  }

  @Test
  fun `its subtitles go along, and nothing else does`() {
    assertTrue(Renaming.isBeside("Film.srt", "Film.mkv"))
    assertTrue(Renaming.isBeside("Film.en.srt", "Film.mkv"))
    assertTrue(Renaming.isBeside("Film.en.forced.ASS", "Film.mkv"))
    assertFalse(Renaming.isBeside("Film.mkv", "Film.mkv"))
    assertFalse(Renaming.isBeside("Film 2.srt", "Film.mkv"))
    assertFalse(Renaming.isBeside("Film.jpg", "Film.mkv"))
    assertFalse(Renaming.isBeside("Film.Part.Two.2024.en.srt", "Film.mkv"))
  }

  @Test
  fun `a name that says the same in fewer words`() {
    assertEquals("Dune Part Two (2024)", Renaming.tidied("Dune.Part.Two.2024.2160p.WEB-DL.x265.mkv"))
    assertEquals("Severance S02E04", Renaming.tidied("[group] Severance.S02E04.1080p.WEB.mkv"))
    assertEquals("Severance S01E04", Renaming.tidied("Severance - Episode 4.mkv"))
    // Nothing to win
    assertNull(Renaming.tidied("Dune Part Two (2024).mkv"))
    assertNull(Renaming.tidied("Holiday.mp4"))
    // And what a camera called it says when it was
    assertNull(Renaming.tidied("VID_20260712_184233.mp4"))
    assertNull(Renaming.tidied("VID-20260712-WA0004.mp4"))
  }

  @Test
  fun `what is remembered goes along`() {
    val seen = mapOf("a.mp4|5" to Seen(positionMs = 7), "b.mp4|6" to Seen(positionMs = 8))
    assertEquals(mapOf("b.mp4|6" to Seen(positionMs = 8), "c.mp4|5" to Seen(positionMs = 7)), seen.moved("a.mp4|5", "c.mp4|5"))
    assertEquals(seen, seen.moved("x", "y"))
    assertEquals(listOf("c", "b"), listOf("a", "b").moved("a", "c"))
    // Never twice
    assertEquals(listOf("b"), listOf("a", "b").moved("a", "b"))
  }

  @Test
  fun `the bin knows names and days`() {
    assertEquals("Film.mkv", Bin.named(".trashed-1801234567-Film.mkv"))
    assertEquals("Film.mkv", Bin.named("Film.mkv"))
    val day = 86_400_000L
    val one = Bin.Thrown(Video("a", "a.mp4"), goesAt = 30 * day)
    assertEquals(30, one.days(0))
    assertEquals(30, one.days(1))
    assertEquals(1, one.days(29 * day + 1))
    assertEquals(1, one.days(31 * day))
  }
}
