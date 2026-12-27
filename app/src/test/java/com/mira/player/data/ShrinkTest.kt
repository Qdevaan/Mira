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
  fun `only what the phone can make is offered`() {
    val video = Video("a", "a.mp4", width = 3840, height = 2160, durationMs = minute, size = 400 * mega)
    val asked = ArrayList<Pair<Int, Int>>()
    val some = Shrink.of(video) { long, short ->
      asked += long to short
      if (short > 1440) null else if (short > 720) Shrink.Kind.H264 else Shrink.Kind.HEVC
    }
    assertEquals(listOf(1440 to Shrink.Kind.H264, 1080 to Shrink.Kind.H264, 720 to Shrink.Kind.HEVC), some.map { it.side to it.kind })
    assertTrue(3840 to 2160 in asked && 1280 to 720 in asked)
    // The older one needs more for the same picture
    assertTrue(some[1].bytes > Shrink.of(video).first { it.side == 1080 }.bytes)
    assertEquals(emptyList<Shrink>(), Shrink.of(video) { _, _ -> null })
  }

  @Test
  fun `less than what was asked for is noticed`() {
    val how = Shrink(720, 1, 1)
    assertTrue(how.isMet(1280, 720) && how.isMet(720, 1280) && how.isMet(1280, 704))
    assertTrue(!how.isMet(512, 288) && !how.isMet(-1, -1))
  }

  @Test
  fun `it never gets larger than it is, and an unknown size is no reason to refuse`() {
    assertEquals(listOf(480), Shrink.of(Video("a", "a.mp4", width = 854, height = 480, durationMs = minute, size = 100 * mega)).map { it.side })
    assertEquals(listOf(1080, 720, 480), Shrink.of(Video("a", "a.mp4", durationMs = minute, size = 100 * mega)).map { it.side })
  }
}
