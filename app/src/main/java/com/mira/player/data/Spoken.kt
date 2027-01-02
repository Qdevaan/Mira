package com.mira.player.data

import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.Serializable

/** What was written down of a video so far, and which parts of it were listened to. */
@Serializable
data class Spoken(
  val how: How = How(), val lines: List<Said> = emptyList(), val parts: List<Part> = emptyList(), val language: String? = null,
  /** Of the video, so that a search finds it. Never of a private one. */
  val video: String? = null,
) {
  /** What was asked for. [english] translates into it. An empty [language] is found out. */
  @Serializable
  data class How(val exact: Boolean = false, val english: Boolean = false, val language: String = "")

  @Serializable
  data class Said(val fromMs: Long, val toMs: Long, val text: String)

  @Serializable
  data class Part(val fromMs: Long, val toMs: Long)

  /** With what is said between [fromMs] and [toMs]. What was there of that before is replaced. */
  fun with(fromMs: Long, toMs: Long, said: List<Said>, language: String?): Spoken {
    val lines = (this.lines.filter { it.fromMs < fromMs || it.fromMs >= toMs } + said.filter { it.text.isNotBlank() }).sortedBy { it.fromMs }
    val parts = ArrayList<Part>()
    for (part in (this.parts + Part(fromMs, toMs)).sortedBy { it.fromMs }) {
      val last = parts.lastOrNull()
      if (last != null && part.fromMs <= last.toMs + JOIN_MS) parts[parts.lastIndex] = last.copy(toMs = maxOf(last.toMs, part.toMs)) else parts += part
    }
    return copy(lines = lines, parts = parts, language = this.language ?: language)
  }

  /** Until where one can watch from [ms] on. Null if nobody listened there yet. */
  fun until(ms: Long): Long? = parts.firstOrNull { ms in it.fromMs..it.toMs }?.toMs

  fun isWhole(durationMs: Long): Boolean = durationMs - begun <= JOIN_MS

  /** Until where there is no gap from the beginning. */
  private val begun: Long get() = parts.fold(0L) { at, part -> if (part.fromMs <= at + JOIN_MS) maxOf(at, part.toMs) else at }

  /**
   * Where to listen next: from where one watches on, and at last what is left before that. Null when there is nothing to do now. Unless it
   * should be the [whole] video, that is also when it is far enough ahead.
   */
  fun next(watchedMs: Long, durationMs: Long, whole: Boolean): Part? {
    val from = until(watchedMs) ?: watchedMs
    if (!whole && from - watchedMs >= AHEAD_MS) return null
    val gap = if (durationMs - from > JOIN_MS) from else if (whole) begun else return null
    if (durationMs - gap <= JOIN_MS) return null
    // Something to read soon matters more than speed
    val piece = if (from - watchedMs < PIECE_MS) PIECE_MS / 2 else PIECE_MS
    val end = minOf(gap + piece, durationMs, parts.filter { it.fromMs > gap }.minOfOrNull { it.fromMs } ?: durationMs)
    return Part(gap, end)
  }

  /** As a file of subtitles that every player understands. */
  fun srt(): String = lines.withIndex().joinToString("") { (n, line) ->
    // A line stays until the next one, but not longer than it takes to read
    val next = lines.getOrNull(n + 1)?.fromMs ?: Long.MAX_VALUE
    val to = maxOf(line.toMs, line.fromMs + 900).coerceAtMost(maxOf(next, line.fromMs + 1))
    "${n + 1}\n${time(line.fromMs)} --> ${time(to)}\n${line.text}\n\n"
  }

  companion object {
    /** So much is listened to at once. */
    const val PIECE_MS = 60_000L

    /** So far ahead of where one watches it rests, which keeps the phone cool. */
    const val AHEAD_MS = 10 * 60_000L

    /** Not worth listening to by itself. */
    private const val JOIN_MS = 1_000L

    /** Without what isn't speech: "[music]", and the same line again and again, which is what it hears in noise. */
    fun tidy(said: List<Said>): List<Said> {
      val words = said.filter { line -> line.text.any(Char::isLetterOrDigit) && !NOISE.matches(line.text) }
      return words.filterIndexed { n, line -> n < 2 || words[n - 1].text != line.text || words[n - 2].text != line.text }
    }

    /**
     * The lines moved to where there really is something to hear. It likes to begin them in the silence before, half a minute too early.
     * [samples] is the sound of the piece that begins at [fromMs], 16000 times a second.
     */
    fun tight(said: List<Said>, fromMs: Long, samples: ShortArray): List<Said> {
      val peaks = IntArray((samples.size + FRAME - 1) / FRAME) { n -> (n * FRAME until minOf((n + 1) * FRAME, samples.size)).maxOf { abs(samples[it].toInt()) } }
      if (peaks.isEmpty()) return said
      // Behind a voice there is always a little noise
      val quiet = maxOf(SILENT, peaks.sortedArray()[peaks.size * 95 / 100] / 20)
      return said.mapNotNull { line ->
        val begin = ((line.fromMs - fromMs) / FRAME_MS).toInt().coerceIn(peaks.indices)
        val frames = begin..((line.toMs - fromMs - 1) / FRAME_MS).toInt().coerceIn(begin, peaks.lastIndex)
        // Words where there is nothing at all to hear are made up
        if (frames.all { peaks[it] <= SILENT }) return@mapNotNull null
        val first = frames.firstOrNull { peaks[it] > quiet } ?: return@mapNotNull line
        val last = frames.last { peaks[it] > quiet }
        val from = maxOf(line.fromMs, fromMs + first * FRAME_MS - FRAME_MS)
        line.copy(fromMs = from, toMs = minOf(line.toMs, fromMs + (last + 1) * FRAME_MS + 2 * FRAME_MS).coerceAtLeast(from + 1))
      }
    }

    /** Whether there is anything to hear. */
    fun isSilent(samples: ShortArray) = samples.none { abs(it.toInt()) > SILENT }

    /** Of 32767. */
    private const val SILENT = 160
    private const val FRAME_MS = 100L
    private const val FRAME = 1_600

    private val NOISE = Regex("""[\[(♪*].*[])♪*]""")

    private fun time(ms: Long) = String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

    /**
     * Of the lines of a piece that ends at [toMs], those that are surely whole, and until where that is. The last one may go on after the
     * end, so it is listened to once more, from its beginning.
     */
    fun whole(said: List<Said>, fromMs: Long, toMs: Long, last: Boolean): Pair<List<Said>, Long> {
      val open = said.lastOrNull()
      if (last || open == null || toMs - open.toMs > 1_500 || open.fromMs - fromMs < PIECE_MS / 3) return said to toMs
      return said.dropLast(1) to open.fromMs
    }
  }
}
