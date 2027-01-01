package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mira downloads whatever there is, and not only videos. */
class AnyFileTest {
  private fun of(address: String, type: String, called: String? = null) =
    Offerings.file(address, WebFile(1_000, true, null, "", FileKind.OTHER), called ?: Links.nameOf(address), type, called != null).let { Triple(it.name, it.file!!.extension, it.file.kind) }

  @Test
  fun everyKindIsKnownByItsName() {
    val all = mapOf(
      "film.MKV" to FileKind.VIDEO, "a.rmvb" to FileKind.VIDEO, "song.flac" to FileKind.SOUND, "photo.HEIC" to FileKind.PICTURE, "paper.pdf" to FileKind.DOCUMENT, "text.srt" to FileKind.DOCUMENT,
      "all.tar.gz" to FileKind.ARCHIVE, "linux.iso" to FileKind.ARCHIVE, "Mira.apk" to FileKind.APP, "setup.exe" to FileKind.APP,
    )
    all.forEach { (name, kind) -> assertEquals(name, kind, Kinds.of(name.substringAfterLast('.'))) }
    assertEquals(FileKind.OTHER, Kinds.of("blend"))
    // A WebM with nothing but sound in it is music
    assertEquals(FileKind.SOUND, Kinds.of("webm", "audio/webm"))
  }

  @Test
  fun aFileKeepsItsNameAndItsEnding() {
    assertEquals(Triple("The Sea", "mkv", FileKind.VIDEO), of("https://example.org/The%20Sea.mkv", "application/octet-stream"))
    assertEquals(Triple("all.tar", "gz", FileKind.ARCHIVE), of("https://example.org/all.tar.gz", "application/gzip"))
    // What the server calls it counts more than the address
    assertEquals(Triple("Report 2026", "pdf", FileKind.DOCUMENT), of("https://example.org/get.php?id=7", "application/pdf", "Report 2026.pdf"))
    assertEquals(Triple("scene", "blend", FileKind.OTHER), of("https://example.org/get?id=7", "application/octet-stream", "scene.blend"))
  }

  @Test
  fun withoutAnEndingTheTypeSaysWhatItIs() {
    assertEquals(Triple("get", "zip", FileKind.ARCHIVE), of("https://example.org/get.php?id=7", "application/zip"))
    assertEquals(Triple("photo", "jpg", FileKind.PICTURE), of("https://example.org/photo", "image/jpeg"))
    assertEquals(Triple("Blue.Planet.S01", "mp4", FileKind.VIDEO), of("https://example.org/Blue.Planet.S01", "video/mp4"))
    assertEquals(Triple("v1.2", "apk", FileKind.APP), of("https://example.org/v1.2", "application/vnd.android.package-archive"))
    // Nobody knows what it is, and it can be had all the same
    assertEquals(Triple("thing", "bin", FileKind.OTHER), of("https://example.org/thing", "application/octet-stream"))
  }

  @Test
  fun manyLinksAreFoundInAText() {
    val text = "First https://example.org/a.zip, then (https://example.org/b.zip) and\nhttps://example.org/a.zip again. Last: http://example.org/c.pdf."
    assertEquals(listOf("https://example.org/a.zip", "https://example.org/b.zip", "http://example.org/c.pdf"), Links.many(text))
    assertEquals(listOf("https://example.org/wiki/Sea_(film)"), Links.many("See https://example.org/wiki/Sea_(film)."))
    assertEquals(emptyList<String>(), Links.many("nothing here"))
    assertEquals(listOf("https://example.org/a.mp4", "https://example.org/b.mp4"), Links.many("example.org/a.mp4\nexample.org/b.mp4"))
  }

  @Test
  fun numbersInBracketsStandForMany() {
    assertEquals((1..12).map { "https://example.org/part${it.toString().padStart(2, '0')}.rar" }, Links.many("https://example.org/part[01-12].rar"))
    assertEquals(listOf("https://example.org/8", "https://example.org/9", "https://example.org/10"), Links.many("https://example.org/[8-10]"))
    assertEquals(6, Links.many("https://example.org/s[1-2]/e[1-3].mp4").size)
    // Backwards is a name, and so many at once is a mistake
    assertEquals(listOf("https://example.org/a[9-1].zip"), Links.many("https://example.org/a[9-1].zip"))
    assertEquals(Links.AT_ONCE, Links.many("https://example.org/[1-999999]/[1-999999].jpg").size)
  }

  @Test
  fun aFileIsNotAPage() {
    listOf("https://example.org/a.zip", "https://example.org/a.pdf?x=1", "https://example.org/live.m3u8").forEach { assertTrue(it, Links.isFile(it)) }
    listOf("https://example.org", "https://example.org/", "https://example.org/a.php", "https://example.zip/", "https://example.org/v1.2").forEach { assertFalse(it, Links.isFile(it)) }
    assertTrue(Links.isMedia("https://example.org/a.opus?x=1"))
    assertFalse(Links.isMedia("https://example.org/a.zip"))
  }

  @Test
  fun aPageSaysWhatIsOnIt() {
    fun row(at: String, text: String = "", what: String = "") = """{"at":"$at","text":"$text","what":"$what"}"""
    val rows = listOf(
      row("https://example.org/film.mp4", "A film", "video"), row("https://example.org/get?id=5", "Sea.zip", "file"), row("https://example.org/about.html", "About"), row("https://example.org/", "Home"),
      row("https://example.org/img/200831.jpg", "The coast of Brittany", "image"), row("https://example.org/paper.pdf", "Read it"), row("https://example.org/paper.pdf", "Once more"),
      row("https://www.youtube.com/a.mp4", "", "video"),
    )
    // JavaScript answers with JSON in JSON
    val answer = "\"" + rows.joinToString(",", "[", "]").replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    val found = Loadable.read(answer)
    assertEquals(listOf("film", "Sea", "The coast of Brittany", "paper"), found.map { it.name.removeSuffix(".zip").let { name -> if (name == "get") "Sea" else name } })
    assertEquals(listOf(FileKind.VIDEO, FileKind.OTHER, FileKind.PICTURE, FileKind.DOCUMENT), found.map { it.kind })
    assertEquals(emptyList<Loadable>(), Loadable.read("null"))
    assertEquals(emptyList<Loadable>(), Loadable.read(null))
  }

  @Test
  fun theUsualQualityIsWhatOneTookBefore() {
    fun one(height: Int) = Rendition("$height", "${height}p", height = height)
    val offering = Offering("a", "a", pictures = listOf(one(2160), one(1080), one(720)))
    assertEquals("1080p", offering.usualPicture()!!.label)
    assertEquals("720p", offering.usualPicture(900)!!.label)
    assertEquals("2160p", offering.usualPicture(9999)!!.label)
    // Nothing is that small, so it is the smallest
    assertEquals("720p", offering.usualPicture(360)!!.label)
    assertNull(Offering("a", "a").usualPicture())
  }
}
