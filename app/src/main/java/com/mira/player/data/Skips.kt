package com.mira.player.data

import com.mira.player.said
import com.mira.player.tr
import kotlinx.serialization.Serializable

/** Where the intro of a show is. Marked in one episode, used in all of them. */
@Serializable
data class Intro(val startMs: Long? = null, val endMs: Long? = null) {
  val whole: Boolean get() = startMs != null && endMs != null && endMs - startMs in 3_000..600_000
}

/** A part that one may want to get past, and what to call the button. */
data class Skip(val label: String, val startMs: Long, val endMs: Long) {
  val isCredits: Boolean get() = label == tr("Skip the credits")
}

object Skips {
  private val INTRO = Regex("""(?i)^(?:op(?:ening)?(?: ?\d+)?|intro(?:duction)?|opening (?:credits|titles?|theme|song)|(?:main )?titles?(?: sequence| card)?|avant.?title)$""")
  private val RECAP = Regex("""(?i)^(?:recap|previously(?: on.*)?|last time(?: on.*)?)$""")
  private val CREDITS = Regex("""(?i)^(?:ed(?: ?\d+)?|ending(?: (?:credits|theme|song))?|(?:end|closing)(?: ?(?:credits|titles?))|credits|outro)$""")

  private val SENSIBLE = 5_000L..600_000L

  /** What the chapters of the file say comes first, then what was marked by hand. */
  fun of(chapters: List<Pair<String, Long>>, durationMs: Long, intro: Intro?): List<Skip> {
    val found = chapters.mapIndexedNotNull { index, (title, start) ->
      val end = chapters.getOrNull(index + 1)?.second ?: durationMs
      val label = when {
        INTRO.matches(title.trim()) -> said("Skip the intro")
        RECAP.matches(title.trim()) -> said("Skip the recap")
        CREDITS.matches(title.trim()) -> said("Skip the credits")
        else -> return@mapIndexedNotNull null
      }
      Skip(label, start, end).takeIf { end - start in SENSIBLE }
    }
    if (intro?.whole != true || found.any { it.label == tr("Skip the intro") }) return found
    val start = intro.startMs ?: return found
    val end = intro.endMs ?: return found
    return if (durationMs in 1..end) found else found + Skip(said("Skip the intro"), start, end)
  }

  /** The one at this moment. Not in its last two seconds, where it is no use any more. */
  fun at(skips: List<Skip>, positionMs: Long): Skip? = skips.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 2_000 }
}
