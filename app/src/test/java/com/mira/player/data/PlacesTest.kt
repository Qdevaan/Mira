package com.mira.player.data

import com.mira.player.ui.Shelves
import com.mira.player.ui.mosaic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {
  private fun video(path: String, width: Int = 1920, height: Int = 1080): Video {
    val folder = path.substringBeforeLast('/')
    return Video("file://$path", path.substringAfterLast('/'), path, folder.hashCode().toLong(), folder.substringAfterLast('/'), 60_000, 1, width, height, 1)
  }

  @Test
  fun `what the camera and the messengers leave is personal`() {
    listOf(
      "DCIM/Camera", "DCIM", "DCIM/Screen recordings", "WhatsApp/Media/WhatsApp Video", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent",
      "Movies/Instagram", "Pictures/Telegram", "Movies/Messenger", "Bluetooth", "Movies/Screen recordings",
    ).forEach { assertEquals(it, Place.PERSONAL, Places.guess(it)) }
    listOf("Movies", "Download", "Movies/Blue Planet", "Movies/Online courses", "Movies/Signals", "Series/Line of Duty", "Imogen").forEach { assertEquals(it, Place.MAIN, Places.guess(it)) }
  }

  @Test
  fun `a folder is the same on the phone and on a card`() {
    assertEquals("DCIM/Camera", Places.keyOf(video("/storage/emulated/0/DCIM/Camera/a.mp4")))
    assertEquals("DCIM/Camera", Places.keyOf(video("/storage/1A2B-3C4D/DCIM/Camera/a.mp4")))
  }

  @Test
  fun `what is personal is never on the first page, and what is picked counts more`() {
    val film = video("/storage/emulated/0/Movies/Film.mkv")
    val child = video("/storage/emulated/0/DCIM/Camera/child.mp4")
    val chat = video("/storage/emulated/0/WhatsApp/Media/chat.mp4")
    fun shelves(places: Map<String, Place>) = Shelves.of(listOf(film, child, chat), emptyMap(), emptyList(), emptyList(), emptyMap(), posters = false, places = places)
    val plain = shelves(emptyMap())
    assertEquals(listOf(film), plain.main.all)
    assertEquals(listOf(film), plain.fresh)
    assertEquals(setOf(child, chat), plain.personal.all.toSet())
    val picked = shelves(mapOf("DCIM/Camera" to Place.MAIN, "WhatsApp/Media" to Place.NOWHERE))
    assertEquals(setOf(film, child), picked.main.all.toSet())
    assertTrue(picked.personal.empty)
    // Otherwise nobody could bring it back
    assertEquals(3, picked.folders.size)
  }

  @Test
  fun `a wall of pictures has every one of them, and no row is much too wide or narrow`() {
    val videos = (1..60).map { if (it % 3 == 0) video("/a/$it.mp4", 1080, 1920) else video("/a/$it.mp4") }
    val rows = mosaic(videos, 3f)
    assertEquals(videos, rows.flatten())
    rows.dropLast(1).forEach { row ->
      val wide = row.sumOf { com.mira.player.ui.shapeOf(it).toDouble() }
      assertTrue("$wide", wide in 2.0..4.0)
    }
    assertTrue(mosaic(emptyList(), 3f).isEmpty())
  }
}
