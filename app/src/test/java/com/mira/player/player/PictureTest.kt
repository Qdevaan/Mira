package com.mira.player.player

import com.mira.player.data.Comfort
import com.mira.player.data.Sharper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PictureTest {
  private val size = Bars.SIZE

  /** A grey picture with black where [black] says so. */
  private fun picture(black: (x: Int, y: Int) -> Boolean) = IntArray(size * size) { i -> if (black(i % size, i / size)) 0xFF050505.toInt() else 0xFF808080.toInt() }

  @Test
  fun `bars above and below are cut off`() {
    // A film in 2.39 to 1, in a file of 1920 by 1080
    val bars = Bars.of(picture { _, y -> y < 20 || y >= 140 })!!
    assertEquals("1920x812+0+134", bars.crop(1920, 1080))
  }

  @Test
  fun `bars at the sides are cut off`() {
    val bars = Bars.of(picture { x, _ -> x < 20 || x >= 140 })!!
    assertEquals("1440x1080+240+0", bars.crop(1920, 1080))
  }

  @Test
  fun `a picture without bars stays whole`() = assertNull(Bars.of(picture { _, _ -> false })!!.crop(1920, 1080))

  @Test
  fun `black on one side only is part of the picture`() = assertNull(Bars.of(picture { _, y -> y < 40 })!!.crop(1920, 1080))

  @Test
  fun `darkness tells nothing`() = assertNull(Bars.of(picture { _, _ -> true }))

  @Test
  fun `a dark scene makes the bars no larger`() {
    val dark = Bars.of(picture { _, y -> y < 50 || y >= 110 })!!
    val bright = Bars.of(picture { _, y -> y < 20 || y >= 140 })!!
    assertEquals(bright, dark.and(bright))
  }

  @Test
  fun `a logo in the bar is no picture`() {
    val bars = Bars.of(picture { x, y -> (y < 20 || y >= 140) && !(x in 140..146 && y in 4..9) })!!
    assertEquals(20 / 160f, bars.top)
  }

  @Test
  fun `subtitles in the lower bar are no picture`() {
    val bars = Bars.of(picture { x, y -> (y < 20 || y >= 140) && !(x in 40..120 && y in 146..152) })!!
    assertEquals("1920x812+0+134", bars.crop(1920, 1080))
  }

  @Test
  fun `numbers are even, as every decoder wants them`() {
    val (width, height, x, y) = Regex("""(\d+)x(\d+)\+(\d+)\+(\d+)""").matchEntire(Bars.of(picture { _, r -> r < 23 || r >= 137 })!!.crop(1279, 719)!!)!!.destructured
    assertEquals(1279, width.toInt() + 2 * x.toInt())
    assertEquals(719, height.toInt() + 2 * y.toInt())
    assertEquals(0, y.toInt() % 2)
  }

  @Test
  fun `the names of saved pictures tell where they are from`() {
    assertEquals("Inception (2010) 01-02-03.jpg", Pictures.nameFor("Inception (2010)", 3_723_400))
    assertEquals("Blue Planet, episode 1 05-07.jpg", Pictures.nameFor("Blue Planet, episode 1", 307_000))
    assertEquals("हिन्दी फ़िल्म 00.jpg", Pictures.nameFor("हिन्दी फ़िल्म", 0))
    assertEquals("Video 00.jpg", Pictures.nameFor("///", 0))
  }

  @Test
  fun `every filter is there`() {
    Sharper.entries.forEach { sharper ->
      Comfort.entries.forEach { comfort ->
        Shaders.names(sharper, comfort).forEach { assertTrue(it, File("src/main/assets/shaders/$it.glsl").exists()) }
      }
    }
    assertTrue(Shaders.names(Sharper.OFF, Comfort.OFF).isEmpty())
  }

  @Test
  fun `twice as loud is ten decibels`() {
    assertEquals(100.0, Sound.volume(1f), 0.01)
    assertEquals(146.8, Sound.volume(2f), 0.1)
    assertTrue(Sound.volume(Sound.MOST) <= 150)
    assertEquals(0.0, Sound.volume(1f, 0f), 0.01)
  }
}
