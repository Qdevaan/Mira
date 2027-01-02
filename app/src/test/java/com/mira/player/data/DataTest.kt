package com.mira.player.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataTest {
  @get:Rule
  val folder = TemporaryFolder()

  private fun video(name: String, size: Long = 1, folder: String = "Films", added: Long = 0) =
    Video(address = "content://$name/$size", name = name, size = size, folder = folder, added = added)

  private val one = video("Show.S01E01.mkv")
  private val two = video("Show.S01E02.mkv")
  private val ten = video("Show.S01E10.mkv")
  private val later = video("show.S02E01.mkv")

  @Test
  fun groupsEpisodes() {
    val shows = Shows.of(listOf(ten, later, video("Film.2010.mkv"), two, one, video("Alone.S01E01.mkv")))
    assertEquals(listOf("Show"), shows.map { it.title })
    assertEquals(listOf(one, two, ten, later), shows.single().episodes)
  }

  @Test
  fun countsTheSameEpisodeOnce() {
    assertEquals(2, Shows.of(listOf(one, two, video("Show.S01E02.720p.mkv"))).single().episodes.size)
  }

  @Test
  fun aPieceDoesNotStandInForTheEpisode() {
    val piece = Video(address = "content://piece", name = "Show episode 1 52.mp4", durationMs = 3_000)
    val whole = Video(address = "content://whole", name = "Show.S01E01.mkv", durationMs = 1_500_000)
    assertEquals(listOf(whole, two), Shows.of(listOf(piece, whole, two)).single().episodes)
  }

  @Test
  fun keepsTheSignsOfEveryScript() {
    assertEquals("रामकहानी", Show.keyOf("राम कहानी"))
    assertEquals("theoffice", Show.keyOf("The Office!"))
  }

  @Test
  fun knowsWhatIsNext() {
    val show = Show("Show", listOf(one, two, ten))
    assertEquals(one, Shows.upNext(show, emptyMap()))
    assertEquals(one, Shows.upNext(show, mapOf(one.key to Seen(at = 5, positionMs = 60_000))))
    assertEquals(two, Shows.upNext(show, mapOf(one.key to Seen(at = 5, done = true))))
    assertEquals(ten, Shows.upNext(show, mapOf(one.key to Seen(at = 9), two.key to Seen(at = 10, done = true))))
    // All of it was watched
    assertEquals(one, Shows.upNext(show, mapOf(ten.key to Seen(at = 11, done = true))))
  }

  @Test
  fun onlyEpisodesFollowEachOther() {
    assertTrue(Shows.follows(one, two))
    assertFalse(Shows.follows(one, video("Other.S01E02.mkv")))
    assertFalse(Shows.follows(video("a.mkv"), video("b.mkv")))
  }

  @Test
  fun creditsCountAsTheEnd() {
    assertTrue(Seen.isDone(95_000, 100_000))
    assertFalse(Seen.isDone(90_000, 100_000))
    assertTrue(Seen.isDone(600_000 - 29_000, 600_000))
    assertFalse(Seen.isDone(5_000, 0))
  }

  @Test
  fun searches() {
    val all = listOf(one, video("Inception.2010.mkv", folder = "Downloads"))
    assertEquals(listOf(one), Library.search(all, "show 1"))
    assertEquals(1, Library.search(all, "DOWN incep").size)
    assertEquals(0, Library.search(all, "  ").size)
  }

  @Test
  fun sorts() {
    val a = video("b.mkv", 5, added = 1)
    val b = video("A.mkv", 9, added = 2)
    assertEquals(listOf(b, a), Library.sorted(listOf(a, b), SortBy.NAME))
    assertEquals(listOf(b, a), Library.sorted(listOf(a, b), SortBy.NEWEST))
    assertEquals(listOf(b, a), Library.sorted(listOf(a, b), SortBy.LARGEST))
    assertEquals(listOf(one, two, ten, later), Library.sorted(listOf(later, ten, two, one), SortBy.NAME))
  }

  @Test
  fun forgetsTheOldest() {
    val all = mapOf("a" to Seen(at = 1), "b" to Seen(at = 2)).with("c", Seen(at = 3), most = 2)
    assertEquals(setOf("b", "c"), all.keys)
  }

  private fun kept(file: File) = Kept(file, Settings.serializer(), Settings(), CoroutineScope(SupervisorJob() + Dispatchers.IO))

  @Test
  fun keepsSettings() {
    val file = File(folder.root, "settings.json")
    val settings = kept(file)
    settings.change { it.copy(skipSeconds = 30, voices = Voices.CLEARER) }
    val until = System.currentTimeMillis() + 5_000
    while (!file.exists() && System.currentTimeMillis() < until) Thread.sleep(10)
    assertEquals(settings.now, kept(file).now)
  }

  @Test
  fun survivesADamagedFile() {
    val file = File(folder.root, "settings.json").apply { writeText("{\"skipSec") }
    assertEquals(Settings(), kept(file).now)
    assertTrue(File(folder.root, "settings.json.damaged").exists())
  }

  @Test
  fun readsWhatANewerVersionWrote() {
    val file = File(folder.root, "settings.json").apply { writeText("""{"skipSeconds":15,"decoding":"MAGIC","more":1}""") }
    assertEquals(Settings(skipSeconds = 15), kept(file).now)
  }
}
