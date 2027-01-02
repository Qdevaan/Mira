package com.mira.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import kotlinx.serialization.json.Json

/** The languages of the app. English stands in the code itself, the others in assets/words. */
object Tongue {
  /** Each calls itself by its own name, so that one finds it whatever is chosen now. */
  val ALL = listOf("en" to "English", "ar" to "العربية", "de" to "Deutsch", "es" to "Español", "fr" to "Français", "hi" to "हिन्दी", "ur" to "اردو")

  private class Words(val language: String, val all: Map<String, String>)

  // Whatever is on the screen changes with it at once
  private var now by mutableStateOf(Words("en", emptyMap()))

  val language: String get() = now.language
  val locale: Locale get() = Locale.forLanguageTag(now.language)

  /** Arabic and Urdu begin at the right. */
  val fromRight: Boolean get() = now.language in setOf("ar", "ur")

  /** What is [wanted], or the phone's own if it is one of these. */
  fun choose(wanted: String, phone: Locale): String = listOf(wanted, phone.language).firstOrNull { one -> ALL.any { it.first == one } } ?: "en"

  fun speak(context: Context, wanted: String) {
    val language = choose(wanted, context.resources.configuration.locales[0])
    if (language == now.language) return
    use(language, if (language == "en") emptyMap() else read(context.assets.open("words/$language.json").use { it.readBytes().decodeToString() }))
  }

  fun read(text: String): Map<String, String> = Json.decodeFromString(text)

  internal fun use(language: String, words: Map<String, String>) {
    now = Words(language, words)
  }

  /** What stands in the code has the apostrophe of a keyboard, and what one reads has the one that is printed. */
  internal fun of(english: String): String = now.all[english] ?: if ('\'' in english) english.replace('\'', '’') else english

  /** All forms of a word, for one, for many and so on. */
  internal fun forms(many: String): List<String>? = now.all[many]?.split(BETWEEN)

  /** Which form of a word belongs to a number. Most languages have two, and Arabic has six. See https://cldr.unicode.org */
  internal fun form(language: String, count: Int): Int = when (language) {
    "ar" -> when {
      count in 0..2 -> count
      count % 100 in 3..10 -> 3
      count % 100 in 11..99 -> 4
      else -> 5
    }
    "fr", "hi" -> if (count in 0..1) 0 else 1
    else -> if (count == 1) 0 else 1
  }

  const val BETWEEN = " | "
}

/** Marks words that are only translated where they are shown, with [tr]. */
fun said(english: String): String = english

/** The words in the language of the app, with [with] in the places {0}, {1} and so on. */
fun tr(english: String, vararg with: Any?): String = filled(Tongue.of(english), with)

/** For what is counted. {0} is the [count]. */
fun trn(count: Int, one: String, many: String, vararg with: Any?): String {
  val text = Tongue.forms(many)?.let { it[Tongue.form(Tongue.language, count).coerceAtMost(it.lastIndex)] } ?: Tongue.of(if (count == 1) one else many)
  return filled(text, arrayOf(count, *with))
}

/** A few things on one line, between them the comma of the language. */
fun Iterable<String>.listed(): String = joinToString(if (Tongue.fromRight) "، " else ", ")

/**
 * Numbers with what they count, such as "39 MB", and names in Latin letters. Between words that are read from the right
 * they would fall apart into "MB 39". The two marks that hold them together can't be seen.
 */
fun held(text: String): String {
  if (!Tongue.fromRight || text.none { it.isDigit() || it in 'A'..'Z' || it in 'a'..'z' }) return text
  if (text.first() == HOLD || text.any { Character.getDirectionality(it) in FROM_RIGHT }) return text
  return "$HOLD$text$RELEASE"
}

private const val HOLD = '\u2066'
private const val RELEASE = '\u2069'
private val FROM_RIGHT = setOf(Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC)

/** In one go, so that nothing is replaced in what was just put in. */
private fun filled(text: String, with: Array<out Any?>): String {
  if (with.isEmpty()) return text
  val all = StringBuilder()
  var at = 0
  while (at < text.length) {
    val n = if (text[at] == '{' && at + 2 < text.length && text[at + 2] == '}') text[at + 1] - '0' else -1
    if (n in with.indices) {
      all.append(with[n].let { if (it is String) held(it) else it })
      at += 3
    } else {
      all.append(text[at++])
    }
  }
  return all.toString()
}
