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
    assertEquals("Dark parts", SettingsWords.find("gamma").first().title)
    assertEquals("Size", SettingsWords.find("Size").first().title)
    assertTrue(SettingsWords.find("subtitles font").any { it.title == "Letters" })
    assertTrue(SettingsWords.find("xyz").isEmpty())
  }
}
