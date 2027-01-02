package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EverywhereTest {
  @get:Rule
  val folder = TemporaryFolder()

  private fun phone(vararg files: String): File = folder.newFolder().also { root ->
    files.forEach { name -> File(root, name).apply { parentFile!!.mkdirs(); writeText("x") } }
  }

  private fun File.names(paths: List<String>?) = paths!!.map { File(it).relativeTo(this).path.replace('\\', '/') }.toSet()

  @Test
  fun `every folder is looked into, also those out of sight`() {
    val root = phone(
      "a.mp4", "Movies/b.MKV", "Movies/deep/deeper/deepest/c.vob", "Movies/.secret/d.mp4", "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/e.mp4", "Movies/f.jpg", "Movies/g", "Movies/Tears.of.Steel.2012/h.avi",
      // A folder that is called like a video
      "Movies/folder.mp4/i.webm",
    )
    assertEquals(
      setOf("a.mp4", "Movies/b.MKV", "Movies/deep/deeper/deepest/c.vob", "Movies/.secret/d.mp4", "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/e.mp4", "Movies/Tears.of.Steel.2012/h.avi", "Movies/folder.mp4/i.webm"),
      root.names(Everywhere(listOf(root)).paths()),
    )
  }

  @Test
  fun `what was thrown away or belongs to other apps stays there`() {
    val root = phone(
      "Android/data/com.other/files/a.mp4", "Android/obb/com.other/b.mp4", ".Trash/c.mp4", "DCIM/.thumbnails/d.mp4", "DCIM/.trashed-1234-e.mp4", "Movies/.pending-99-f.mp4", "LOST.DIR/g.mp4", ".Mira private/h.mp4", "\$RECYCLE.BIN/i.mp4",
      "Movies/Android/data/j.mp4",
    )
    assertEquals(setOf("Movies/Android/data/j.mp4"), root.names(Everywhere(listOf(root)).paths()))
  }

  @Test
  fun `one sees how far it is, and it never goes back`() {
    val roots = listOf(phone("a/1.mp4", "a/b/2.mp4", "a/b/c/3.mp4", "d/4.mp4", "e/5.jpg"), phone("x/6.mp4"))
    val steps = ArrayList<Triple<Int, Int, Float>>()
    val found = Everywhere(roots) { videos, folders, part -> steps += Triple(videos, folders, part) }.paths()
    assertEquals(5, found!!.size)
    assertEquals(Triple(5, 5, 1f), steps.last())
    steps.zipWithNext { before, after -> assertTrue("$before $after", after.first >= before.first && after.second >= before.second && after.third >= before.third) }
    assertTrue(steps.first().third < 0.1f)
  }

  @Test
  fun `it stops when one leaves`() {
    var left = 2
    assertNull(Everywhere(listOf(phone("a/1.mp4", "b/2.mp4", "c/3.mp4")), { left-- > 0 }).paths())
  }

  @Test
  fun `a missing card is no trouble`() = assertEquals(emptyList<String>(), Everywhere(listOf(File("/nowhere"))).paths())

  @Test
  fun `out of sight is what has a dot or a mark above it`() {
    val marked = setOf("/storage/emulated/0/Films")
    fun tucked(path: String) = Everywhere.isTucked(path) { it in marked }
    assertTrue(tucked("/storage/emulated/0/Movies/.secret/a.mp4"))
    assertTrue(tucked("/storage/emulated/0/Movies/.secret/more/a.mp4"))
    assertTrue(tucked("/storage/emulated/0/Movies/.a.mp4"))
    assertTrue(tucked("/storage/emulated/0/Films/a.mp4"))
    assertTrue(tucked("/storage/emulated/0/Films/more/a.mp4"))
    assertFalse(tucked("/storage/emulated/0/Movies/a.vob"))
    assertFalse(tucked("/storage/1A2B-3C4D/a.vob"))
  }

  @Test
  fun `the same rules hold for what Android lists`() {
    assertTrue(Everywhere.isWanted("/storage/emulated/0/Movies/a.mp4"))
    assertTrue(Everywhere.isWanted("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/.Statuses/a.mp4"))
    for (path in listOf("/storage/emulated/0/Android/data/com.other/a.mp4", "/storage/1A2B-3C4D/Android/obb/a.mp4", "/storage/emulated/0/DCIM/.trashed-12-a.mp4", "/storage/emulated/0/.Mira private/a.mp4")) assertFalse(path, Everywhere.isWanted(path))
  }

  @Test
  fun `what was looked up once stays known, unless the file is another one`() {
    val one = Stray(1, "/storage/emulated/0/Movies/.x/a.mp4", 2, "x", 1000, 5, tucked = true)
    val known = one.copy(durationMs = 60_000, width = 1920, height = 1080, hdr = true)
    assertEquals(known, one.knowing(known))
    assertEquals(one, one.knowing(null))
    assertEquals(one.copy(size = 2000), one.copy(size = 2000).knowing(known))
    val video = known.video()
    assertTrue(video.loose && video.tucked && video.hdr)
    assertEquals(0L, one.video().durationMs)
  }

  @Test
  fun `folders out of sight aren't shown until somebody says so, but what friends sent is`() {
    assertEquals(Spot.NOWHERE, Places.guess("Movies/.secret", tucked = true))
    assertEquals(Spot.NOWHERE, Places.guess("DCIM/.hidden", tucked = true))
    assertEquals(Spot.PERSONAL, Places.guess("Android/media/com.whatsapp/WhatsApp/Media/.Statuses", tucked = true))
    val video = Stray(1, "/storage/emulated/0/Movies/.x/a.mp4", 2, "x", 1000, 5, tucked = true).video()
    assertEquals(Spot.NOWHERE, Places.of(video, emptyMap()))
    assertEquals(Spot.MAIN, Places.of(video, mapOf("Movies/.x" to Spot.MAIN)))
    // All of them together, and still one of them not
    val all = mapOf(Places.TUCKED to Spot.MAIN)
    assertEquals(Spot.MAIN, Places.of(video, all))
    assertEquals(Spot.PERSONAL, Places.of(video.copy(path = "/storage/emulated/0/DCIM/.x/a.mp4"), all))
    assertEquals(Spot.NOWHERE, Places.of(video, all + ("Movies/.x" to Spot.NOWHERE)))
    assertEquals(Spot.NOWHERE, Places.of(video, mapOf(Places.TUCKED to Spot.NOWHERE)))
  }

  @Test
  fun `what the engine says about a video doesn't make it another one`() {
    val old = Stray(7, "/storage/emulated/0/Movies/Rare.Bird.2017.vob", 3, "Movies", size = 20_000, added = 5, durationMs = 0).video()
    val told = old.knowing(Facts(20_000, 720, 576))
    assertEquals(old.key, told.key)
    assertEquals(old.address, told.address)
    assertEquals(listOf(20_000L, 720L, 576L), listOf(told.durationMs, told.width.toLong(), told.height.toLong()))
    assertEquals(old, old.knowing(null))
  }
}
