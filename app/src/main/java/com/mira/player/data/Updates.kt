package com.mira.player.data

import com.mira.player.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** What is kept about new versions. */
@Serializable
data class UpdateNotes(
  /** Looks and downloads by itself. */
  val auto: Boolean = true,
  /** When it was last looked for, in ms since 1970. */
  val at: Long = 0,
  /** What lies ready to be installed. */
  val ready: Release? = null,
  val from: String = "https://api.github.com/repos/Qdevaan/Mira",
)

@Serializable
data class Release(val build: Int, val name: String, val news: String = "", val address: String = "", val size: Long = 0, val sha256: String? = null)

/** Asks GitHub for the newest version. */
internal class Updates(private val from: String) {
  @Serializable
  private data class Told(@SerialName("tag_name") val tag: String, val body: String? = null, val assets: List<Asset> = emptyList(), val draft: Boolean = false, val prerelease: Boolean = false)

  @Serializable
  private data class Asset(val name: String, val url: String, val size: Long = 0, val digest: String? = null)

  /** The newest one, or null if there is none yet. */
  fun newest(file: String): Release? {
    val connection = Web.open("$from/releases?per_page=10", extra = headers("application/vnd.github+json"))
    try {
      when (val status = connection.responseCode) {
        in 200..299 -> Unit
        404 -> throw Trouble(tr("GitHub has no versions of Mira right now."))
        403, 429 -> throw Trouble(tr("GitHub wants a break. Try again in an hour."))
        else -> throw Refused(status)
      }
      return pick(connection.inputStream.use { it.readBytes().decodeToString() }, file)
    } finally {
      connection.disconnect()
    }
  }

  private fun headers(kind: String) = mapOf("Accept" to kind, "X-GitHub-Api-Version" to "2022-11-28")

  /** Whole and as it was published, or not at all. */
  fun get(release: Release, into: File, onPart: (Float) -> Unit) {
    val part = File(into.path + ".part")
    val connection = Web.open(release.address, extra = headers("application/octet-stream"))
    try {
      if (connection.responseCode !in 200..299) throw Refused(connection.responseCode)
      val sum = MessageDigest.getInstance("SHA-256")
      var held = 0L
      connection.inputStream.use { stream ->
        part.outputStream().use { out ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            sum.update(buffer, 0, read)
            held += read
            if (release.size > 0) onPart(held.toFloat() / release.size)
          }
        }
      }
      if (release.size > 0 && held != release.size) throw IOException(tr("It broke off."))
      if (release.sha256 != null && sum.digest().joinToString("") { "%02x".format(it) } != release.sha256) throw Trouble(tr("The new version arrived damaged. Try again."))
      if (!part.renameTo(into)) throw IOException("no place for the file")
    } finally {
      connection.disconnect()
      part.delete()
    }
  }

  companion object {
    /** "v1.0.57" is build 57. */
    fun build(tag: String): Int? = Regex("""^v?\d+\.\d+\.(\d+)$""").find(tag.trim())?.groupValues?.get(1)?.toIntOrNull()

    /** What was written for a web page, without the signs that only mean something there. */
    fun plain(text: String): String = text.lines().joinToString("\n") { line ->
      line.trim().trimStart('#').trim().replace("**", "").replace("`", "").replace(POINT, "•  ").replace(LINK, "$1")
    }.trim()

    private val POINT = Regex("^[-*] +")
    private val LINK = Regex("""\[([^\]]+)\]\([^)]+\)""")

    fun pick(text: String, file: String): Release? = Kept.JSON.decodeFromString(ListSerializer(Told.serializer()), text).filter { !it.draft && !it.prerelease }.mapNotNull { told ->
      val asset = told.assets.firstOrNull { it.name == file } ?: return@mapNotNull null
      Release(build(told.tag) ?: return@mapNotNull null, told.tag.removePrefix("v"), plain(told.body.orEmpty()), asset.url, asset.size, asset.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
    }.maxByOrNull { it.build }
  }
}
