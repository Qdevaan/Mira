package com.mira.player

import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrTest {
  @After
  fun back() = Tongue.use("en", emptyMap())

  @Test
  fun `words are filled in, and only once`() {
    assertEquals("Delete “{1}”?", tr("Delete “{0}”?", "{1}", "x"))
    assertEquals("{0}", tr("{0}"))
    Tongue.use("de", mapOf("Delete “{0}”?" to "„{0}“ löschen?", "{0} videos" to "Ein Video | {0} Videos"))
    assertEquals("„A“ löschen?", tr("Delete “{0}”?", "A"))
    assertEquals("Ein Video", trn(1, "1 video", "{0} videos"))
    assertEquals("5 Videos", trn(5, "1 video", "{0} videos"))
    // What isn't translated stays English
    assertEquals("Settings", tr("Settings"))
    assertEquals("2 films", trn(2, "1 film", "{0} films"))
  }

  @Test
  fun `each language counts in its own way`() {
    assertEquals(listOf(0, 1, 2, 3, 3, 4, 4, 5, 3), listOf(0, 1, 2, 3, 10, 11, 99, 100, 103).map { Tongue.form("ar", it) })
    assertEquals(listOf(0, 0, 1), listOf(0, 1, 2).map { Tongue.form("fr", it) })
    assertEquals(listOf(1, 0, 1), listOf(0, 1, 2).map { Tongue.form("ur", it) })
  }

  @Test
  fun `numbers stay whole between words read from the right`() {
    assertEquals("39 MB", held("39 MB"))
    Tongue.use("ur", mapOf("{0} of {1}" to "{1} میں سے {0}"))
    assertEquals("\u206639 MB\u2069", held("39 MB"))
    assertEquals(held("39 MB"), held(held("39 MB")))
    // What is written from the right anyway, or has nothing that could fall apart
    listOf("", "·", "ویڈیو 5").forEach { assertEquals(it, held(it)) }
    assertEquals("${held("60 MB")} میں سے ${held("4 MB")}", tr("{0} of {1}", "4 MB", "60 MB"))
  }

  @Test
  fun `the language is the wanted one, the phone's or English`() {
    assertEquals("ur", Tongue.choose("ur", Locale.GERMANY))
    assertEquals("de", Tongue.choose("", Locale.GERMANY))
    assertEquals("en", Tongue.choose("", Locale.JAPAN))
    assertEquals("de", Tongue.choose("xx", Locale.GERMANY))
  }

  /** All English words in the code that are meant to be translated, and whether they are counted. */
  private val english: Map<String, Boolean> by lazy {
    val text = """"((?:[^"\\]|\\.)*)""""
    val all = HashMap<String, Boolean>()
    fun plain(found: String) = found.replace("\\n", "\n").replace("\\\"", "\"")
    File("src/main/java").walk().filter { it.extension == "kt" && it.name != "Tr.kt" }.map { it.readText() }.forEach { code ->
      Regex("""\b(?:tr|said)\($text""").findAll(code).forEach { all.putIfAbsent(plain(it.groupValues[1]), false) }
      Regex("""\btrn\((?:[^()"]|\([^()]*\))*, $text, $text""").findAll(code).forEach { all[plain(it.groupValues[2])] = true }
      assertEquals(Regex("""\btrn\(""").findAll(code).count(), Regex("""\btrn\((?:[^()"]|\([^()]*\))*, $text, $text""").findAll(code).count())
    }
    all
  }

  private val forms = mapOf("ar" to 6)

  @Test
  fun `every language has all words`() {
    assertTrue("${english.size}", english.size > 600)
    val wrong = ArrayList<String>()
    val holes = Regex("""\{\d\}""")
    for ((language, _) in Tongue.ALL.filter { it.first != "en" }) {
      val words = Tongue.read(File("src/main/assets/words/$language.json").readText())
      (english.keys - words.keys).forEach { wrong += "$language lacks: $it" }
      (words.keys - english.keys).forEach { wrong += "$language has too much: $it" }
      for ((key, value) in words) {
        val counted = english[key] ?: continue
        val all = value.split(Tongue.BETWEEN)
        if (value.isBlank()) wrong += "$language is empty: $key"
        if (counted && all.size != (forms[language] ?: 2)) wrong += "$language has ${all.size} forms: $key"
        // One and two may be said without a number
        val whole = if (counted) all.last() else value
        if (holes.findAll(key).map { it.value }.toSortedSet() != holes.findAll(whole).map { it.value }.toSortedSet()) wrong += "$language has other places: $key"
        if (key.count { it == '\n' } != value.count { it == '\n' }) wrong += "$language has other lines: $key"
      }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }
}
