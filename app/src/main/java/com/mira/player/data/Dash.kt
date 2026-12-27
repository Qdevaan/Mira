package com.mira.player.data

import org.w3c.dom.Element
import java.time.Duration
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

/** Reads the lists of DASH streams (.mpd). See ISO/IEC 23009-1 */
object Dash {
  data class Track(
    val id: String, val type: String, val mime: String, val codecs: String, val language: String?, val name: String?, val bitrate: Long, val width: Int, val height: Int,
    val rate: Double, val standard: Boolean, val pieces: List<Piece>,
  )

  class Manifest(val tracks: List<Track>, val seconds: Double, val live: Boolean, val locked: Boolean)

  private fun Element.children(name: String): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName.substringAfterLast(':') == name }

  private fun Element.child(name: String): Element? = children(name).firstOrNull()

  private fun Element.of(name: String): String? = getAttribute(name).takeIf { it.isNotEmpty() }

  private fun seconds(text: String?): Double? = text?.let { runCatching { Duration.parse(it.replace(Regex("^P0Y(?:0M)?"), "P")).toMillis() / 1000.0 }.getOrNull() }

  fun read(text: String, address: String): Manifest {
    val factory = DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false }
    val root = factory.newDocumentBuilder().parse(text.trimStart('\uFEFF').byteInputStream()).documentElement
    val whole = seconds(root.of("mediaPresentationDuration"))
    val base = base(address, root)
    var locked = false
    val periods = root.children("Period").mapIndexed { n, period ->
      val length = seconds(period.of("duration")) ?: whole?.let { it - (seconds(period.of("start")) ?: 0.0) } ?: 0.0
      val here = base(base, period)
      length to period.children("AdaptationSet").flatMap { set ->
        if (set.child("ContentProtection") != null) locked = true
        set.children("Representation").map { one ->
          if (one.child("ContentProtection") != null) locked = true
          track(n, length, base(here, set), period, set, one)
        }
      }
    }.filter { it.second.isNotEmpty() }
    // The longest one is what one wants to see. What fits to each of its tracks is taken from the others
    val main = periods.maxByOrNull { it.first }?.second.orEmpty()
    val tracks = main.map { track ->
      track.copy(pieces = periods.flatMap { (_, others) -> if (others === main) track.pieces else like(track, others)?.pieces.orEmpty() })
    }
    return Manifest(tracks, whole ?: periods.sumOf { it.first }, root.of("type") == "dynamic", locked)
  }

  private fun like(track: Track, others: List<Track>): Track? {
    val same = others.filter { it.type == track.type }
    return same.firstOrNull { it.id == track.id && it.language == track.language }
      ?: same.filter { it.language == track.language }.ifEmpty { same }.minByOrNull { kotlin.math.abs(it.bitrate - track.bitrate) }
  }

  private fun base(before: String, of: Element): String = of.child("BaseURL")?.textContent?.let { Web.resolve(before, it) } ?: before

  private fun track(section: Int, length: Double, base: String, period: Element, set: Element, one: Element): Track {
    fun of(name: String) = one.of(name) ?: set.of(name)
    val mime = of("mimeType").orEmpty()
    val rate = of("frameRate")?.split('/')?.mapNotNull { it.toDoubleOrNull() }.orEmpty()
    val bitrate = one.of("bandwidth")?.toLongOrNull() ?: 0
    val roles = set.children("Role").mapNotNull { it.of("value") }
    return Track(
      id = one.of("id").orEmpty(), type = set.of("contentType") ?: mime.substringBefore('/').let { if (it == "application") "text" else it }, mime = mime, codecs = of("codecs").orEmpty(),
      language = of("lang")?.takeIf { it != "und" }, name = set.child("Label")?.textContent?.trim() ?: set.of("label"), bitrate = bitrate,
      width = of("width")?.toIntOrNull() ?: 0, height = of("height")?.toIntOrNull() ?: 0,
      rate = if (rate.isEmpty()) 0.0 else rate[0] / rate.getOrElse(1) { 1.0 }, standard = "main" in roles,
      pieces = pieces(section, length, base(base, one), listOf(one, set, period), one.of("id").orEmpty(), bitrate),
    )
  }

  private fun pieces(section: Int, length: Double, base: String, places: List<Element>, id: String, bitrate: Long): List<Piece> {
    val templates = places.mapNotNull { it.child("SegmentTemplate") }
    if (templates.isNotEmpty()) {
      fun of(name: String) = templates.firstNotNullOfOrNull { it.of(name) }
      fun fill(template: String, number: Long, time: Long) = Web.resolve(base, fill(template, id, bitrate, number, time))
      val scale = of("timescale")?.toDoubleOrNull() ?: 1.0
      val first = of("startNumber")?.toLongOrNull() ?: 1
      val media = of("media") ?: return emptyList()
      val head = of("initialization")?.let { listOf(Piece(fill(it, 0, 0), section = section)) }.orEmpty()
      val timeline = templates.firstNotNullOfOrNull { it.child("SegmentTimeline") }
      if (timeline != null) {
        return head + times(timeline, length * scale + (of("presentationTimeOffset")?.toDoubleOrNull() ?: 0.0)).mapIndexed { n, (time, duration) ->
          Piece(fill(media, first + n, time), section = section, seconds = duration / scale)
        }
      }
      val each = (of("duration")?.toDoubleOrNull() ?: return emptyList()) / scale
      val count = of("endNumber")?.toLongOrNull()?.let { it - first + 1 } ?: ceil(length / each - 0.001).toLong()
      return head + (0 until count).map { n -> Piece(fill(media, first + n, (n * each * scale).toLong()), section = section, seconds = minOf(each, length - n * each).coerceAtLeast(0.0)) }
    }
    val list = places.firstNotNullOfOrNull { it.child("SegmentList") }
    if (list != null) {
      val each = (list.of("duration")?.toDoubleOrNull() ?: 0.0) / (list.of("timescale")?.toDoubleOrNull() ?: 1.0)
      fun piece(at: String?, range: String?, seconds: Double): Piece {
        val (from, to) = range?.split('-')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 2 } ?: return Piece(at?.let { Web.resolve(base, it) } ?: base, section = section, seconds = seconds)
        return Piece(at?.let { Web.resolve(base, it) } ?: base, from, to - from + 1, section, seconds)
      }
      return list.children("Initialization").map { piece(it.of("sourceURL"), it.of("range"), 0.0) } +
        list.children("SegmentURL").map { piece(it.of("media"), it.of("mediaRange"), each) }
    }
    // All of it in one file
    return listOf(Piece(base, section = section, seconds = length))
  }

  /** When each piece begins and how long it is. */
  private fun times(timeline: Element, end: Double): List<Pair<Long, Long>> {
    val all = ArrayList<Pair<Long, Long>>()
    var time = 0L
    val rows = timeline.children("S")
    rows.forEachIndexed { n, row ->
      time = row.of("t")?.toLongOrNull() ?: time
      val duration = row.of("d")?.toLongOrNull()?.takeIf { it > 0 } ?: return@forEachIndexed
      val more = row.of("r")?.toLongOrNull() ?: 0
      // Until the next one begins, or the end
      val times = if (more >= 0) more + 1 else ceil(((rows.getOrNull(n + 1)?.of("t")?.toDoubleOrNull() ?: end) - time) / duration - 0.001).toLong()
      for (i in 0 until times.coerceIn(0, 200_000)) {
        all += time to duration
        time += duration
      }
    }
    return all
  }

  private val PLACE = Regex("""\$(RepresentationID|Number|Time|Bandwidth)?(?:%0(\d+)d)?\$""")

  private fun fill(template: String, id: String, bitrate: Long, number: Long, time: Long): String = PLACE.replace(template) { found ->
    val value = when (found.groupValues[1]) {
      "RepresentationID" -> id
      "Number" -> "$number"
      "Time" -> "$time"
      "Bandwidth" -> "$bitrate"
      else -> "$"
    }
    value.padStart(found.groupValues[2].toIntOrNull() ?: 0, '0')
  }
}
