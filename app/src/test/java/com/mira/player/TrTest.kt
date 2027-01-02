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

  @Test
  fun `one thing has one name in each language`() {
    // In Urdu the app's own name would read as "my"
    val others = mapOf(
      "ar" to listOf(" ميرا", "أندرويد", "“", "”"),
      "de" to listOf("”", "«", "»"),
      "es" to listOf("vídeo", "Vídeo", "“", "”"),
      "fr" to listOf("application", "“", "”"),
      "hi" to listOf("मीरा", "एक्सेस", "«", "»"),
      "ur" to listOf("میرا", "اینڈرائیڈ", "انھیں", "«", "»"),
    )
    val wrong = ArrayList<String>()
    for ((language, unwanted) in others) {
      val words = Tongue.read(File("src/main/assets/words/$language.json").readText())
      for ((key, value) in words) {
        if ("Mira" in key && "Mira" !in value) wrong += "$language has another name for Mira: $value"
        unwanted.filter { it in value }.forEach { wrong += "$language says $it: $value" }
      }
      // Here the first mark of a pair is the one that closes elsewhere
      if (language == "ur") words.values.filter { value -> value.filter { it in "“”" }.chunked(2).any { it != "”“" } }.forEach { wrong += "$language has other marks: $it" }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test
  fun `a button that a text speaks of is there, and under that name`() {
    // What others call it, and folders
    val outside = setOf("Movies", "Music", "Mira", "access to all files", "Permissions", "Photos and videos", "Auto Blocker", "Android System WebView", "consumer")
    val spoken = english.keys.associateWith { key -> Regex("“([^”{]+)”").findAll(key).map { it.groupValues[1] }.filter { it !in outside }.toList() }.filterValues { it.isNotEmpty() }
    assertTrue("${spoken.size}", spoken.size > 8)
    val wrong = ArrayList<String>()
    for ((key, names) in spoken) names.filter { it !in english }.forEach { wrong += "there is no $it: $key" }
    for ((language, _) in Tongue.ALL.filter { it.first != "en" }) {
      val words = Tongue.read(File("src/main/assets/words/$language.json").readText())
      for ((key, names) in spoken) for (name in names) {
        val own = words[name] ?: continue
        if (!words[key].orEmpty().contains(own, ignoreCase = true)) wrong += "$language calls $name $own, but not here: ${words[key]}"
      }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }

  /** What a call gets, piece by piece; [from] is just behind its bracket. */
  private fun given(code: String, from: Int): List<String> {
    val pieces = ArrayList<String>()
    var depth = 1
    var start = from
    var at = from
    var quoted = false
    while (at < code.length) {
      val sign = code[at]
      if (sign == '"' && code[at - 1] != '\\') quoted = !quoted
      if (!quoted) {
        if (sign in "([{") depth++
        if (sign in ")]}" && --depth == 0) break
        if (sign == ',' && depth == 1) {
          pieces += code.substring(start, at)
          start = at + 1
        }
      }
      at++
    }
    return pieces + code.substring(start, at)
  }

  @Test
  fun `what stands below a name ends in one way`() {
    val place = mapOf("OnOff" to 1, "Choice" to 1, "Goes" to 1, "Does" to 2, "Unfolds" to 2, "Among" to 3)
    val named = Regex("""^\s*(\w+)\s*=[^=]""")
    val notes = HashSet<String>()
    File("src/main/java").walk().filter { it.extension == "kt" }.map { it.readText() }.forEach { code ->
      Regex("""(?<![\w.]|fun )(${place.keys.joinToString("|")})\(""").findAll(code).forEach { call ->
        val pieces = given(code, call.range.last + 1)
        val note = pieces.find { named.find(it)?.groupValues?.get(1) == "detail" }
          ?: pieces.getOrNull(place.getValue(call.groupValues[1]))?.takeIf { named.find(it) == null } ?: ""
        Regex("""\b(?:tr|said)\("((?:[^"\\]|\\.)*)"""").findAll(note).forEach { notes += it.groupValues[1] }
      }
    }
    assertTrue("${notes.size}", notes.size > 80)
    // One sentence goes without a full stop, several have one each
    fun odd(text: String) = Regex("""[.!?।۔؟]\s""").containsMatchIn(text) != (text.last() in ".!?।۔؟") && text != "{0} से."
    val wrong = notes.filter(::odd).toMutableList()
    for ((language, _) in Tongue.ALL.filter { it.first != "en" }) {
      val words = Tongue.read(File("src/main/assets/words/$language.json").readText())
      notes.mapNotNull { words[it] }.filter(::odd).forEach { wrong += "$language: $it" }
    }
    assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
  }
}
