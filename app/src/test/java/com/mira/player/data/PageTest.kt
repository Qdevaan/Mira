package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Videos on web pages: which of what a page fetches is the one that is looked at, and what it is called. */
class PageTest {
  private val x = Sight(
    at = "https://x.com/oshtru/status/1577855540407197696", title = "Oshtru on X: \"gm ✨️ now I can post image and video. nice update.\" / X", social = "Oshtru (@oshtru) on X",
    about = "gm ✨️ now I can post image and video. nice update.", site = "X (formerly Twitter)", width = 720, height = 900, seconds = 30.005,
  )

  @Test
  fun `reads what a page answers`() {
    val sight = Sight.read(""""{\"at\":\"https://example.org/a\",\"width\":720,\"others\":[\"https://example.org/a.mp4\"],\"new\":1}"""")
    assertEquals(Sight(at = "https://example.org/a", width = 720, others = listOf("https://example.org/a.mp4")), sight)
    assertNull(Sight.read("null"))
    assertNull(Sight.read(null))
  }

  @Test
  fun aVideoIsNamedAfterWhoseItIsAndWhatTheySaid() {
    assertEquals("oshtru, gm ✨️ now I can post image and video. nice update", x.name)
    val tiktok = Sight(
      at = "https://www.tiktok.com/@scout2015/video/6718335390845095173", title = "Scramble up ur name & I’ll try to guess it😍❤️ #foryoupage #petsoftikt... | TikTok",
      social = "TikTok · Scout, Suki & Stella", about = "35.5K likes, 5468 comments. “Scramble up ur name & I’ll try to guess it😍❤️”", site = "TikTok",
    )
    assertEquals("scout2015, Scramble up ur name & I’ll try to guess it😍❤️", tiktok.name)
    val instagram = Sight(
      at = "https://www.instagram.com/reel/Chunk8-jurw/?l=1", title = "Instagram", social = "Instagram on Instagram: \"“Gingerton” @august_thegingercat (August) loves dressing up and posing for the camera.",
      about = "968K likes, 16K comments - instagram on August 26, 2022: \"“Gingerton”", site = "Instagram",
    )
    assertEquals("instagram", instagram.by)
    assertEquals("instagram, Gingerton” @august_thegingercat (August) loves dressing up", instagram.name)
  }

  @Test
  fun aNameIsNeverEmptyAndFitsAFile() {
    assertEquals("cute cat", Sight(at = "https://www.tiktok.com/", title = "#cute #cat").name)
    assertEquals("A film a b", Sight(at = "https://example.org/a", title = "A film: a/b").name)
    assertEquals("example.org", Sight(at = "https://example.org/").name)
    val long = Sight(at = "https://example.org/", title = "word ".repeat(60)).name
    assertTrue(long.length <= 60 && long.endsWith("word"))
    // Nobody is called like the address of a post without a name
    assertNull(Sight(at = "https://x.com/i/status/1").by)
    assertNull(Sight(at = "https://example.org/user/status/1").by)
  }

  @Test
  fun pagesAreToldFromVideos() {
    for (page in listOf("https://x.com/a/status/1", "https://vm.tiktok.com/ZM1/", "https://www.instagram.com/reel/a/", "https://m.facebook.com/watch?v=1", "https://redd.it/a")) assertTrue(page, Pages.isOne(page))
    for (other in listOf("https://example.org/a.mp4", "https://notx.com/", "https://x.com.example.org/")) assertFalse(other, Pages.isOne(other))
    assertTrue(Pages.isClosed("https://www.youtube.com/watch?v=a"))
    assertTrue(Pages.isClosed("https://youtu.be/a"))
    assertEquals("tiktok.com", Pages.nameOf("https://www.tiktok.com/@a/video/1?b=c|d"))
  }

  private fun picture(height: Int) = Rendition("$height", "${height}p", height = height) { emptyList() }

  @Test
  fun theListWithEverythingIsTakenAndNotThoseItLeadsTo() {
    val at = "https://video.twimg.com/ext_tw_video/1/pu/pl"
    val finds = Finds()
    finds.ask("$at/another.m3u8?tag=12")
    finds.ask("$at/master.m3u8?tag=12")
    finds.ask("$at/320x400/low.m3u8")
    finds.ask("$at/mp4a/32000/sound.m3u8")
    finds.ask("https://video.twimg.com/ext_tw_video/1/pu/vid/0/0/720x900/first.mp4")
    finds.ask("https://video.twimg.com/ext_tw_video/1/pu/vid/0/3000/720x900/piece.m4s")
    val asked = ArrayList<String>()
    val offering = finds.offer(x, of = { address ->
      asked += address
      when {
        "master" in address -> Offering(address, "a", pictures = listOf(picture(720), picture(320)), seconds = 30.0)
        // Another video of the same page
        "another" in address -> Offering(address, "b", pictures = listOf(picture(1080), picture(720)), seconds = 12.0)
        else -> Offering(address, "c", pictures = listOf(Rendition("only", "Original") { emptyList() }), seconds = 30.0)
      }
    }, head = { error("no files") })
    assertEquals(2, offering.pictures.size)
    assertEquals("$at/master.m3u8?tag=12", offering.address)
    assertEquals(x.name, offering.name)
    assertEquals(x.at, offering.page)
    assertEquals("oshtru", offering.by)
    assertTrue(asked.none { "another" in it || it.endsWith(".mp4") })
  }

  private fun piece(name: String, asset: Long, seconds: Int, from: Int): String {
    val about = Base64.getUrlEncoder().encodeToString("""{"vencode_tag":"dash","video_id":null,"xpv_asset_id":$asset,"duration_s":$seconds,"bitrate":1}""".toByteArray())
    return "https://instagram.example.fbcdn.net/o1/v/$name.mp4?_nc_cat=1&efg=$about&oh=abc&bytestart=$from&byteend=${from + 99}"
  }

  @Test
  fun filesInPiecesBecomeOneVideoWithSound() {
    val finds = Finds()
    // The next video of the page is fetched ahead
    finds.ask(piece("other", 2, 30, 0))
    for (from in listOf(0, 100, 200)) {
      finds.ask(piece("large", 1, 4, from))
      finds.ask(piece("small", 1, 4, from))
      finds.ask(piece("sound", 1, 4, from))
    }
    val looked = ArrayList<String>()
    val reel = Sight(at = "https://www.instagram.com/reel/a/", title = "Instagram", site = "Instagram", width = 720, height = 1280, seconds = 4.97)
    val offering = finds.offer(reel, of = { error("no lists") }, head = { address ->
      looked += address
      assertFalse("bytestart" in address || "byteend" in address)
      assertTrue("oh=abc" in address)
      when {
        "large" in address -> Loose(address, "avc1", 720, 1280, 1_949_801)
        "small" in address -> Loose(address, "avc1", 360, 640, 317_039)
        "sound" in address -> Loose(address, "mp4a", size = 60_000)
        else -> error(address)
      }
    })
    // Each file once
    assertEquals(3, looked.size)
    assertEquals(listOf("720p", "360p"), offering.pictures.map { it.label })
    assertEquals(1, offering.soundsOf(offering.pictures.first()).size)
    val size = offering.size(offering.pictures.first(), offering.sounds)
    assertTrue("$size", size in 2_000_000..2_020_000)
    // It can be asked again without the page
    assertEquals(offering.pictures.map { it.id }, Offerings.loose(offering.address, "a", offering.loose, offering.seconds).pictures.map { it.id })
  }

  @Test
  fun whatTheVideoItselfNamesComesFirst() {
    val source = "https://v16-webapp-prime.tiktok.com/video/tos/a/?a=1988&mime_type=video_mp4&tk=tt_chain_token"
    val finds = Finds()
    finds.ask("https://v16-webapp-prime.tiktok.com/video/tos/next/?a=1988&mime_type=video_mp4")
    assertTrue(finds.any)
    val offering = finds.offer(Sight(at = "https://www.tiktok.com/@a/video/1", source = source, seconds = 10.0), of = { Offering(it, "x", WebFile(100_000, true, null, "mp4", FileKind.VIDEO)) }, head = { Loose(it, "avc1") })
    assertEquals(source, offering.address)
    assertEquals("a", offering.by)
    assertTrue(offering.sounds.isEmpty())
  }

  @Test
  fun aFileWithNothingInItIsNotTheVideo() {
    val finds = Finds()
    finds.ask("https://v16.tiktok.com/video/real/?mime_type=video_mp4")
    val sight = Sight(at = "https://www.tiktok.com/@a/video/1", source = "https://v16.tiktok.com/video/empty.mp4", seconds = 10.0)
    fun ask(address: String) = Offering(address, "x", WebFile(if ("real" in address) 900_000 else 1_200, true, null, "mp4", FileKind.VIDEO))
    assertEquals("https://v16.tiktok.com/video/real/?mime_type=video_mp4", finds.offer(sight, of = ::ask, head = { Loose(it, "avc1") }).address)
    // And rather nothing than that
    assertThrows(Trouble::class.java) { Finds().offer(sight, of = ::ask, head = { Loose(it, "avc1") }) }
  }

  @Test
  fun theSoundOfAFileCanBeHadAlone() {
    val file = Offering("https://example.org/a.mp4", "x", WebFile(1_000_000, true, null, "mp4", FileKind.VIDEO))
    val offering = Finds().offer(Sight(at = "https://example.org/a", source = file.address, seconds = 10.0), of = { file }, head = { Loose(it, "avc1,mp4a", 720, 1280, 1_000_000) })
    assertEquals(file.file, offering.file)
    assertEquals(listOf(Offerings.ONLY_SOUND), offering.sounds.map { it.id })
    // Later, without the page
    val again = Offerings.loose(offering.address, "a", offering.loose, offering.seconds)
    assertEquals(listOf(Offerings.ONLY_SOUND), again.sounds.map { it.id })
    assertEquals(file.address, again.sounds.single().pieces!!().single().address)
    assertTrue(again.soundsOf(again.pictures.single()).isEmpty())
  }

  @Test
  fun aPageWithoutAVideoSaysSo() {
    val finds = Finds()
    finds.ask("https://example.org/picture.jpg")
    finds.ask("https://rr1.googlevideo.com/videoplayback?mime_type=video")
    assertFalse(finds.any)
    assertThrows(Trouble::class.java) { finds.offer(Sight(at = "https://example.org/")) }
    // What the server says about the first one is what one is told
    finds.ask("https://example.org/a.m3u8")
    val told = assertThrows(Trouble::class.java) { finds.offer(Sight(at = "https://example.org/"), of = { throw Trouble("locked") }) }
    assertEquals("locked", told.message)
  }

  private fun entry(codec: String, width: Int, height: Int): ByteArray {
    val tail = ByteArray(40)
    tail[24] = (width shr 8).toByte()
    tail[25] = width.toByte()
    tail[26] = (height shr 8).toByte()
    tail[27] = height.toByte()
    return "stsd".toByteArray() + ByteArray(7) + 1 + ByteArray(4) + codec.toByteArray() + tail
  }

  @Test
  fun theBeginningOfAFileTellsWhatIsInIt() {
    val picture = Heads.of(ByteArray(300) + entry("avc1", 720, 1280))!!
    assertEquals(listOf("avc1", 720, 1280, true), listOf(picture.codecs, picture.width, picture.height, picture.picture))
    val sound = Heads.of(ByteArray(12) + entry("mp4a", 0, 0))!!
    assertFalse(sound.picture)
    assertTrue(Heads.of(entry("vp09", 1080, 1920) + entry("mp4a", 0, 0))!!.picture)
    assertNull(Heads.of(ByteArray(5000)))
    assertNull(Heads.of("stsd".toByteArray()))
    // Locked by its makers
    assertThrows(Trouble::class.java) { Heads.of(entry("encv", 720, 1280)) }
  }
}
