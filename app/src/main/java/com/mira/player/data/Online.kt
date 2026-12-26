package com.mira.player.data

import com.mira.player.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** Subtitles that someone else made for this video. */
data class Offer(
  val file: Long,
  val language: String,
  val release: String,
  val downloads: Int,
  /** Made for exactly this file, so the timing fits. */
  val exact: Boolean,
  val forDeaf: Boolean,
)

/** Finds subtitles at OpenSubtitles.com, in the way their site asks apps to. Nothing is sent before one asks for it. */
class Online(private val key: String) {
  fun search(tidy: Tidy, hash: String?, language: String): List<Offer> {
    val answer = ask("subtitles?" + query(tidy, hash, language), null)
    return offers(answer)
  }

  /** The text of the file. */
  fun get(offer: Offer): ByteArray {
    val answer = ask("download", """{"file_id":${offer.file}}""")
    val link = Json.parseToJsonElement(answer).jsonObject["link"]?.jsonPrimitive?.contentOrNull ?: throw IOException("OpenSubtitles.com sent no file.")
    if (!link.startsWith("https://")) throw IOException("OpenSubtitles.com sent no file.")
    val connection = URL(link).openConnection() as HttpURLConnection
    connection.connectTimeout = WAIT
    connection.readTimeout = WAIT
    return try {
      connection.inputStream.use { it.readBytes() }
    } finally {
      connection.disconnect()
    }
  }

  private fun ask(what: String, send: String?): String {
    val connection = URL("https://api.opensubtitles.com/api/v1/$what").openConnection() as HttpURLConnection
    return try {
      connection.connectTimeout = WAIT
      connection.readTimeout = WAIT
      connection.setRequestProperty("Api-Key", key)
      connection.setRequestProperty("User-Agent", "Mira v${BuildConfig.VERSION_NAME}")
      connection.setRequestProperty("Accept", "application/json")
      if (send != null) {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(send.toByteArray()) }
      }
      when (val code = connection.responseCode) {
        in 200..299 -> connection.inputStream.use { it.readBytes().decodeToString() }
        401, 403 -> throw IOException("OpenSubtitles.com doesn't accept the key.")
        406 -> throw IOException("That is all for today: OpenSubtitles.com allows only so many downloads a day.")
        429 -> throw IOException("Too many questions at once. Try again in a moment.")
        else -> throw IOException("OpenSubtitles.com doesn't work right now ($code).")
      }
    } finally {
      connection.disconnect()
    }
  }

  companion object {
    private const val WAIT = 15_000

    /** They want it in lower case and in the order of the alphabet. */
    fun query(tidy: Tidy, hash: String?, language: String): String = buildMap {
      if (tidy.episode != null) put("episode_number", tidy.episode.toString())
      put("languages", language.lowercase())
      if (hash != null) put("moviehash", hash)
      put("query", tidy.title.lowercase())
      if (tidy.episode != null) put("season_number", (tidy.season ?: 1).toString())
      if (tidy.year != null && tidy.episode == null) put("year", tidy.year.toString())
    }.toSortedMap().entries.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }

    fun offers(answer: String): List<Offer> = Json.parseToJsonElement(answer).jsonObject["data"]?.jsonArray.orEmpty().mapNotNull { entry ->
      runCatching {
        val about = entry.jsonObject["attributes"] as JsonObject
        val file = about["files"]!!.jsonArray.first().jsonObject
        Offer(
          file = file["file_id"]!!.jsonPrimitive.longOrNull!!,
          language = about["language"]?.jsonPrimitive?.contentOrNull.orEmpty(),
          release = about["release"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: file["file_name"]?.jsonPrimitive?.contentOrNull ?: "Subtitles",
          downloads = about["download_count"]?.jsonPrimitive?.intOrNull ?: 0,
          exact = about["moviehash_match"]?.jsonPrimitive?.booleanOrNull == true,
          forDeaf = about["hearing_impaired"]?.jsonPrimitive?.booleanOrNull == true,
        )
      }.getOrNull()
    }.sortedWith(compareByDescending<Offer> { it.exact }.thenByDescending { it.downloads })

    /** Their number for a file: its size and the sum of its first and last 64 KB. */
    fun hash(file: FileChannel): String? {
      val piece = 64 * 1024
      val size = file.size()
      if (size < piece * 2) return null
      var sum = size
      for (from in listOf(0L, size - piece)) {
        val bytes = ByteBuffer.allocate(piece).order(ByteOrder.LITTLE_ENDIAN)
        while (bytes.hasRemaining()) if (file.read(bytes, from + bytes.position()) <= 0) return null
        bytes.flip()
        while (bytes.remaining() >= 8) sum += bytes.long
      }
      return String.format(java.util.Locale.ROOT, "%016x", sum)
    }
  }
}
