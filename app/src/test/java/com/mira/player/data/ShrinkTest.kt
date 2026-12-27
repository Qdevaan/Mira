package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShrinkTest {
  private val minute = 60_000L
  private val mega = 1_000_000L

  @Test
  fun `a large video can keep its size or lose some`() {
    val four = Shrink.of(Video("a", "a.mp4", width = 3840, height = 2160, durationMs = minute, size = 400 * mega))
    assertEquals(listOf(2160, 1440, 1080), four.map { it.side })
    assertTrue(four.zipWithNext().all { (large, small) -> large.bytes > small.bytes })
    // Upright is the same
    assertEquals(four, Shrink.of(Video("a", "a.mp4", width = 2160, height = 3840, durationMs = minute, size = 400 * mega)))
  }

  @Test
  fun `what is small already is left alone`() {
    assertEquals(emptyList<Shrink>(), Shrink.of(Video("a", "a.mp4", width = 1920, height = 1080, durationMs = 100 * minute, size = 800 * mega)))
    assertEquals(listOf(720, 480), Shrink.of(Video("a", "a.mp4", width = 1920, height = 1080, durationMs = 100 * minute, size = 3000 * mega)).map { it.side })
    assertEquals(emptyList<Shrink>(), Shrink.of(Video("a", "a.mp4", width = 1920, height = 1080, size = 3000 * mega)))
  }

  @Test
  fun `it never gets larger than it is, and an unknown size is no reason to refuse`() {
    assertEquals(listOf(480), Shrink.of(Video("a", "a.mp4", width = 854, height = 480, durationMs = minute, size = 100 * mega)).map { it.side })
    assertEquals(listOf(1080, 720, 480), Shrink.of(Video("a", "a.mp4", durationMs = minute, size = 100 * mega)).map { it.side })
  }
}
