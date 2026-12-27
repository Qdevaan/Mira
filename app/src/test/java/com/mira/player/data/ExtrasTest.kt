package com.mira.player.data

import com.mira.player.player.Player
import com.mira.player.player.soften
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ExtrasTest {
  @get:Rule
  val folder = TemporaryFolder()

  private val chapters = listOf("Recap" to 0L, "Intro" to 30_000L, "Part A" to 120_000L, "End Credits" to 1_200_000L)

  @Test
  fun skipsWhatTheChaptersSay() {
    val skips = Skips.of(chapters, 1_290_000, null)
    assertEquals(listOf("Skip the recap", "Skip the intro", "Skip the credits"), skips.map { it.label })
    assertEquals(120_000L, Skips.at(skips, 31_000)?.endMs)
    assertNull(Skips.at(skips, 119_000))
    assertNull(Skips.at(skips, 500_000))
    assertEquals(1_290_000L, Skips.at(skips, 1_200_000)?.endMs)
  }

  @Test
  fun leavesOtherChaptersAlone() {
    val names = listOf("Opening the door", "Introducing Anna", "Chapter 1", "Edinburgh", "The Ending of an Era", "Operation")
    assertTrue(Skips.of(names.mapIndexed { i, name -> name to i * 60_000L }, 400_000, null).isEmpty())
    // An intro of an hour is none
    assertTrue(Skips.of(listOf("Intro" to 0L, "B" to 3_600_000L), 4_000_000, null).isEmpty())
  }

  @Test
  fun skipsWhatWasMarked() {
    val marked = Intro(10_000, 70_000)
    assertEquals(listOf(Skip("Skip the intro", 10_000, 70_000)), Skips.of(emptyList(), 1_000_000, marked))
    assertTrue(Skips.of(emptyList(), 60_000, marked).isEmpty())
    assertTrue(Skips.of(emptyList(), 1_000_000, Intro(70_000, 10_000)).isEmpty())
    assertTrue(Skips.of(emptyList(), 1_000_000, Intro(10_000)).isEmpty())
    assertEquals(1, Skips.of(chapters, 1_290_000, marked).count { it.label == "Skip the intro" })
  }

  private val day = 24 * 60 * 60 * 1000L

  @Test
  fun asksWhereOneWasOnlyAfterDays() {
    val seen = Seen(positionMs = 600_000, durationMs = 3_600_000, at = 100 * day)
    assertEquals(Player.Away(5, 600_000), Player.awaySince(seen, 105 * day + 7))
    assertNull(Player.awaySince(seen, 101 * day))
    assertNull(Player.awaySince(seen.copy(positionMs = 40_000), 110 * day))
    assertNull(Player.awaySince(seen.copy(done = true), 110 * day))
  }

  private fun video(name: String, size: Long, added: Long = 0, duration: Long = 5) = Video("content://$name", name, size = size, durationMs = duration, added = added)

  @Test
  fun findsCopies() {
    val content = mapOf("a" to "x", "b" to "x", "c" to "y", "d" to "z", "e" to null, "f" to null)
    val videos = listOf(video("b", 9, 2), video("a", 9, 1), video("c", 9), video("d", 8), video("e", 9), video("f", 9))
    assertEquals(listOf(listOf("a", "b")), CleanUp.copies(videos) { content[it.name] }.map { same -> same.map { it.name } })
  }

  @Test
  fun comparesTheContent() {
    val bytes = ByteArray(2_000_000) { (it % 251).toByte() }
    fun print(of: ByteArray) = CleanUp.fingerprint(of.size.toLong()) { of.inputStream() }
    assertEquals(print(bytes), print(bytes.copyOf()))
    for (at in listOf(0, bytes.size / 2 + 5, bytes.size - 1)) {
      assertFalse(print(bytes) == print(bytes.copyOf().also { it[at] = 99 }))
    }
    assertEquals(print(ByteArray(10)), print(ByteArray(10)))
    assertNull(CleanUp.fingerprint(5) { throw IOException() })
  }

  @Test
  fun hidesAndGivesBack() {
    val root = folder.newFolder()
    val file = File(root, "Movies/A film.mkv").apply {
      parentFile!!.mkdirs()
      writeText("film")
    }
    val vault = VaultFolder(root)
    val hidden = Hidden("some-id", "A film.mkv", file.path, 4)
    vault.hide(file, hidden)
    assertFalse(file.exists())
    assertEquals("film", vault.fileOf(hidden).readText())
    assertEquals(listOf(hidden), VaultFolder(root).all())
    assertTrue(File(vault.folder, ".nomedia").exists())
    // Nothing is overwritten when another one has its name by now
    file.writeText("another")
    val back = vault.giveBack(hidden)
    assertEquals("A film (2).mkv", back.name)
    assertEquals("film", back.readText())
    assertEquals("another", file.readText())
    assertTrue(vault.all().isEmpty())
  }

  @Test
  fun hidesNothingThatIsNotThere() {
    val vault = VaultFolder(folder.newFolder())
    try {
      vault.hide(File("nowhere"), Hidden("id", "x", "nowhere"))
      fail("It should say so")
    } catch (_: IOException) {
      assertTrue(vault.all().isEmpty())
    }
  }

  @Test
  fun asksOpenSubtitlesInTheirOrder() {
    assertEquals(
      "episode_number=3&languages=pt-br&moviehash=abc&query=the+wire&season_number=2",
      Online.query(Tidy("The Wire", 2, 3), "abc", "pt-BR"),
    )
    assertEquals("languages=en&query=inception&year=2010", Online.query(Tidy("Inception", year = 2010), null, "en"))
  }

  @Test
  fun readsTheirAnswer() {
    val answer = """{"total_count":3,"data":[
      {"id":"1","attributes":{"language":"en","download_count":900,"hearing_impaired":true,"release":"A","files":[{"file_id":11,"file_name":"a"}]}},
      {"id":"2","attributes":{"language":"en","download_count":5,"moviehash_match":true,"release":null,"files":[{"file_id":22,"file_name":"b"}]}},
      {"id":"3","attributes":{"language":"en","files":[]}}]}"""
    val offers = Online.offers(answer)
    assertEquals(listOf(22L, 11L), offers.map { it.file })
    assertEquals(Offer(22, "en", "b", 5, exact = true, forDeaf = false), offers.first())
    assertTrue(offers.last().forDeaf)
  }

  @Test
  fun numbersAFile() {
    // Each number is 1, there are 16384 of them, and the size is added
    val file = folder.newFile().apply { writeBytes(ByteArray(200_000) { if (it % 8 == 0) 1 else 0 }) }
    assertEquals("%016x".format(200_000 + 16_384), file.inputStream().channel.bits().use { Online.hash(it) })
    val small = folder.newFile().apply { writeBytes(ByteArray(10)) }
    assertNull(small.inputStream().channel.bits().use { Online.hash(it) })
  }

  @Test
  fun changesTheLightSoftly() {
    val now = floatArrayOf(0f, 0f, 100f)
    assertEquals(50f, soften(now, intArrayOf(0xFF640000.toInt()), 0.5f))
    assertArrayEquals(floatArrayOf(50f, 0f, 50f), now, 0.001f)
  }
}
