package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CourseTest {
  @Test
  fun `what is left counts what is begun, too`() {
    val videos = (1..4).map { Video("content://$it", "$it.mp4", durationMs = 100_000, size = it.toLong()) }
    val seen = mapOf(videos[0].key to Seen(done = true), videos[1].key to Seen(positionMs = 40_000))
    assertEquals(Course(1, 4, 260_000, 0.35f), Course.of(videos, seen))
    assertEquals(Course(0, 0, 0, 0f), Course.of(emptyList(), seen))
  }
}
