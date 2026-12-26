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

  private fun decode(bytes: ByteArray): String {
    fun starts(vararg with: Int) = bytes.size >= with.size && with.indices.all { bytes[it].toInt() and 0xFF == with[it] }
    if (starts(0xEF, 0xBB, 0xBF)) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    if (starts(0xFF, 0xFE)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    if (starts(0xFE, 0xFF)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    return try {
      Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
      // What Windows wrote before there was UTF-8
      String(bytes, Charset.forName("windows-1252"))
    }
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
