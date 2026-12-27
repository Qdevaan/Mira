package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowTest {
  private val hour = 3_600_000L

  private fun of(leadMs: Long, ownMs: Long, paused: Boolean = false, speed: Double = 1.0) = Follow.of(Lead("/a.mkv", leadMs, paused, speed), ownMs, hour)

  @Test
  fun `who is far away jumps, and who is near catches up`() {
    assertEquals(Follow(60_000, 1.0, false), of(60_000, 10_000))
    assertEquals(Follow(10_000, 1.0, false), of(10_000, 60_000))
    assertEquals(Follow(null, 1.0, false), of(10_000, 10_050))
    val late = of(10_000, 9_000)
    assertNull(late.seekToMs)
    assertTrue(late.speed > 1)
    assertTrue(of(10_000, 11_000, speed = 1.5).speed in 1.3..1.5)
  }

  @Test
  fun `only somebody in the same network can lead`() {
    listOf("http://192.168.1.5:40123/0a1b/Film.mkv?with", "http://10.0.2.2:8900/secret/a.mkv?with", "http://172.16.0.9:5000/x/a").forEach { assertTrue(it, Follow.isNear(it)) }
    listOf(
      "http://8.8.8.8:80/x/a?with", "http://example.com/a?with", "http://192.168.1.5.example.com:80/a?with", "http://192.168.1.5@example.com:80/a?with",
      "http://999.1.1.1:80/a", "https://192.168.1.5:80/a", "file:///a?with",
    ).forEach { assertFalse(it, Follow.isNear(it)) }
  }

  @Test
  fun `nobody can make it race`() {
    assertEquals(8.0, of(10_000, 10_000, speed = 1e9).speed, 0.0)
    assertEquals(1.0, of(10_000, 10_000, speed = Double.NaN).speed, 0.0)
  }

  @Test
  fun `both stop at the same picture`() {
    assertEquals(Follow(10_000, 1.0, true), of(10_000, 11_000, paused = true))
    assertEquals(Follow(null, 1.0, true), of(10_000, 10_100, paused = true))
  }

  @Test
  fun `at the end nobody jumps about`() {
    assertNull(of(hour - 100, 10_000).seekToMs)
  }

  /** As it goes on a phone: asked once a second, and the clocks of two chips are never quite the same. */
  @Test
  fun `they come together and stay together`() {
    var own = 8_000.0
    var speed = 1.0
    var lead = 10_000.0
    repeat(120) {
      val now = of(lead.toLong(), own.toLong())
      now.seekToMs?.let { own = it.toDouble() }
      speed = now.speed
      lead += 1_000
      own += 1_000 * speed * 0.999
    }
    assertEquals(lead, own, 200.0)
  }
}
