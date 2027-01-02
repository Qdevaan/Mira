package com.mira.player.data

import com.mira.player.Tongue
import com.mira.player.said
import com.mira.player.tr
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** One quality, the sound in one language, or one set of subtitles. */
class Rendition(
  /** Stays the same when one asks again. */
  val id: String,
  val label: String,
  val language: String? = null,
  val bitrate: Long = 0,
  val codecs: String = "",
  /** Of a picture: how high it is, the shorter side of videos that stand. */
  val height: Int = 0,
  /** The names of the groups that belong to a picture, or the group this one is in. Null fits to everything. */
  val sounds: String? = null,
  val subtitles: String? = null,
  val standard: Boolean = false,
  /** Null if it is part of the picture already. */
  val pieces: (() -> List<Piece>)? = null,
)

/** What there is at an address. */
class Offering(
  val address: String,
  val name: String,
  /** Null for a stream. */
  val file: WebFile? = null,
  val pictures: List<Rendition> = emptyList(),
  val sounds: List<Rendition> = emptyList(),
  val subtitles: List<Rendition> = emptyList(),
  val seconds: Double = 0.0,
  /** Where the picture and the sound are files of their own. */
  val loose: List<Loose> = emptyList(),
  /** The web page it was found on, and whose post that is. */
  val page: String? = null,
  val by: String? = null,
  /** What the app's own browser calls itself, if it was begun there. */
  val browser: String? = null,
  /** The address of a picture of it, where the page shows one. */
  val still: String? = null,
) {
  fun soundsOf(picture: Rendition?) =
    if (picture == null) sounds.distinctBy { it.label } else sounds.filter { it.id != Offerings.ONLY_SOUND && (picture.sounds == null || it.sounds == picture.sounds) }

  fun subtitlesOf(picture: Rendition?) = if (picture == null) emptyList() else subtitles.filter { picture.subtitles == null || it.subtitles == picture.subtitles }

  /** The best up to what one wants, which is mostly what the screen of a phone can show. More only takes longer. */
  fun usualPicture(most: Int = Offerings.USUAL): Rendition? = pictures.firstOrNull { it.height in 1..most } ?: pictures.lastOrNull { it.height > 0 } ?: pictures.firstOrNull()

  /** In one's [own] language if there is that, else what its makers meant. */
  fun usualSounds(picture: Rendition?, own: String): List<Rendition> = soundsOf(picture).let { all ->
    listOfNotNull(all.firstOrNull { it.language?.substringBefore('-') == own } ?: all.firstOrNull { it.standard } ?: all.firstOrNull())
  }

  /** In bytes, and only about. */
  fun size(picture: Rendition?, sounds: List<Rendition>): Long =
    file?.size ?: (((picture?.bitrate ?: 0) + sounds.filter { it.pieces != null }.sumOf { it.bitrate.takeIf { rate -> rate > 0 } ?: 128_000L }) * seconds / 8).toLong()
}

/** A single file. [size] is -1 if the server doesn't say. With [parts] it can be fetched in several places at once. */
class WebFile(val size: Long, val parts: Boolean, val tag: String?, val extension: String, val kind: FileKind) {
  val sound: Boolean get() = kind == FileKind.SOUND
}

object Offerings {
  /** As high as the picture is that most phones can show. */
  const val USUAL = 1080

  /** Asks what there is. [newPhone] says whether Android can store AV1. */
  fun of(address: String, newPhone: Boolean = true): Offering {
    var connection: HttpURLConnection? = null
    try {
      connection = Web.open(address, 0, 1)
      val status = connection.responseCode
      val type = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
      val path = connection.url.path.orEmpty().lowercase()
      Links.trouble(address, status, type)?.let { throw if (it == tr(Links.PAGE)) IsPage() else Trouble(it) }
      if (status !in 200..299) throw Refused(status)
      return when {
        "mpegurl" in type || path.endsWith(".m3u8") || path.endsWith(".m3u") -> hls(address, newPhone)
        type == "application/dash+xml" || path.endsWith(".mpd") -> dash(address, newPhone)
        else -> file(address, connection, status, type)
      }
    } catch (_: UnknownHostException) {
      throw Trouble(tr("This address can't be found. Check it, and your connection."))
    } catch (_: SocketTimeoutException) {
      throw Trouble(tr("The server doesn't answer."))
    } finally {
      connection?.disconnect()
    }
  }

  // One file

  private fun file(address: String, connection: HttpURLConnection, status: Int, type: String): Offering {
    val about = webFile(connection, status)
    val given = given(connection.getHeaderField("Content-Disposition"))
    return file(address, about, given ?: Links.nameOf(connection.url.toString()), type, given != null)
  }

  /** By its name, and by what the server calls it if that says nothing. A name that the server [said] itself counts more than the end of an address. */
  internal fun file(address: String, about: WebFile, called: String, type: String, said: Boolean = false): Offering {
    val sure = called.substringAfterLast('.', "").lowercase().takeIf(Kinds::known) ?: Links.nameOf(address).substringAfterLast('.', "").lowercase().takeIf(Kinds::known)
    val maybe = Kinds.endingOf(called).takeIf { said || Kinds.endingFor(type) == null }
    // What servers call this is anything
    val extension = sure ?: maybe ?: Kinds.endingFor(type) ?: if (type.startsWith("video/")) "mp4" else if (type.startsWith("audio/")) "mp3" else "bin"
    val name = if (called.endsWith(".$extension", ignoreCase = true) || Kinds.isProgram(called)) called.substringBeforeLast('.') else called
    return Offering(address, clean(decoded(name)), WebFile(about.size, about.parts, about.tag, extension, Kinds.of(extension, type)), page = Web.pageOf(address), browser = Web.browserOf(address))
  }

  /** What the answer to a question for the first two bytes tells. */
  internal fun webFile(connection: HttpURLConnection, status: Int): WebFile {
    val size = if (status == 206) connection.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -1 else connection.contentLengthLong
    // A weak tag doesn't promise the same bytes
    val tag = connection.getHeaderField("ETag")?.takeIf { !it.startsWith("W/") } ?: connection.getHeaderField("Last-Modified")
    return WebFile(size, status == 206 && size > 0, tag, "", FileKind.OTHER)
  }

  private fun given(header: String?): String? {
    if (header == null) return null
    Regex("""(?i)filename\*\s*=\s*UTF-8''([^;]+)""").find(header)?.let { return decoded(it.groupValues[1]) }
    return Regex("""(?i)filename\s*=\s*(?:"([^"]+)"|([^;]+))""").find(header)?.let { found -> found.groupValues.drop(1).first { it.isNotEmpty() }.trim() }
  }

  internal fun decoded(name: String) = runCatching { URLDecoder.decode(name.replace("+", "%2B"), "UTF-8") }.getOrDefault(name)

  /** Fit for a file. */
  fun clean(name: String): String = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]+"""), " ").replace(Regex("""\s+"""), " ").trim().trimStart('.').take(120).trim().ifEmpty { tr("Video") }

  // Streams

  private val EMPTY_WORDS = Regex("""(?i)(?:hls|dash|vod|live|stream|streams|video|videos|media|master|index|playlist|manifest|main|public|assets|content|files?|v?\d+)""")

  /** Most lists are called the same. What is around them may say more. */
  internal fun nameOf(address: String): String {
    val parts = runCatching { java.net.URI(address.replace(" ", "%20")).path }.getOrNull().orEmpty().split('/').filter { it.isNotEmpty() }
    val good = parts.lastOrNull { part -> part.substringBeforeLast('.').let { it.length > 2 && !EMPTY_WORDS.matches(it) && it.any(Char::isLetter) } }
    val name = good?.let { if (it.substringAfterLast('.', "").lowercase() in setOf("m3u8", "m3u", "mpd", "ism", "smil") || Kinds.of(it.substringAfterLast('.', "")) == FileKind.VIDEO) it.substringBeforeLast('.') else it }
    return clean(name ?: Links.nameOf(address))
  }

  private val LIVE = said("This is live. It can be played, but there is no end to download to.")
  internal val LOCKED = said("This stream is locked by its makers. It can't be downloaded.")

  private fun hls(address: String, newPhone: Boolean): Offering {
    val (text, base) = Web.text(address).let { (at, text) -> text to at }
    if (!Hls.isOne(text)) throw Trouble(tr("This is a list of something else, not a stream."))
    fun look(at: String): Hls.Playlist = Web.text(at).let { (place, list) -> Hls.playlist(list, place) }.also {
      if (it.locked) throw Trouble(tr(LOCKED))
      if (!it.ended) throw Trouble(tr(LIVE))
    }
    if (!Hls.isMaster(text)) {
      val only = Hls.playlist(text, base)
      if (only.locked) throw Trouble(tr(LOCKED))
      if (!only.ended) throw Trouble(tr(LIVE))
      return Offering(address, nameOf(address), pictures = listOf(Rendition("only", tr("Original")) { only.pieces }), seconds = only.seconds)
    }
    val master = Hls.master(text, base)
    if (master.locked) throw Trouble(tr(LOCKED))
    val offering = offer(address, master, newPhone) { look(it).pieces }
    val first = master.variants.firstOrNull() ?: throw Trouble(tr("There is no video in this stream."))
    return Offering(address, offering.name, null, offering.pictures, offering.sounds, offering.subtitles, look(first.address).seconds)
  }

  internal fun offer(address: String, master: Hls.Master, newPhone: Boolean = true, pieces: (String) -> List<Piece>): Offering {
    val sounds = master.media.filter { it.type == "AUDIO" }
    val seen = master.variants.filter { it.height > 0 || Codec.picture(it.codecs) != null || Codec.sound(it.codecs) == null }
    val shown = Codec.fitting(seen, newPhone) { it.codecs }
      .sortedWith(compareByDescending<Hls.Variant> { min(it.width, it.height) }.thenByDescending { it.bitrate })
      .distinctBy { listOf(it.width, it.height, it.rate.roundToInt(), it.bitrate / 50_000) }
    val heard = master.variants.filter { it !in seen }.maxByOrNull { it.bitrate }
    val groups = shown.mapNotNull { it.sounds }.toSet()
    return Offering(
      address, nameOf(address),
      pictures = shown.map { one ->
        val height = if (one.width > 0) min(one.width, one.height) else one.height
        Rendition(
          "${one.width}x${one.height}-${one.bitrate}", quality(height, one.rate, one.bitrate), bitrate = one.bitrate, codecs = one.codecs, height = height,
          sounds = one.sounds?.takeIf { group -> sounds.any { it.group == group } }, subtitles = one.subtitles?.takeIf { group -> master.media.any { it.type == "SUBTITLES" && it.group == group } },
        ) { pieces(one.address) }
      },
      sounds = sounds.filter { it.group in groups }.distinctBy { listOf(it.group, it.name, it.language) }.map { one ->
        Rendition("${one.group}|${one.name}|${one.language}", named(one.language, one.name), one.language, sounds = one.group, standard = one.standard, pieces = one.address?.let { at -> { pieces(at) } })
      }.ifEmpty {
        // A quality that is only sound
        listOfNotNull(heard?.let { Rendition(ONLY_SOUND, tr("Sound"), bitrate = it.bitrate, codecs = it.codecs, sounds = ONLY_SOUND) { pieces(it.address) } })
      },
      subtitles = master.media.filter { it.type == "SUBTITLES" && it.address != null }.distinctBy { listOf(it.group, it.name, it.language) }.map { one ->
        Rendition("${one.group}|${one.name}|${one.language}", named(one.language, one.name), one.language, subtitles = one.group, standard = one.standard) { pieces(one.address!!) }
      },
    )
  }

  /** The sound that can be had alone. It is in the picture already, so nobody has to choose it. */
  const val ONLY_SOUND = "only sound"

  private fun dash(address: String, newPhone: Boolean): Offering {
    val (at, text) = Web.text(address)
    val list = try {
      Dash.read(text, at)
    } catch (failed: org.xml.sax.SAXException) {
      throw Trouble(tr("This is a list of something else, not a stream."))
    }
    if (list.locked) throw Trouble(tr(LOCKED))
    if (list.live) throw Trouble(tr(LIVE))
    return offer(address, list, newPhone).also { if (it.pictures.isEmpty() && it.sounds.isEmpty()) throw Trouble(tr("There is no video in this stream.")) }
  }

  internal fun offer(address: String, list: Dash.Manifest, newPhone: Boolean = true): Offering {
    val pictures = Codec.fitting(list.tracks.filter { it.type == "video" }, newPhone) { it.codecs }
    val film = pictures.any { Codec.container(it.codecs) == Codec.Container.WEBM }
    val wanted = if (film) Codec.Container.WEBM else Codec.Container.MP4
    val sounds = list.tracks.filter { it.type == "audio" }.let { all -> all.filter { Codec.container(it.codecs) == wanted }.ifEmpty { all } }
    return Offering(
      address, nameOf(address),
      pictures = pictures.sortedWith(compareByDescending<Dash.Track> { min(it.width, it.height) }.thenByDescending { it.bitrate }).distinctBy { listOf(it.width, it.height, it.bitrate) }.map { one ->
        val height = if (one.width > 0) min(one.width, one.height) else one.height
        Rendition("${one.width}x${one.height}-${one.bitrate}", quality(height, one.rate, one.bitrate), bitrate = one.bitrate, codecs = one.codecs, height = height) { one.pieces }
      },
      // The best of each language
      sounds = sounds.sortedByDescending { it.bitrate }.distinctBy { it.language to it.name }.map { one ->
        Rendition("${one.language}|${one.name}", named(one.language, one.name), one.language, one.bitrate, one.codecs, standard = one.standard) { one.pieces }
      },
      subtitles = list.tracks.filter { it.type == "text" && ("vtt" in it.mime || "subrip" in it.mime) }.distinctBy { it.language to it.name }.map { one ->
        Rendition("${one.language}|${one.name}", named(one.language, one.name), one.language) { one.pieces }
      },
      seconds = list.seconds,
    )
  }

  /** Of files that have only the picture or only the sound. All of them are the same video. */
  internal fun loose(address: String, name: String, all: List<Loose>, seconds: Double, newPhone: Boolean = true): Offering {
    val time = seconds.coerceAtLeast(1.0)
    fun rate(one: Loose) = (one.size * 8 / time).toLong()
    val pictures = Codec.fitting(all.filter { it.picture }, newPhone) { it.codecs }
    val sound = all.filter { !it.picture }.let { some -> some.filter { Codec.container(it.codecs) == Codec.Container.MP4 }.ifEmpty { some } }.maxByOrNull { it.size }
    fun pieces(one: Loose): () -> List<Piece> = { listOf(Piece(one.address, seconds = time)) }
    return Offering(
      address, name,
      pictures = pictures.sortedWith(compareByDescending<Loose> { min(it.width, it.height) }.thenByDescending { it.size }).distinctBy { Triple(it.width, it.height, it.size) }.map { one ->
        val height = min(one.width, one.height)
        Rendition("${one.width}x${one.height}-${one.size}", quality(height, 0.0, rate(one)), bitrate = rate(one), codecs = one.codecs, height = height, pieces = pieces(one))
      },
      sounds = if (sound == null) {
        // Then it is in the same file, if there is any
        listOfNotNull(pictures.filter { Codec.sound(it.codecs) == "mp4a" }.minByOrNull { it.size }?.let { Rendition(ONLY_SOUND, tr("Sound"), bitrate = rate(it), codecs = "mp4a", sounds = ONLY_SOUND, pieces = pieces(it)) })
      } else listOfNotNull(sound.let { Rendition("sound", tr("Sound"), bitrate = rate(it), codecs = it.codecs, standard = true, pieces = pieces(it)) }),
      seconds = time, loose = all,
    )
  }

  private fun quality(height: Int, rate: Double, bitrate: Long): String = when {
    height > 0 -> "${height}p" + if (rate > 31) " ${rate.roundToInt()}" else ""
    bitrate > 0 -> "${bitrate / 1000} kbit/s"
    else -> tr("Original")
  }

  fun named(language: String?, name: String?): String {
    val said = language?.let { Locale.forLanguageTag(it).getDisplayName(Tongue.locale) }?.takeIf { it.isNotEmpty() }
    return when {
      said == null -> name?.takeIf { it.isNotBlank() } ?: tr("Sound")
      name.isNullOrBlank() || name.equals(said, ignoreCase = true) || name.equals(language, ignoreCase = true) -> said
      // Most call a language in the language itself. That is no news
      name.equals(Locale.forLanguageTag(language).let { it.getDisplayName(it) }, ignoreCase = true) -> said
      else -> "$said, $name"
    }
  }

  /** The number of pieces of one file, so that several can be fetched at once. */
  internal fun split(piece: Piece, size: Long, each: Long = PIECE): List<Piece> =
    (0 until size step each).map { from -> piece.copy(from = from, length = min(each, size - from), seconds = piece.seconds * min(each, size - from) / size) }

  /** Not smaller, because each has to be asked for. */
  internal const val PIECE = 8L * 1024 * 1024

  /** The size of a file that a stream has everything in. */
  internal fun sizeOf(address: String): WebFile {
    val connection = Web.open(address, 0, 1)
    return try {
      val status = connection.responseCode
      if (status !in 200..299) throw Refused(status)
      webFile(connection, status)
    } catch (failed: IOException) {
      throw failed
    } finally {
      connection.disconnect()
    }
  }
}

/** What Android can put into which kind of file. */
internal object Codec {
  enum class Container { MP4, WEBM }

  private val PICTURE = Regex("""(?i)\b(avc[13]|hvc1|hev1|av01|mp4v|dvh[1e]|dva[v1]|vp0?[89]|vp8)\b""")
  private val SOUND = Regex("""(?i)\b(mp4a|ac-3|ec-3|ac-4|opus|vorbis|flac|dts[a-z])\b""")

  fun picture(codecs: String): String? = PICTURE.find(codecs)?.value?.lowercase()
  fun sound(codecs: String): String? = SOUND.find(codecs)?.value?.lowercase()

  /** Null for what Android can't store at all. What isn't known is given a chance. */
  fun container(codecs: String, newPhone: Boolean = true): Container? {
    val picture = when (picture(codecs)) {
      null, "avc1", "avc3", "hvc1", "hev1", "mp4v" -> Container.MP4
      "av01" -> if (newPhone) Container.MP4 else null
      "vp8", "vp9", "vp08", "vp09" -> Container.WEBM
      else -> null
    }
    val sound = when (sound(codecs)) {
      null -> picture
      "mp4a" -> Container.MP4
      "opus", "vorbis" -> Container.WEBM
      else -> null
    }
    return if (picture(codecs) == null) sound else picture.takeIf { it == sound }
  }

  /** Those that fit into an MP4 if there are any, else a WebM, else whatever there is. */
  fun <T> fitting(all: List<T>, newPhone: Boolean, codecs: (T) -> String): List<T> =
    all.filter { container(codecs(it), newPhone) == Container.MP4 }.ifEmpty { all.filter { container(codecs(it), newPhone) == Container.WEBM } }.ifEmpty { all }

  /** In words. */
  fun name(codecs: String): String? = when (picture(codecs)) {
    "avc1", "avc3" -> "H.264"
    "hvc1", "hev1" -> "H.265"
    "av01" -> "AV1"
    "vp9", "vp09" -> "VP9"
    "vp8", "vp08" -> "VP8"
    else -> null
  }
}
