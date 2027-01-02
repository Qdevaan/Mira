package com.mira.player.data

import com.mira.player.ui.Shelves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
  @Test
  fun findsTheAddressInWhatWasSharedOrTyped() {
    assertEquals("https://example.org/a.mp4", Links.find("  https://example.org/a.mp4 "))
    assertEquals("https://example.org/a.mp4?t=1&b=2", Links.find("Watch this: https://example.org/a.mp4?t=1&b=2, it is good"))
    assertEquals("HTTP://10.0.0.5:8080/live", Links.find("HTTP://10.0.0.5:8080/live"))
    assertEquals("rtsp://10.0.0.7/cam", Links.find("rtsp://10.0.0.7/cam"))
    assertEquals("https://example.org/films/a.mkv", Links.find("example.org/films/a.mkv"))
    listOf("", "holiday", "Blue Planet S01E02", "blue.planet", "9:16/3", "ftp:", "javascript:alert(1)", "file:///sdcard/a.mp4", "content://a/b").forEach { assertNull(it, Links.find(it)) }
  }

  @Test
  fun callsThemByWhatSaysTheMost() {
    assertEquals("Big.Buck.Bunny.mp4", Links.nameOf("https://example.org/films/Big.Buck.Bunny.mp4?token=x"))
    assertEquals("example.org", Links.nameOf("https://www.example.org/live/index.m3u8"))
    assertEquals("example.org", Links.nameOf("https://example.org"))
    assertEquals("The Sea.mkv", Links.nameOf("https://example.org/The%20Sea.mkv"))
    assertEquals("not an address", Links.nameOf("not an address"))
  }

  @Test
  fun saysWhatIsWrong() {
    assertNull(Links.trouble("https://example.org/a", 200, "video/mp4"))
    assertNull(Links.trouble("https://example.org/a.m3u8", 206, "application/vnd.apple.mpegurl"))
    assertNull(Links.trouble("https://example.org/a", 200, null))
    // Some servers call everything a page
    assertNull(Links.trouble("https://example.org/a.mp4?x=1", 200, "text/html"))
    assertEquals(Links.PAGE, Links.trouble("https://example.org/watch?v=1", 200, "text/html; charset=utf-8"))
    listOf(401, 403, 404, 410, 500, 503).forEach { assertNotNull(Links.trouble("https://example.org/a.mp4", it, "text/html")) }
    // Others are left to the engine
    assertNull(Links.check("rtsp://10.0.0.7/cam"))
  }

  @Test
  fun streamsWithTheSameNameAreNotTheSame() {
    val one = Link("https://a.example.org/index.m3u8").video()
    val other = Link("https://a.example.org/other/index.m3u8").video()
    assertEquals(one.name, other.name)
    assertNotEquals(one.key, other.key)
  }

  @Test
  fun knowsWhatIsOnTheInternet() {
    for (address in listOf("https://example.com/a.mp4", "http://192.168.1.20:8080/a.mkv", "rtsp://example.com/live", "rtmp://example.com/live/1", "ftp://example.com/a.avi")) {
      assertTrue(address, Link(address).video().run { web && streamed && !far })
    }
    for (address in listOf("content://media/external/video/media/12", "file:///sdcard/Movies/a.mp4", "/sdcard/Movies/a.mp4")) {
      assertTrue(address, Video(address, "a.mp4").run { !web && !streamed && !far })
    }
    assertTrue(Video("content://$FAR/1/a.mp4", "a.mp4").run { far && streamed && !web })
  }

  @Test
  fun keepsEachAddressOnce() {
    val all = Links.added(Links.added(Links.added(emptyList(), Link("a", 1)), Link("b", 2)), Link("a", 3))
    assertEquals(listOf(Link("a", 3), Link("b", 2)), all)
    assertEquals(50, (1..80).fold(emptyList<Link>()) { list, n -> Links.added(list, Link("$n")) }.size)
  }

  @Test
  fun aLinkCanBeGoneOnWith() {
    val film = Video(address = "content://1", name = "Film.mkv", size = 5, folderId = 1, folder = "Movies")
    val link = Link("https://example.org/a.mp4", 1)
    val seen = mapOf(film.key to Seen(20_000, 90_000, at = 5), link.address to Seen(30_000, 60_000, at = 9))
    val shelves = Shelves.of(listOf(film), seen, listOf(link), emptyList(), emptyMap())
    assertEquals(listOf(link.address, film.address), shelves.goOn.map { it.address })
    assertEquals(60_000L, shelves.goOn.first().durationMs)
    assertEquals(listOf(film), shelves.queueOf(film))
  }

  @Test
  fun fiveThousandVideosAreSortedInAMoment() {
    val videos = (1..5_000).map { Video(address = "content://$it", name = "Show.${it / 10}.S01E${it % 10 + 1}.1080p.x264.mkv", size = it.toLong(), folderId = it % 40L, folder = "Folder ${it % 40}") }
    val seen = videos.take(2_000).associate { it.key to Seen(20_000, 90_000, at = it.size) }
    Shelves.of(videos, seen, emptyList(), emptyList(), emptyMap())
    val from = System.nanoTime()
    val shelves = Shelves.of(videos, seen, emptyList(), videos.take(100).map { it.key }, emptyMap())
    val ms = (System.nanoTime() - from) / 1_000_000
    assertEquals(40, shelves.folders.size)
    assertTrue("$ms ms", ms < 1_000)
  }

  @Test
  fun whatCameLatelyIsAShelfOfItsOwn() {
    val now = 1_800_000_000L
    val day = 24L * 60 * 60
    val videos = (0..29).map { Video(address = "content://$it", name = "Clip $it.mp4", size = it + 1L, folderId = 1, folder = "Camera", added = now - it * day) }
    val seen = mapOf(videos[1].key to Seen(positionMs = 60_000, durationMs = 100_000), videos[2].key to Seen(durationMs = 100_000, done = true))
    val shelves = Shelves.of(videos.shuffled(), seen, emptyList(), emptyList(), emptyMap(), now = now * 1000)
    // The newest first, without the one that was begun and the one that was watched
    assertEquals(listOf(0, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13).map { videos[it].address }, shelves.fresh.map { it.address })
    // Three weeks later nothing of it is new
    assertTrue(Shelves.of(videos, seen, emptyList(), emptyList(), emptyMap(), now = (now + 21 * day) * 1000).fresh.isEmpty())
    // With a few videos the folders show the same
    // With only a few, all of them are there, however old
    assertEquals(4, Shelves.of(videos.take(4), emptyMap(), emptyList(), emptyList(), emptyMap(), now = (now + 90 * day) * 1000).fresh.size)
  }
}
