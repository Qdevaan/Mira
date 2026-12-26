package com.mira.player.data

import java.io.EOFException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.InflaterInputStream

/**
 * Takes the subtitles out of a video file, from the first to the last, without playing it.
 *
 * Reads Matroska (mkv, webm) and MP4 (mp4, m4v, mov). These two hold nearly all subtitles that are inside of videos.
 */
object Inside {
  /** The [track] is the file's own number for it. Null when there is no such track with text. */
  fun lines(file: FileChannel, track: Int, useIndex: Boolean = true, goOn: () -> Boolean = { true }): List<Line>? {
    val bytes = Bytes(file)
    val start = bytes.at(0, 12)
    val found = when {
      start.int(0) == 0x1A45DFA3 -> Matroska(bytes, goOn).lines(track, useIndex)
      String(start, 4, 4, Charsets.ISO_8859_1) in setOf("ftyp", "moov", "mdat", "free", "skip", "wide") -> Mp4(bytes, goOn).lines(track)
      else -> null
    }
    return found?.filter { it.text.isNotEmpty() }?.sortedBy { it.startMs }
  }
}

private fun ByteArray.int(at: Int): Int =
  (this[at].toInt() and 0xFF shl 24) or (this[at + 1].toInt() and 0xFF shl 16) or (this[at + 2].toInt() and 0xFF shl 8) or (this[at + 3].toInt() and 0xFF)

private fun ByteArray.short(at: Int): Int = (this[at].toInt() and 0xFF shl 8) or (this[at + 1].toInt() and 0xFF)

private fun ByteArray.long(at: Int): Long = (int(at).toLong() shl 32) or (int(at + 4).toLong() and 0xFFFFFFFFL)

/** Reads a little at a time, because most of a video is skipped. */
private class Bytes(private val file: FileChannel) {
  val size: Long = file.size()
  private val window = ByteBuffer.allocate(8 * 1024)
  private var from = 0L
  private var held = 0

  fun byte(position: Long): Int {
    if (position < from || position >= from + held) fill(position)
    return window.get((position - from).toInt()).toInt() and 0xFF
  }

  private fun fill(position: Long) {
    window.clear()
    from = position
    held = 0
    while (window.hasRemaining()) {
      val read = file.read(window, position + held)
      if (read <= 0) break
      held += read
    }
    if (held == 0) throw EOFException()
  }

  fun at(position: Long, length: Int): ByteArray {
    if (length < 0 || length > MOST || position < 0 || position + length > size) throw EOFException()
    if (position >= from && position + length <= from + held) {
      val start = (position - from).toInt()
      return window.array().copyOfRange(start, start + length)
    }
    val into = ByteBuffer.allocate(length)
    while (into.hasRemaining()) if (file.read(into, position + into.position()) <= 0) throw EOFException()
    return into.array()
  }

  private companion object {
    const val MOST = 64 * 1024 * 1024
  }
}

/** See https://www.rfc-editor.org/rfc/rfc9559 and https://www.rfc-editor.org/rfc/rfc8794 */
private class Matroska(private val bytes: Bytes, private val goOn: () -> Boolean) {
  private class Element(val id: Long, val start: Long, val end: Long, val open: Boolean)

  private class Kind(val styled: Boolean, val packed: Boolean, val stripped: ByteArray)

  /** How long one unit of time is, in ns. */
  private var unit = 1_000_000L

  fun lines(track: Int, useIndex: Boolean): List<Line>? {
    val header = element(0, bytes.size) ?: return null
    val segment = element(header.end, bytes.size)?.takeIf { it.id == SEGMENT } ?: return null
    var kind: Kind? = null
    var index: Long? = null
    var first: Long? = null
    // What comes before the first cluster: it says where the rest is
    var at = segment.start
    while (at < segment.end) {
      val part = element(at, segment.end) ?: break
      when (part.id) {
        INFO -> inside(part) { if (it.id == UNIT) unit = number(it) }
        TRACKS -> kind = kindOf(part, track) ?: return null
        SEEK_HEAD -> inside(part) { seek -> if (seek.id == SEEK) place(seek)?.let { index = segment.start + it } }
        CUES -> index = at
        CLUSTER -> first = at
      }
      if (first != null) break
      at = part.end
    }
    if (kind == null || first == null) return null
    val listed = if (useIndex) index?.let { runCatching { listed(it, segment, track, kind) }.getOrNull() } else null
    return listed ?: all(first, segment, track, kind)
  }

  private fun kindOf(tracks: Element, wanted: Int): Kind? {
    var found: Kind? = null
    inside(tracks) { entry ->
      if (entry.id != TRACK) return@inside
      var number = 0L
      var codec = ""
      var packed = false
      var stripped = ByteArray(0)
      inside(entry) { part ->
        when (part.id) {
          TRACK_NUMBER -> number = number(part)
          CODEC -> codec = String(whole(part), Charsets.US_ASCII).trimEnd('\u0000')
          ENCODINGS -> inside(part) { encoding ->
            inside(encoding) { way ->
              if (way.id != COMPRESSION) return@inside
              var how = 0L
              var settings = ByteArray(0)
              inside(way) {
                if (it.id == COMPRESSION_KIND) how = number(it)
                if (it.id == COMPRESSION_SETTINGS) settings = whole(it)
              }
              if (how == 0L) packed = true
              if (how == 3L) stripped = settings
            }
          }
        }
      }
      if (number == wanted.toLong() && codec in TEXT) found = Kind(codec in STYLED, packed, stripped)
    }
    return found
  }

  /** Where the list of positions begins, if this entry is about it. */
  private fun place(seek: Element): Long? {
    var id = 0L
    var at = 0L
    inside(seek) {
      if (it.id == SEEK_ID) id = number(it)
      if (it.id == SEEK_AT) at = number(it)
    }
    return at.takeIf { id == CUES }
  }

  /** Most files list where each of the subtitles is. Then only those places have to be read. */
  private fun listed(index: Long, segment: Element, track: Int, kind: Kind): List<Line>? {
    val cues = element(index, segment.end)?.takeIf { it.id == CUES } ?: return null
    // For each cluster the places in it, or null if it has to be read as a whole
    val clusters = java.util.TreeMap<Long, MutableList<Long>?>()
    inside(cues) { point ->
      if (point.id != CUE) return@inside
      inside(point) { place ->
        if (place.id != CUE_PLACE) return@inside
        var number = 0L
        var cluster = 0L
        var within: Long? = null
        inside(place) {
          if (it.id == CUE_TRACK) number = number(it)
          if (it.id == CUE_CLUSTER) cluster = number(it)
          if (it.id == CUE_WITHIN) within = number(it)
        }
        if (number != track.toLong()) return@inside
        val at = segment.start + cluster
        val exact = within
        if (exact == null) clusters[at] = null else if (at !in clusters) clusters[at] = mutableListOf(exact) else clusters[at]?.add(exact)
      }
    }
    if (clusters.isEmpty()) return null
    val lines = ArrayList<Line>()
    for ((at, places) in clusters) {
      if (!goOn()) return lines
      val cluster = element(at, segment.end)?.takeIf { it.id == CLUSTER } ?: return null
      if (places == null) {
        readCluster(cluster, track, kind, lines)
        continue
      }
      var time = 0L
      element(cluster.start, cluster.end)?.takeIf { it.id == TIME }?.let { time = number(it) } ?: return null
      for (place in places) {
        val part = element(cluster.start + place, cluster.end) ?: return null
        val line = when (part.id) {
          GROUP -> group(part, time, track, kind)
          SIMPLE_BLOCK -> said(part, time, null, track, kind)
          // The list is wrong. Better to go through it all
          else -> return null
        }
        if (line != null) lines += line
      }
    }
    return lines
  }

  private fun all(first: Long, segment: Element, track: Int, kind: Kind): List<Line> {
    val lines = ArrayList<Line>()
    var at = first
    while (at < segment.end && goOn()) {
      val part = element(at, segment.end) ?: break
      at = if (part.id == CLUSTER) readCluster(part, track, kind, lines) else part.end
    }
    return lines
  }

  /** Returns where it ends, which isn't known beforehand in files that were written while they were filmed. */
  private fun readCluster(cluster: Element, track: Int, kind: Kind, into: MutableList<Line>): Long {
    var time = 0L
    var at = cluster.start
    while (at < cluster.end) {
      val part = runCatching { element(at, cluster.end) }.getOrNull() ?: return bytes.size
      if (cluster.open && part.id in TOP) return at
      when (part.id) {
        TIME -> time = number(part)
        SIMPLE_BLOCK -> said(part, time, null, track, kind)?.let { into += it }
        GROUP -> group(part, time, track, kind)?.let { into += it }
      }
      at = part.end
    }
    return cluster.end
  }

  private fun group(group: Element, time: Long, track: Int, kind: Kind): Line? {
    var block: Element? = null
    var lasts: Long? = null
    inside(group) {
      if (it.id == BLOCK) block = it
      if (it.id == LASTS) lasts = number(it)
    }
    return block?.let { said(it, time, lasts, track, kind) }
  }

  private fun said(block: Element, cluster: Long, lasts: Long?, track: Int, kind: Kind): Line? {
    val (number, length) = size(block.start) ?: return null
    if (number != track.toLong()) return null
    val head = bytes.at(block.start + length, 2)
    val start = (cluster + head.short(0).toShort()) * unit / 1_000_000
    // Two bytes of time and one of flags
    val from = block.start + length + 3
    var data = kind.stripped + bytes.at(from, (block.end - from).toInt())
    if (kind.packed) data = InflaterInputStream(data.inputStream()).use { it.readBytes() }
    val text = String(data, Charsets.UTF_8).trimEnd('\u0000')
    return Line(
      startMs = start,
      endMs = start + (lasts?.let { it * unit / 1_000_000 } ?: 3_000),
      // Before what is said: its number, layer, style, name, three margins and the effect
      text = if (kind.styled) Lines.plainStyled(text.split(",", limit = 9).last()) else Lines.plain(text),
    )
  }

  private inline fun inside(parent: Element, each: (Element) -> Unit) {
    var at = parent.start
    while (at < parent.end) {
      val part = element(at, parent.end) ?: break
      each(part)
      at = part.end
    }
  }

  private fun element(at: Long, limit: Long): Element? {
    if (at >= limit) return null
    val first = bytes.byte(at)
    val idLength = Integer.numberOfLeadingZeros(first) - 23
    if (idLength > 4) return null
    var id = 0L
    for (i in 0 until idLength) id = (id shl 8) or bytes.byte(at + i).toLong()
    val (size, sizeLength) = size(at + idLength) ?: return null
    val start = at + idLength + sizeLength
    return if (size < 0) Element(id, start, limit, open = true) else Element(id, start, minOf(start + size, limit), open = false)
  }

  /** The number and how many bytes it takes. The number is -1 if it is left open. */
  private fun size(at: Long): Pair<Long, Int>? {
    val first = bytes.byte(at)
    val length = Integer.numberOfLeadingZeros(first) - 23
    if (length > 8) return null
    var value = (first and (0xFF shr length)).toLong()
    for (i in 1 until length) value = (value shl 8) or bytes.byte(at + i).toLong()
    return (if (value == (1L shl (7 * length)) - 1) -1L else value) to length
  }

  private fun number(element: Element): Long {
    var value = 0L
    var at = element.start
    while (at < element.end) value = (value shl 8) or bytes.byte(at++).toLong()
    return value
  }

  private fun whole(element: Element) = bytes.at(element.start, (element.end - element.start).toInt())

  private companion object {
    const val SEGMENT = 0x18538067L
    const val SEEK_HEAD = 0x114D9B74L
    const val SEEK = 0x4DBBL
    const val SEEK_ID = 0x53ABL
    const val SEEK_AT = 0x53ACL
    const val INFO = 0x1549A966L
    const val UNIT = 0x2AD7B1L
    const val TRACKS = 0x1654AE6BL
    const val TRACK = 0xAEL
    const val TRACK_NUMBER = 0xD7L
    const val CODEC = 0x86L
    const val ENCODINGS = 0x6D80L
    const val COMPRESSION = 0x5034L
    const val COMPRESSION_KIND = 0x4254L
    const val COMPRESSION_SETTINGS = 0x4255L
    const val CUES = 0x1C53BB6BL
    const val CUE = 0xBBL
    const val CUE_PLACE = 0xB7L
    const val CUE_TRACK = 0xF7L
    const val CUE_CLUSTER = 0xF1L
    const val CUE_WITHIN = 0xF0L
    const val CLUSTER = 0x1F43B675L
    const val TIME = 0xE7L
    const val SIMPLE_BLOCK = 0xA3L
    const val GROUP = 0xA0L
    const val BLOCK = 0xA1L
    const val LASTS = 0x9BL
    val TOP = setOf(SEEK_HEAD, INFO, TRACKS, CUES, CLUSTER, 0x1941A469L, 0x1043A770L, 0x1254C367L)
    val STYLED = setOf("S_TEXT/ASS", "S_TEXT/SSA", "S_ASS", "S_SSA")
    val TEXT = STYLED + setOf("S_TEXT/UTF8", "S_TEXT/ASCII", "S_TEXT/WEBVTT")
  }
}

/** See ISO/IEC 14496-12. The text is as in 3GPP TS 26.245. */
private class Mp4(private val bytes: Bytes, private val goOn: () -> Boolean) {
  private class Atom(val name: String, val start: Long, val end: Long)

  fun lines(track: Int): List<Line>? {
    val moov = atoms(0, bytes.size).firstOrNull { it.name == "moov" } ?: return null
    val trak = atoms(moov).filter { it.name == "trak" }.firstOrNull { number(it) == track } ?: return null
    val media = child(trak, "mdia") ?: return null
    val clock = child(media, "mdhd")?.let { whole(it) }?.let { it.int(if (it[0].toInt() == 1) 20 else 12) }?.toLong()?.takeIf { it > 0 } ?: return null
    val table = child(media, "minf")?.let { child(it, "stbl") } ?: return null
    if (child(table, "stsd")?.let { String(bytes.at(it.start + 12, 4), Charsets.ISO_8859_1) } !in setOf("tx3g", "text")) return null

    val sizes = child(table, "stsz")?.let { whole(it) } ?: return null
    val count = sizes.int(8)
    val each = sizes.int(4)
    val times = child(table, "stts")?.let { whole(it) } ?: return null
    val perChunk = child(table, "stsc")?.let { whole(it) } ?: return null
    val short = child(table, "stco")?.let { whole(it) }
    val chunks = short ?: child(table, "co64")?.let { whole(it) } ?: return null
    val delay = delay(trak, child(moov, "mvhd"))

    val lines = ArrayList<Line>()
    var sample = 0
    var time = 0L
    var timeEntry = 0
    var leftAtThisTime = if (times.int(4) > 0) times.int(8) else 0
    var rule = 0
    for (chunk in 0 until chunks.int(4)) {
      if (!goOn()) break
      while (rule + 1 < perChunk.int(4) && perChunk.int(8 + (rule + 1) * 12) <= chunk + 1) rule++
      var at = if (short != null) short.int(8 + chunk * 4).toLong() and 0xFFFFFFFFL else chunks.long(8 + chunk * 8)
      repeat(perChunk.int(12 + rule * 12)) {
        if (sample >= count) return lines
        while (leftAtThisTime == 0 && timeEntry + 1 < times.int(4)) leftAtThisTime = times.int(8 + ++timeEntry * 8)
        val lasts = times.int(12 + timeEntry * 8).toLong()
        val size = if (each != 0) each else sizes.int(12 + sample * 4)
        if (size > 2) {
          val length = bytes.at(at, 2).short(0).coerceAtMost(size - 2)
          val text = String(bytes.at(at + 2, length), Charsets.UTF_8)
          lines += Line(time * 1000 / clock + delay, (time + lasts) * 1000 / clock + delay, Lines.plain(text))
        }
        at += size
        time += lasts
        leftAtThisTime--
        sample++
      }
    }
    return lines
  }

  private fun number(trak: Atom): Int? = child(trak, "tkhd")?.let { whole(it) }?.let { it.int(if (it[0].toInt() == 1) 20 else 12) }

  /** A track may begin later than the video. */
  private fun delay(trak: Atom, movie: Atom?): Long {
    val clock = movie?.let { whole(it) }?.let { it.int(if (it[0].toInt() == 1) 20 else 12) }?.toLong()?.takeIf { it > 0 } ?: return 0
    val list = child(trak, "edts")?.let { child(it, "elst") }?.let { whole(it) } ?: return 0
    if (list.int(4) == 0) return 0
    val long = list[0].toInt() == 1
    val lasts = if (long) list.long(8) else list.int(8).toLong() and 0xFFFFFFFFL
    val from = if (long) list.long(16) else list.int(12).toLong()
    return if (from == -1L) lasts * 1000 / clock else 0
  }

  private fun child(of: Atom, name: String): Atom? = atoms(of).firstOrNull { it.name == name }

  private fun atoms(of: Atom) = atoms(of.start, of.end)

  private fun atoms(from: Long, to: Long): Sequence<Atom> = sequence {
    var at = from
    while (at + 8 <= to) {
      val head = bytes.at(at, 8)
      var size = head.int(0).toLong() and 0xFFFFFFFFL
      var start = at + 8
      if (size == 1L) {
        size = bytes.at(start, 8).long(0)
        start += 8
      }
      val end = if (size == 0L) to else at + size
      if (end < start) break
      yield(Atom(String(head, 4, 4, Charsets.ISO_8859_1), start, minOf(end, to)))
      at = end
    }
  }

  private fun whole(atom: Atom) = bytes.at(atom.start, (atom.end - atom.start).toInt())
}
