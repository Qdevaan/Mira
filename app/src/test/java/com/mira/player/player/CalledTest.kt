package com.mira.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalledTest {
  @Test
  fun `files and codecs have the names that people know`() {
    assertEquals("MP4", Called.file("mov,mp4,m4a,3gp,3g2,mj2", "Film.mp4"))
    assertEquals("MOV", Called.file("mov,mp4,m4a,3gp,3g2,mj2", "IMG_1.MOV"))
    // The name lies
    assertEquals("MKV", Called.file("matroska,webm", "Film.avi"))
    assertEquals("WebM", Called.file("matroska,webm", "clip.webm"))
    assertEquals("M2TS", Called.file("mpegts", "00001.m2ts"))
    assertEquals("VOB", Called.file("mpeg", "VTS_01_1.VOB"))
    assertEquals("HLS stream", Called.file("hls", "master.m3u8"))
    assertNull(Called.file(null, "Film.mp4"))
    assertEquals("H.264", Called.codec("h264"))
    assertEquals("PCM", Called.codec("pcm_s16le"))
    assertEquals("Dolby Digital Plus", Called.codec("eac3"))
    assertEquals("SOMETHING NEW", Called.codec("something_new"))
    assertNull(Called.codec(""))
    assertEquals("5.1", Called.channels(6))
    assertEquals("23.976 fps", Called.rate(23.976))
    assertEquals("25 fps", Called.rate(25.0))
    assertEquals("44.1 kHz", Called.pitch(44100))
    assertEquals("48 kHz", Called.pitch(48000))
  }

  @Test
  fun `sound without a file around it is known by its name`() {
    assertEquals("truehd", Bare.kindOf("Atmos.THD"))
    assertEquals("dts", Bare.kindOf("x.7.1.dts"))
    assertNull(Bare.kindOf("Film.mkv"))
    assertNull(Bare.kindOf("dts"))
  }

  @Test
  fun `two places tell how subtitles drift`() {
    // Made for 25 pictures a second, and two seconds late from the start
    val real = 25 / 23.976
    fun fits(own: Double, speed: Double) = (own * real + 2).let { at -> Drift.Anchor(at, at - own * speed, speed) }
    val (speed, delay) = Drift.between(fits(100.0, 1.0), fits(5000.0, 1.0))!!
    assertEquals(real, speed, 1e-9)
    assertEquals(2.0, delay, 1e-6)
    // Also if one tried another speed in between
    val (again, _) = Drift.between(fits(100.0, 1.0), fits(5000.0, 1.001))!!
    assertEquals(real, again, 1e-9)
    assertNull(Drift.between(fits(100.0, 1.0), fits(120.0, 1.0)))
    assertNotNull(Drift.common(1 / real))
    assertEquals(25 / 24.0, Drift.common(25 / 24.0)!!, 0.0)
    assertNull(Drift.common(1.02))
    assertTrue(Drift.COMMON.size == 3)
  }
}
