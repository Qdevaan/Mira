package com.mira.player.data

/** One of the many small files a stream is made of, or a part of a large one. Without a [length] it is all of it. */
data class Piece(
  val address: String,
  val from: Long = 0,
  val length: Long = -1,
  /** The clock begins anew with each, such as where an advertisement was put in. */
  val section: Int = 0,
  val seconds: Double = 0.0,
)

/** Reads the lists of HLS streams (.m3u8). See https://www.rfc-editor.org/rfc/rfc8216 */
object Hls {
  /** The same video in one quality. [sounds] and [subtitles] are the names of the groups that go with it. */
  data class Variant(
    val address: String, val width: Int, val height: Int, val rate: Double, val bitrate: Long, val codecs: String, val sounds: String?, val subtitles: String?,
  )

  /** Without an [address] it is already in the video. */
  data class Medium(val type: String, val group: String, val name: String, val language: String?, val address: String?, val standard: Boolean)

  class Master(val variants: List<Variant>, val media: List<Medium>, val locked: Boolean)

  /** [ended] is false for what is still being filmed. [locked] ones can only be played by those who have a key. */
  class Playlist(val pieces: List<Piece>, val ended: Boolean, val locked: Boolean) {
    val seconds: Double get() = pieces.sumOf { it.seconds }
  }

  private val ATTRIBUTE = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

  private fun attributes(line: String): Map<String, String> =
    ATTRIBUTE.findAll(line.substringAfter(':')).associate { it.groupValues[1] to it.groupValues[2].trim().trim('"') }

  fun isOne(text: String) = text.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U")

  fun isMaster(text: String) = "#EXT-X-STREAM-INF" in text

  fun master(text: String, base: String): Master {
    val variants = ArrayList<Variant>()
    val media = ArrayList<Medium>()
    var locked = false
    var about: Map<String, String>? = null
    for (line in text.lineSequence().map { it.trim() }) {
      when {
        line.startsWith("#EXT-X-STREAM-INF:") -> about = attributes(line)
        line.startsWith("#EXT-X-SESSION-KEY:") -> if (attributes(line)["METHOD"] != "NONE") locked = true
        line.startsWith("#EXT-X-MEDIA:") -> {
          val of = attributes(line)
          media += Medium(
            of["TYPE"].orEmpty(), of["GROUP-ID"].orEmpty(), of["NAME"].orEmpty(), of["LANGUAGE"]?.takeIf { it.isNotEmpty() && it != "und" },
            of["URI"]?.takeIf { it.isNotEmpty() }?.let { Web.resolve(base, it) }, of["DEFAULT"] == "YES",
          )
        }
        line.isNotEmpty() && !line.startsWith("#") -> about?.let { of ->
          val size = of["RESOLUTION"]?.lowercase()?.split('x')?.mapNotNull { it.toIntOrNull() }.orEmpty()
          variants += Variant(
            Web.resolve(base, line), size.getOrElse(0) { 0 }, size.getOrElse(1) { 0 }, of["FRAME-RATE"]?.toDoubleOrNull() ?: 0.0,
            (of["AVERAGE-BANDWIDTH"] ?: of["BANDWIDTH"])?.toLongOrNull() ?: 0, of["CODECS"].orEmpty(), of["AUDIO"], of["SUBTITLES"],
          )
          about = null
        }
      }
    }
    return Master(variants, media, locked)
  }

  fun playlist(text: String, base: String): Playlist {
    val pieces = ArrayList<Piece>()
    var seconds = 0.0
    var ended = false
    var locked = false
    var section = 0
    var begun = false
    var range: Pair<Long, Long?>? = null
    // The end of the last part of a file. The next one may just go on there
    val ends = HashMap<String, Long>()
    var head: Piece? = null
    var given: Piece? = null

    fun range(of: String): Pair<Long, Long?>? = of.split('@').let { (it[0].trim().toLongOrNull() ?: return null) to it.getOrNull(1)?.trim()?.toLongOrNull() }

    for (line in text.lineSequence().map { it.trim() }) {
      when {
        line.startsWith("#EXTINF:") -> seconds = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
        line.startsWith("#EXT-X-BYTERANGE:") -> range = range(line.substringAfter(':'))
        line == "#EXT-X-DISCONTINUITY" -> if (begun) {
          section++
          begun = false
        }
        line == "#EXT-X-ENDLIST" || line == "#EXT-X-PLAYLIST-TYPE:VOD" -> ended = true
        line.startsWith("#EXT-X-KEY:") -> if (attributes(line)["METHOD"] != "NONE") locked = true
        line.startsWith("#EXT-X-MAP:") -> {
          val of = attributes(line)
          val part = of["BYTERANGE"]?.let(::range)
          head = Piece(Web.resolve(base, of["URI"].orEmpty()), part?.second ?: 0, part?.first ?: -1)
        }
        line.isNotEmpty() && !line.startsWith("#") -> {
          val address = Web.resolve(base, line)
          val before = given
          if (head != null && (!begun || before != head)) {
            // Another head in the middle is a new beginning, too
            if (begun) section++
            pieces += head.copy(section = section)
            given = head
          }
          begun = true
          val part = range
          val from = part?.second ?: if (part != null) ends[address] ?: 0 else 0
          if (part != null) ends[address] = from + part.first
          pieces += Piece(address, from, part?.first ?: -1, section, seconds)
          seconds = 0.0
          range = null
        }
      }
    }
    return Playlist(pieces, ended, locked)
  }
}
