package com.mira.player.ui

import androidx.compose.ui.graphics.Color
import com.mira.player.data.FileKind
import com.mira.player.data.Folder
import com.mira.player.data.Framing
import com.mira.player.data.Loadable
import com.mira.player.data.Many
import com.mira.player.data.Video
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the pages are made of, as far as it is nothing but numbers and words. */
class LookTest {
  private fun video(name: String, added: Long = 0, folder: String = "Films") = Video(name, name, "/storage/emulated/0/$folder/$name", 1, folder, 60_000, 10, 1920, 1080, added)

  private fun points(wide: Int, high: Int, what: (Int, Int) -> Int) = IntArray(wide * high) { (255 shl 24) or what(it % wide, it / wide) }

  @Test
  fun aDullFrameIsNoPicture() {
    val black = points(32, 18) { _, _ -> 0x000000 }
    val white = points(32, 18) { _, _ -> 0xFFFFFF }
    // White letters on black, as at the end of a film
    val names = points(32, 18) { x, y -> if (y in 8..9 && x % 3 == 0) 0xFFFFFF else 0x000000 }
    val scene = points(32, 18) { x, y -> if (y < 9) 0x3060C0 + x * 0x020100 else if ((x + y) % 4 < 2) 0xC08040 else 0x406020 }
    assertEquals(0f, Framing.score(black, 32), 0.001f)
    assertEquals(0f, Framing.score(white, 32), 0.001f)
    assertTrue("${Framing.score(names, 32)}", Framing.score(names, 32) < Framing.DULL)
    assertTrue("${Framing.score(scene, 32)}", Framing.score(scene, 32) > Framing.DULL * 2)
  }

  @Test
  fun aCutFollowsWhatThereIsToSee() {
    val empty = points(60, 30) { _, _ -> 0x203040 }
    val right = points(60, 30) { x, y -> if (x in 42..50 && y in 6..24) (if ((x + y) % 2 == 0) 0xF0D0B0 else 0x502010) else 0x203040 }
    assertEquals(0.5f, Framing.focus(empty, 60, 0.4f), 0.01f)
    assertTrue("${Framing.focus(right, 60, 0.4f)}", Framing.focus(right, 60, 0.4f) > 0.6f)
    // A cut stays inside of the picture, whatever it looks at
    for (focus in listOf(0f, 0.3f, 0.5f, 1f)) for (shape in listOf(0.56f, 1f, 1.78f, 3f)) {
      val (left, top, wide, high) = Framing.cut(1920, 1080, shape, focus)
      assertTrue(left >= 0 && top >= 0 && left + wide <= 1920 && top + high <= 1080)
      assertEquals(shape, wide.toFloat() / high, 0.01f)
    }
  }

  @Test
  fun looksForAPictureNeitherInTheTitleNorInTheNames() {
    assertEquals(listOf(0f), Framing.places(0))
    assertTrue(Framing.places(5_400_000).all { it in 0.05f..0.7f })
  }

  @Test
  fun aFilmKeepsItsHand() {
    assertEquals(handOf("Polar Night"), handOf("Polar Night"))
    assertTrue((1..60).map { handOf("Film $it") }.distinct().size == Hand.entries.size)
  }

  @Test
  fun aWallBeginsWithALargePicture() {
    val today = LocalDate.of(2026, 12, 20)
    fun at(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).atZone(ZoneId.systemDefault()).toEpochSecond()
    val some = (0 until 6).map { video("new $it", at(1)) }
    val wall = bricksOf(some, 3, today)
    // A large one with two beside it, and the others below
    assertEquals(listOf("Name", "Large", "One", "One", "One"), wall.map { it.javaClass.simpleName })
    assertEquals(3, (wall[1] as Brick.Large).videos.size)
    // Every picture is there once
    assertEquals(some.map { it.address }.toSet(), wall.flatMap { if (it is Brick.Large) it.videos else if (it is Brick.One) listOf(it.video) else emptyList() }.map { it.address }.toSet())
    assertEquals(listOf("Name", "One", "One"), bricksOf(some.take(2), 3, today).map { it.javaClass.simpleName })
    assertEquals(emptyList<Brick>(), bricksOf(emptyList(), 3, today))
  }

  @Test
  fun foldersGoByWhereTheyComeFrom() {
    assertEquals("WhatsApp", sourceOf("whatsapp video", "WhatsApp Video"))
    val all = sourcesOf(listOf("WhatsApp Video" to 5L, "WhatsApp Video Notes" to 9L, "Camera" to 7L).mapIndexed { n, (name, at) -> Folder(n.toLong(), name, listOf(video("$n", at, name))) })
    assertEquals("WhatsApp", all.first().name)
    assertEquals(2, all.first().videos.size)
  }

  @Test
  fun whatWasLookedForStandsOut() {
    val text = found("Base to north station, basement", "base", Color.Red)
    assertEquals(listOf(0 to 4, 23 to 27), text.spanStyles.map { it.start to it.end })
    assertEquals(0, found("Nothing", "  ", Color.Red).spanStyles.size)
  }

  @Test
  fun sizesAreSaidOnce() {
    assertEquals("214 of 369 MB", amount(214_000_000, 369_000_000))
    assertEquals("0.9 of 2.4 GB", amount(900_000_000, 2_400_000_000))
    assertEquals("3 MB of 2.4 GB", amount(3_000_000, 2_400_000_000))
    assertEquals("12 MB", amount(12_000_000, 0))
  }

  /** From a page one wants its films, and not each of its small pictures. From a list of links one wants all of them. */
  @Test
  fun aPageOffersItsFilmsFirst() {
    val all = listOf(Loadable("https://a/1.mp4", "1", FileKind.VIDEO, "mp4"), Loadable("https://a/2.jpg", "2", FileKind.PICTURE, "jpg"))
    assertEquals(setOf("https://a/1.mp4"), Many(all, "https://a/").usual.toSet())
    assertEquals(2, Many(all).usual.size)
  }

  @Test
  fun aPlaceNeedsNoDecimals() {
    assertEquals(3, columnsOf(androidx.compose.ui.unit.Dp(412f), Size.still, Size.seam, 3))
    assertEquals(2, columnsOf(androidx.compose.ui.unit.Dp(412f), Size.cell))
  }
}
