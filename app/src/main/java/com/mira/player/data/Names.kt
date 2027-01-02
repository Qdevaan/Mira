package com.mira.player.data

import com.mira.player.Tongue
import com.mira.player.listed
import com.mira.player.tr
import com.mira.player.ui.clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** What a file's name says about the video in it. */
data class Tidy(val title: String, val season: Int? = null, val episode: Int? = null, val year: Int? = null) {
  val isEpisode: Boolean get() = episode != null

  /** The whole of it in one line. */
  val label: String
    get() = when {
      episode == null -> if (year != null) "$title ($year)" else title
      title.isEmpty() -> number
      else -> listOf(title, inside).listed()
    }

  /** In large letters, where the line below says which episode it is, or from which year. */
  val bare: String get() = title.ifEmpty { label }

  /** Within a sentence. */
  val inside: String get() = if (season != null && season != 1) tr("season {0}, episode {1}", season, episode) else tr("episode {0}", episode)

  /** Only the episode, for a list that already says which show it is. */
  val number: String get() = if (season != null && season != 1) tr("Season {0}, episode {1}", season, episode) else tr("Episode {0}", episode)
}

/** Makes readable titles of file names. The files keep their names. */
object Names {
  private val EPISODES = listOf(
    Regex("""(?i)(?<![a-z0-9])s(\d{1,2})[ ._-]*e(\d{1,4})(?!\d)"""),
    Regex("""(?i)(?<![a-z0-9])(\d{1,2})x(\d{2,3})(?![a-z0-9])"""),
    Regex("""(?i)(?<![a-z0-9])season[ ._-]*(\d{1,2})[ ._,-]*(?:episode|ep)[ ._-]*(\d{1,4})(?!\d)"""),
  )
  private val EPISODES_ONLY = listOf(
    Regex("""(?i)(?<![a-z0-9])(?:episode|ep|e)[ ._-]*(\d{1,4})(?:v\d)?(?![a-z0-9])"""),
    // As fans name them: "Title - 07 [1080p]"
    Regex("""\s-\s(\d{1,4})(?:v\d)?(?=\s*(?:[\[(]|$))"""),
  )

  /** From the first of these on, a name is only about the file. */
  private val ABOUT_THE_FILE = Regex(
    """(?i)(?<![a-z0-9])(?:\d{3,4}[pi]|\d{3,4}x\d{3,4}|4k|8k|uhd|fhd|hdr(?:10)?|x26[45]|h ?26[45]|hevc|avc|av1|xvid|divx|10bit|8bit|""" +
      """blu-?ray|bdrip|brrip|b[dr]remux|web-?dl|web-?rip|webrip|hdtv|hdrip|dvdrip|dvdscr|remux|proper|repack|""" +
      """aac(?:\d)?|ac3|e-?ac3|ddp?\d|dts(?:-?hd)?|truehd|atmos|flac|opus|multi|dual audio|esubs?|nf|amzn|dsnp)(?![a-z0-9])""",
  )

  /** Only on files that others made, never on what a phone films. */
  private val RELEASE = Regex("""(?i)(?<![a-z0-9])(?:blu-?ray|bdrip|brrip|b[dr]remux|web-?dl|web-?rip|webrip|hdtv|hdrip|dvdrip|dvdscr|remux|x26[45])(?![a-z0-9])""")

  fun isRelease(fileName: String): Boolean = RELEASE.containsMatchIn(fileName)

  private val HDR = Regex("""(?i)(?<![a-z0-9])(?:hdr(?:10)?(?:\+|plus)?|hlg|dv|dovi|dolby[ ._-]?vision)(?![a-z0-9])""")

  fun isHdr(fileName: String): Boolean = HDR.containsMatchIn(fileName)

  /** Not the end of somebody's name, as in "scout2015, what they said". */
  private val YEAR = Regex("""(?<!\d)[(\[]?((?:19|20)\d{2})[)\]]?(?![\dx]|(?<=\p{L}\d{4}), )""")
  private val CAMERA = Regex("""(?i)^(?:vid|pxl|mvimg|video|screen_?recording|screenrecorder)?[ _-]*((?:19|20)\d{2})-?(\d{2})-?(\d{2})[ _-]+(\d{2})[.:-]?(\d{2})[.:-]?\d{2}.*$""")
  private val WHATSAPP = Regex("""(?i)^vid-((?:19|20)\d{2})(\d{2})(\d{2})-wa\d+.*$""")

  /** As [clip] names them. A piece of an episode is no episode, and must not stand in for it. */
  private val CLIP = Regex("""^(.+) \[(\d+(?:\.\d{2}){1,2})-(\d+(?:\.\d{2}){1,2})]$""")

  /** For a part of a video that becomes a file of its own: "Inception (2010) [1.02.03-1.02.40]". */
  fun clip(title: String, fromMs: Long, toMs: Long): String {
    return "${Offerings.clean(title).take(80).trim()} [${clock(fromMs).replace(':', '.')}-${clock(toMs).replace(':', '.')}]"
  }

  fun of(fileName: String): Tidy {
    val bare = fileName.substringBeforeLast('.', fileName).takeIf { fileName.substringAfterLast('.', "").length in 2..5 } ?: fileName
    CLIP.find(bare)?.let {
      val (title, from, to) = it.destructured
      return Tidy("$title, ${from.replace('.', ':')}–${to.replace('.', ':')}")
    }
    filmed(bare)?.let { return Tidy(it) }

    // Who shared it, in front of the name
    var name = bare.replace(Regex("""^\s*\[[^\]]*]\s*"""), "")
    if (name.isBlank()) name = bare
    name = name.replace('_', ' ')
    if (' ' !in name.trim()) name = name.replace('.', ' ')

    for (pattern in EPISODES) {
      val found = pattern.find(name) ?: continue
      return episode(name.substring(0, found.range.first), found.groupValues[1].toInt(), found.groupValues[2].toInt())
    }
    for (pattern in EPISODES_ONLY) {
      val found = pattern.find(name) ?: continue
      return episode(name.substring(0, found.range.first), null, found.groupValues[1].toInt())
    }

    // A name may begin with a number that looks like a year: "2012.2009.1080p"
    val year = YEAR.findAll(name).lastOrNull { it.range.first > 0 }
    val end = listOfNotNull(year?.range?.first, ABOUT_THE_FILE.find(name)?.range?.first?.takeIf { it > 0 }).minOrNull() ?: name.length
    val title = clean(name.substring(0, end))
    return if (title.isEmpty()) Tidy(clean(name).ifEmpty { fileName }) else Tidy(title, year = year?.groupValues?.get(1)?.toInt())
  }

  private fun episode(before: String, season: Int?, episode: Int): Tidy {
    val year = YEAR.findAll(before).lastOrNull { it.range.first > 0 }
    return Tidy(clean(if (year != null) before.substring(0, year.range.first) else before), season, episode)
  }

  private fun clean(text: String): String =
    text.replace(Regex("""[\[({]\s*[\])}]"""), " ").replace(Regex("""\s+"""), " ").trim().trim('-', '.', ',', '(', '[', '{', ' ')

  /** Videos of a phone's camera are only named after their moment. */
  private fun filmed(name: String): String? = runCatching {
    WHATSAPP.find(name)?.let {
      val (y, m, d) = it.destructured
      return "WhatsApp, " + LocalDate.of(y.toInt(), m.toInt(), d.toInt()).format(DateTimeFormatter.ofPattern("d MMM yyyy", Tongue.locale))
    }
    CAMERA.find(name)?.let {
      val (y, m, d, h, min) = it.destructured
      return LocalDateTime.of(y.toInt(), m.toInt(), d.toInt(), h.toInt(), min.toInt())
        .format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Tongue.locale))
    }
    null
  }.getOrNull()
}
