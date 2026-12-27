package com.mira.player.data

import com.google.zxing.qrcode.decoder.Decoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Read by the library that many scanners use. */
class QrTest {
  private fun read(code: List<BooleanArray>) = Decoder().decode(code.toTypedArray()).text

  @Test
  fun `what is written can be read, at every length`() {
    for (length in 1..106) {
      val text = (0 until length).joinToString("") { "http://192.168.1.23:45678/0a1b2c3d4e5f/Film%20" [it % 46].toString() }
      assertEquals(text, read(Qr.of(text)))
    }
    assertThrows(IllegalArgumentException::class.java) { Qr.of("x".repeat(107)) }
  }

  @Test
  fun `a stain on it does no harm`() {
    val code = Qr.of("http://192.168.178.123:45678/0a1b2c3d4e5f/")
    for (y in 12..15) for (x in 12..15) code[y][x] = false
    assertEquals("http://192.168.178.123:45678/0a1b2c3d4e5f/", read(code))
  }
}
