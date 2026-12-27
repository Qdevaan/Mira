package com.mira.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsWordsTest {
  @Test
  fun `everything the search finds is on a page`() {
    val pages = File("src/main/java").walk().filter { it.extension == "kt" && it.name != "SettingsWords.kt" }.joinToString("\n") { it.readText() }
    val missing = SettingsWords.all.map { it.title }.filter { "\"$it\"" !in pages }
    assertTrue("$missing", missing.isEmpty())
  }

  @Test
  fun `every page can be found`() = assertEquals(Part.entries.toSet(), SettingsWords.all.map { it.part }.toSet())

  @Test
  fun `other names lead there too`() {
    assertEquals("Shadows", SettingsWords.find("gamma").first().title)
    assertEquals("Size", SettingsWords.find("Size").first().title)
    assertTrue(SettingsWords.find("subtitles font").any { it.title == "Font" })
    assertTrue(SettingsWords.find("xyz").isEmpty())
  }

  @Test
  fun answersMoveToMoreLinesInsteadOfBeingCutOff() {
    assertEquals(4, sideBySide(4, 90f, 380f))
    assertEquals(2, sideBySide(4, 100f, 380f))
    assertEquals(3, sideBySide(5, 100f, 380f))
    assertEquals(1, sideBySide(3, 500f, 380f))
    assertEquals(1, sideBySide(0, 0f, 380f))
  }
}
