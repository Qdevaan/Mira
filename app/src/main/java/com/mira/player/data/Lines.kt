package com.mira.player.data

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.text.Normalizer

/** One thing that is said, and when. */
@Serializable
data class Line(val startMs: Long, val endMs: Long, val text: String)

/** Reads subtitle files and finds words in them. */
object Lines {
  private val ARROW = Regex("""(?:(\d+):)?(\d{1,2}):(\d{1,2})[.,](\d{1,3})\s*-->\s*(?:(\d+):)?(\d{1,2}):(\d{1,2})[.,](\d{1,3})""")
  // Android wants the closing bracket escaped too, and says so only on the phone
  private val TAGS = Regex("""<[^>]{0,80}>|\{\\[^\}]*\}""")
  private val DRAWING = Regex("""\\p[1-9]""")
  private val MARKS = Regex("""\p{Mn}+""")

  /** SRT, VTT, ASS and SSA. Nothing for anything else. */
  fun read(bytes: ByteArray): List<Line> {
    val text = decode(bytes).replace("\r\n", "\n").replace('\r', '\n')
    val lines = if (Regex("""(?m)^Dialogue:""").containsMatchIn(text)) styled(text) else timed(text)
    return lines.filter { it.text.isNotEmpty() }.sortedBy { it.startMs }
  }

  private fun timed(text: String): List<Line> {
    val rows = text.split('\n')
    val found = ArrayList<Line>()
    var at = 0
    while (at < rows.size) {
      val time = ARROW.find(rows[at++]) ?: continue
      val said = ArrayList<String>()
      while (at < rows.size && rows[at].isNotBlank() && ARROW.find(rows[at]) == null) said += rows[at++]
      // Without an empty line between two, the number of the next one is not something that is said
      if (at < rows.size && rows[at].isNotBlank() && said.lastOrNull()?.trim()?.all { it.isDigit() } == true) said.removeAt(said.size - 1)
      val n = time.groupValues
      found += Line(ms(n[1], n[2], n[3], n[4]), ms(n[5], n[6], n[7], n[8]), plain(said.joinToString("\n")))
    }
    return found
  }

  private fun ms(h: String, m: String, s: String, part: String): Long =
    ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + part.padEnd(3, '0').take(3).toLong()

  private fun styled(text: String): List<Line> {
    var columns = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
    var inEvents = false
    return text.lineSequence().mapNotNull { row ->
      if (row.startsWith("[")) inEvents = row.trim().equals("[Events]", ignoreCase = true)
      if (inEvents && row.startsWith("Format:")) columns = row.removePrefix("Format:").split(',').map { it.trim().lowercase() }
      if (!row.startsWith("Dialogue:")) return@mapNotNull null
      val parts = row.removePrefix("Dialogue:").trim().split(",", limit = columns.size)
      if (parts.size < columns.size) return@mapNotNull null
      fun time(name: String): Long? {
        val n = parts.getOrNull(columns.indexOf(name))?.trim()?.split(':', '.') ?: return null
        return if (n.size == 4 && n.all { part -> part.toLongOrNull() != null }) ms(n[0], n[1], n[2], n[3]) else null
      }
      Line(time("start") ?: return@mapNotNull null, time("end") ?: return@mapNotNull null, plainStyled(parts.last()))
    }.toList()
  }

  /** Without what only says how it looks. */
  fun plain(text: String): String = text.replace(TAGS, "")
    .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
    .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

  fun plainStyled(text: String): String =
    if (DRAWING.containsMatchIn(text)) "" else plain(text.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " "))

  private val MAP = Regex("""X-TIMESTAMP-MAP=.*""")

  /**
   * One piece of the subtitles of a stream, as WebVTT. They may go by the clock of the video, [begins] is what that says at its start.
   */
  fun piece(bytes: ByteArray, begins: Double): List<Line> {
    val lines = read(bytes)
    val map = MAP.find(bytes.decodeToString(0, minOf(bytes.size, 1024)))?.value ?: return lines
    val clock = Regex("""MPEGTS:(\d+)""").find(map)?.groupValues?.get(1)?.toLongOrNull() ?: return lines
    val local = Regex("""LOCAL:(?:(\d+):)?(\d+):(\d+)\.(\d+)""").find(map)?.groupValues?.let { ms(it[1], it[2], it[3], it[4]) } ?: 0
    val later = clock / 90 - local - (begins * 1000).toLong()
    // A clock that has nothing to do with the video's
    if (lines.isEmpty() || lines.first().startMs + later < -1000) return lines
    return lines.map { it.copy(startMs = (it.startMs + later).coerceAtLeast(0), endMs = (it.endMs + later).coerceAtLeast(0)) }
  }

  /** What is said while two pieces change is in both. */
  fun together(pieces: List<List<Line>>): List<Line> = pieces.flatten().distinctBy { it.startMs to it.text }.sortedBy { it.startMs }

  /** As a file that every player knows. */
  fun srt(lines: List<Line>): String = buildString {
    fun time(ms: Long) = String.format(java.util.Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
    lines.forEachIndexed { n, line -> append(n + 1).append('\n').append(time(line.startMs)).append(" --> ").append(time(line.endMs)).append('\n').append(line.text).append("\n\n") }
  }

  /** The letters of a file, by the encoding that [named] says or that they look like. */
  fun decode(bytes: ByteArray, named: String? = null): String {
    if (named != null) return String(bytes, Charset.forName(named))
    fun starts(vararg with: Int) = bytes.size >= with.size && with.indices.all { bytes[it].toInt() and 0xFF == with[it] }
    if (starts(0xEF, 0xBB, 0xBF)) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    if (starts(0xFF, 0xFE)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    if (starts(0xFE, 0xFF)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    return try {
      Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
      String(bytes, Charset.forName(looksLike(bytes) ?: "windows-1252"))
    }
  }

  /** Which of the encodings from before UTF-8 it may be. Android knows the letters of many languages. */
  private fun looksLike(bytes: ByteArray): String? = runCatching {
    // Numbers, times and signs are the same in all of them, and only get in the way
    val letters = bytes.filter { it < 0 || it.toInt().toChar().isLetter() || it == ' '.code.toByte() }.toByteArray()
    android.icu.text.CharsetDetector().setText(letters).detect()?.name?.let { WINDOWS[it] ?: it }?.takeIf { Charset.isSupported(it) }
  }.getOrNull()

  /** Windows' own ones have some letters more. */
  private val WINDOWS = mapOf(
    "ISO-8859-1" to "windows-1252", "ISO-8859-2" to "windows-1250", "ISO-8859-5" to "windows-1251", "ISO-8859-6" to "windows-1256", "ISO-8859-7" to "windows-1253",
    "ISO-8859-8" to "windows-1255", "ISO-8859-8-I" to "windows-1255", "ISO-8859-9" to "windows-1254",
  )

  /** Whether the engine can read the letters by itself. It only knows UTF-8, and UTF-16 with its mark. */
  fun isPlain(bytes: ByteArray): Boolean {
    if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) + (bytes[1].toInt() and 0xFF) == 0xFF + 0xFE) return true
    return runCatching { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)) }.isSuccess
  }

  private fun simple(text: String) = MARKS.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), "")

  /** Every word has to be there, in any order. "cafe" finds "café" too. */
  fun search(lines: List<Line>, asked: String): List<Line> {
    val words = simple(asked).split(Regex("""\s+""")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return lines
    return lines.filter { line ->
      val text = simple(line.text)
      words.all { it in text }
    }
  }

  /** The one that is said now, or was said last. -1 before the first. */
  fun at(lines: List<Line>, positionMs: Long): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
      val middle = (low + high) / 2
      if (lines[middle].startMs <= positionMs) low = middle + 1 else high = middle
    }
    return low - 1
  }
}
