package com.mira.player.data

import com.mira.player.player.Quiet
import com.mira.player.player.wordsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepingTest {
  @Test
  fun `a backup comes back as it was, without the key`() {
    val all = Backup(
      Settings(skipSeconds = 30, subtitleKey = "secret"), mapOf("a|1" to Seen(positionMs = 5, at = 9)), mapOf("show" to Intro(1, 2)),
      mapOf("a|1" to listOf(Mark(7, "here"))), listOf("a|1"), mapOf("Rainy days" to listOf("a|1")),
    )
    assertFalse("secret" in all.text())
    assertEquals(all.copy(settings = Settings(skipSeconds = 30), mira = 1), Backup.read(all.text()))
  }

  @Test
  fun `other files are no backup`() {
    assertNull(Backup.read("{}"))
    assertNull(Backup.read("no JSON"))
  }

  @Test
  fun `what was watched last counts`() {
    val here = mapOf("a" to Seen(positionMs = 1, at = 10), "b" to Seen(positionMs = 1, at = 10))
    val there = mapOf("a" to Seen(positionMs = 2, at = 5), "b" to Seen(positionMs = 2, at = 20), "c" to Seen(positionMs = 2, at = 1))
    assertEquals(listOf(1L, 2L, 2L), Backup.together(here, there).toSortedMap().values.map { it.positionMs })
  }

  @Test
  fun `bookmarks are in order, one for each place`() {
    val marks = listOf(Mark(5), Mark(9)).with(Mark(7, "x")).with(Mark(5, "new"))
    assertEquals(listOf(Mark(5, "new"), Mark(7, "x"), Mark(9)), marks)
    assertEquals(listOf(Mark(1), Mark(2)), Backup.marks(mapOf("a" to listOf(Mark(2))), mapOf("a" to listOf(Mark(1))))["a"])
  }

  @Test
  fun `a video goes into a collection and out of it again`() {
    val one = emptyMap<String, List<String>>().turned("Rainy days", "a").turned("Rainy days", "b")
    assertEquals(mapOf("Rainy days" to listOf("a", "b")), one)
    assertEquals(mapOf("Rainy days" to listOf("b")), one.turned("Rainy days", "a"))
    assertTrue(one.turned("Rainy days", "a").turned("Rainy days", "b").isEmpty())
    assertEquals(listOf("a", "b", "c"), Backup.collections(one, mapOf("Rainy days" to listOf("b", "c")))["Rainy days"])
  }

  @Test
  fun `words can be tapped, and what follows them stays with them`() {
    assertEquals(listOf("Hello,", "world!"), wordsOf("Hello, world!").map { it.first })
    assertTrue(wordsOf("Where is\nshe?").all { it.second })
    assertEquals(3, wordsOf("Where is\nshe?").size)
  }

  @Test
  fun `a breath is no silence`() {
    val quiet = Quiet()
    assertFalse(quiet.hears(-20.0, 1_000))
    assertFalse(quiet.hears(-60.0, 1_100))
    assertFalse(quiet.hears(-60.0, 1_300))
    assertTrue(quiet.hears(-60.0, 1_500))
    assertFalse(quiet.hears(-20.0, 1_560))
    assertFalse(quiet.hears(-60.0, 1_620))
  }

  @Test
  fun `no sound at all is quiet too`() {
    assertEquals(-120.0, Quiet.level("-inf")!!, 0.0)
    assertEquals(-31.5, Quiet.level("-31.5")!!, 0.0)
    assertNull(Quiet.level(null))
  }
}
