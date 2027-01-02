package com.mira.player.data

import com.mira.player.tr
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.util.Base64
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** What a web page tells of itself and of the video one looks at. Made by assets/page/look.js. */
@Serializable
data class Sight(
  val at: String = "",
  val title: String = "",
  /** What the page is called where it is shared, and what is written below that. */
  val social: String = "",
  val about: String = "",
  val site: String = "",
  /** Where the video comes from. Empty if the page puts it together itself. */
  val source: String = "",
  val width: Int = 0,
  val height: Int = 0,
  val seconds: Double = 0.0,
  /** Other addresses that are written in the page. */
  val others: List<String> = emptyList(),
  /** What the page shows for the video before that begins. */
  val picture: String = "",
) {
  /** Whose post it is, as far as the page says so. */
  val by: String?
    get() {
      val path = runCatching { URI(at).path }.getOrNull().orEmpty()
      return (OWN.find(path) ?: POST.find(path).takeIf { Pages.isOne(at) } ?: WROTE.find(about))?.groupValues?.get(1)?.takeIf { it != "i" }
    }

  /** Fit for a file: who, and the beginning of what they wrote. */
  val name: String
    get() {
      val whole = title.removeSuffix("| $site").removeSuffix("/ X").trim()
      val said = listOf(whole, social, about).firstNotNullOfOrNull { text -> QUOTED.find(text)?.groupValues?.get(1)?.takeIf { it.isNotBlank() } }
        ?: listOf(whole, social).firstOrNull { it.isNotBlank() && !it.equals(site, ignoreCase = true) } ?: Links.nameOf(at)
      val without = said.replace(ADDRESS, " ")
      // Without what is only there to be found by, unless there is nothing else
      val words = without.replace(TAG, " ").trim().ifEmpty { without.replace("#", " ") }.replace(Regex("""\s+"""), " ").trim(' ', '.', '…', '-', '|', '"', '”', '“')
      val short = if (words.length <= MOST) words else words.take(MOST).let { cut -> cut.substringBeforeLast(' ', cut) }
      return Offerings.clean(listOfNotNull(by, short.ifEmpty { null }).joinToString(", "))
    }

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    /** What JavaScript answers is JSON, with JSON in it. Null if it is something else. */
    fun read(answer: String?): Sight? = runCatching { json.decodeFromString(serializer(), json.decodeFromString(String.serializer(), answer!!)) }.getOrNull()

    private const val MOST = 60
    private val OWN = Regex("""^/@([^/]+)""")
    private val POST = Regex("""^/([^/]+)/(?:status|reel|p)/""")
    private val WROTE = Regex(""" - (\S+) on \p{L}+ \d+, \d{4}""")
    private val QUOTED = Regex("""[“"„](.+)""")
    private val ADDRESS = Regex("""https?://\S+""")
    private val TAG = Regex("""#[\p{L}\p{N}_]+""")
  }
}

/** Pages that show videos of people. Their addresses never lead to a video itself. */
object Pages {
  /** Where one can begin, in the order they are shown. */
  val KNOWN = listOf("Instagram" to "https://www.instagram.com/", "TikTok" to "https://www.tiktok.com/", "X" to "https://x.com/", "Facebook" to "https://www.facebook.com/", "Reddit" to "https://www.reddit.com/")

  private val HOSTS = setOf(
    "instagram.com", "tiktok.com", "x.com", "twitter.com", "facebook.com", "fb.watch", "reddit.com", "redd.it", "threads.net", "threads.com", "pinterest.com", "pin.it", "bsky.app", "snapchat.com", "vimeo.com",
    "dailymotion.com", "dai.ly", "twitch.tv", "tumblr.com", "linkedin.com",
  )

  /** This one keeps its videos to itself, and says so. Mira leaves them there. */
  private val CLOSED = setOf("youtube.com", "youtu.be", "youtube-nocookie.com")

  fun host(address: String): String = runCatching { URI(address.substringBefore('?').substringBefore('#').replace(" ", "%20")).host }.getOrNull().orEmpty().lowercase()

  private fun within(address: String, all: Set<String>) = host(address).let { host -> all.any { host == it || host.endsWith(".$it") } }

  fun isOne(address: String) = within(address, HOSTS)
  fun isClosed(address: String) = within(address, CLOSED)

  /** As one would say it. */
  fun nameOf(address: String): String = host(address).removePrefix("www.").removePrefix("m.")
}

/** This address is a page that has a video in it, and not the video. */
class IsPage : Trouble(tr(Links.PAGE))

/** A file that has only the picture, only the sound, or both. */
@Serializable
data class Loose(val address: String, val codecs: String, val width: Int = 0, val height: Int = 0, val size: Long = 0) {
  val picture get() = Codec.picture(codecs) != null
}

/** What a page fetched while one looked at it, as far as that may be a video. */
class Finds {
  private enum class Kind { LIST, TRACK, FILE }

  private class Find(val address: String, val kind: Kind, val group: String = "", val seconds: Double = 0.0)

  /** The last one last. */
  private val all = LinkedHashMap<String, Find>()

  val any: Boolean get() = synchronized(all) { all.isNotEmpty() }

  fun ask(address: String) {
    val find = of(address) ?: return
    synchronized(all) {
      all.remove(find.address)
      all[find.address] = find
      if (all.size > MOST) all.remove(all.keys.first())
    }
  }

  private fun of(address: String): Find? {
    if (!Web.isWeb(address) || Pages.isClosed(address) || Pages.host(address).endsWith("googlevideo.com")) return null
    val path = address.substringBefore('?').substringBefore('#').lowercase()
    val given = given(address)
    return when {
      path.endsWith(".m3u8") || path.endsWith(".mpd") -> Find(address, Kind.LIST)
      // Asked for in pieces, but each address leads to a whole file with the picture or the sound
      "bytestart" in given && "byteend" in given -> {
        val about = given["efg"]?.let { runCatching { String(Base64.getUrlDecoder().decode(it.trimEnd('='))) }.getOrNull() }.orEmpty()
        val group = GROUP.find(about)?.groupValues?.get(1) ?: Pages.host(address)
        Find(without(address, setOf("bytestart", "byteend")), Kind.TRACK, group, SECONDS.find(about)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0)
      }
      FILE.containsMatchIn(path) || given["mime_type"]?.startsWith("video") == true -> Find(address, Kind.FILE)
      else -> null
    }
  }

  /** What can be downloaded of what one looks at. [of] and [look] ask the servers. */
  fun offer(look: Sight, newPhone: Boolean = true, of: (String) -> Offering = { Offerings.of(it, newPhone) }, head: (String) -> Loose = ::head): Offering {
    val finds = synchronized(all) { all.values.reversed() }
    (finds.map { it.address } + look.source + look.others).filter { it.isNotEmpty() }.forEach { Web.belongs(it, look.at) }
    var told: IOException? = null

    fun <T> tried(what: () -> T): T? = try {
      what()
    } catch (failed: IOException) {
      // The first is about what one looks at
      if (told == null) told = failed
      null
    }

    fun fits(seconds: Double) = seconds <= 0 || look.seconds <= 0 || abs(seconds - look.seconds) <= 1.1

    fun named(one: Offering) = Offering(one.address, look.name, one.file, one.pictures, one.sounds, one.subtitles, one.seconds, one.loose, look.at, look.by, still = look.picture.ifEmpty { null })

    /** The file as it is, and its sound alone, if the file's beginning says that it has both. */
    fun whole(address: String): Offering? {
      val one = tried { of(address) } ?: return null
      // Some pages first play a file with nothing in it, to see whether the browser lets them. The video itself comes after that
      if (one.file != null && one.file.size in 0 until (look.seconds * STUB_RATE).toLong().coerceAtLeast(STUB)) return null
      if (one.file != null && !one.file.kind.plays) return null
      if (one.file == null || one.file.sound) return named(one)
      val inside = runCatching { head(address) }.getOrNull()?.takeIf { it.picture && Codec.sound(it.codecs) != null }
      val sounds = inside?.let { Offerings.loose(address, one.name, listOf(it), look.seconds, newPhone).sounds }.orEmpty()
      return Offering(address, look.name, one.file, sounds = sounds, seconds = look.seconds, loose = listOfNotNull(inside), page = look.at, by = look.by, still = look.picture.ifEmpty { null })
    }

    if (look.source.isNotEmpty()) whole(look.source)?.let { return it }

    // The lists: the one with everything was asked for before those that it leads to
    var good: Offering? = null
    for (find in finds.filter { it.kind == Kind.LIST }.take(TRIED)) {
      val one = tried { of(find.address) } ?: continue
      if (!fits(one.seconds)) continue
      if (one.pictures.size > 1 || one.sounds.isNotEmpty()) return named(one)
      if (one.pictures.isNotEmpty() && good == null) good = one
    }
    good?.let { return named(it) }

    for ((_, tracks) in finds.filter { it.kind == Kind.TRACK }.groupBy { it.group }) {
      if (!fits(tracks.maxOf { it.seconds }.let { if (it > 0) it + 0.5 else 0.0 })) continue
      val loose = tracks.mapNotNull { track -> tried { head(track.address) } }
      if (loose.any { it.picture }) return named(Offerings.loose(look.at, look.name, loose, look.seconds.takeIf { it > 0 } ?: tracks.maxOf { it.seconds }, newPhone))
    }

    // Pieces of a stream are files too, and a page that has a stream has nothing else
    val files = if (finds.any { it.kind == Kind.LIST }) emptyList() else finds.filter { it.kind == Kind.FILE }.map { it.address }
    for (address in (files + look.others).distinct().take(TRIED)) whole(address)?.let { return it }
    throw told ?: Trouble(tr("There is no video here that Mira can see yet. Start it, and try again."))
  }

  companion object {
    private const val MOST = 60
    private const val TRIED = 8

    /** No video is smaller than that, in bytes, or in bytes for each second. */
    private const val STUB = 10_000L
    private const val STUB_RATE = 500

    /** The second description may stand behind the long tables of the first. */
    private const val HEAD = 256 * 1024
    private val FILE = Regex("""\.(?:mp4|m4v|webm|mov)$""")
    private val GROUP = Regex(""""(?:xpv_asset_id|video_id)":"?(\d+)""")
    private val SECONDS = Regex(""""duration_s":(\d+(?:\.\d+)?)""")

    private fun given(address: String): Map<String, String> = address.substringAfter('?', "").substringBefore('#').split('&').filter { '=' in it }.associate { pair ->
      pair.substringBefore('=') to runCatching { URLDecoder.decode(pair.substringAfter('='), "UTF-8") }.getOrDefault("")
    }

    private fun without(address: String, names: Set<String>): String =
      address.substringBefore('?') + address.substringAfter('?', "").split('&').filter { it.isNotEmpty() && it.substringBefore('=') !in names }.joinToString("&").let { if (it.isEmpty()) "" else "?$it" }

    /** The beginning of a file says what is in it. */
    internal fun head(address: String): Loose {
      val connection = Web.open(address, 0, HEAD - 1L)
      try {
        val status = connection.responseCode
        if (status !in 200..299) throw Refused(status)
        val size = Offerings.webFile(connection, status).size
        val bytes = ByteArray(HEAD)
        var held = 0
        connection.inputStream.use { stream ->
          while (held < HEAD) held += stream.read(bytes, held, HEAD - held).takeIf { it > 0 } ?: break
        }
        return Heads.of(bytes.copyOf(held))?.copy(address = address, size = size.coerceAtLeast(0)) ?: throw Trouble(tr("This is no video."))
      } finally {
        connection.disconnect()
      }
    }
  }
}

/** Reads what is in an MP4 from the descriptions at its beginning. */
internal object Heads {
  private val LOCKED = setOf("encv", "enca")
  private val MARK = "stsd".toByteArray()

  /** Null if there is nothing that says so. */
  fun of(bytes: ByteArray): Loose? {
    val codecs = ArrayList<String>()
    var width = 0
    var height = 0
    var at = -1
    while (true) {
      at = next(bytes, at + 1)
      // Mark, version, count, size, and then the name of the codec
      val name = at + 4 + 4 + 4 + 4
      if (at < 0 || name + 32 > bytes.size) break
      val codec = String(bytes, name, 4, Charsets.ISO_8859_1)
      if (codec in LOCKED) throw Trouble(tr(Offerings.LOCKED))
      codecs += codec
      if (Codec.picture(codec) != null) {
        width = two(bytes, name + 28)
        height = two(bytes, name + 30)
      }
    }
    return if (codecs.none { Codec.picture(it) != null || Codec.sound(it) != null }) null else Loose("", codecs.joinToString(","), width, height)
  }

  private fun two(bytes: ByteArray, at: Int) = (bytes[at].toInt() and 0xff shl 8) or (bytes[at + 1].toInt() and 0xff)

  private fun next(bytes: ByteArray, from: Int): Int {
    for (n in from..bytes.size - MARK.size) if (MARK.indices.all { bytes[n + it] == MARK[it] }) return n
    return -1
  }
}
