package com.mira.player.data

import com.mira.player.said
import com.mira.player.tr
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException

/** An address that was played. */
@Serializable
data class Link(val address: String, val at: Long = 0) {
  /** As a video. What is remembered of it hangs on the address, because many are called the same. */
  fun video(durationMs: Long = 0) = Video(address = address, name = Links.nameOf(address), durationMs = durationMs, id = address)
}

object Links {
  private const val MOST = 50
  private val ANY = Regex("""(?:https?|rtsps?|rtmps?|ftp)://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
  private val BARE = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,}(?::\d+)?/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
  private val MEDIA = Regex("""(?i)\.(?:mp4|m4v|mkv|webm|mov|avi|ts|m2ts|flv|wmv|mpe?g|ogv|3gp|m3u8?|mpd|mp3|m4a|aac|flac|ogg|opus|wav)$""")

  /** Streams are all called like this. The place they come from says more. */
  private val NO_NAME = Regex("""(?i)(?:index|master|playlist|manifest|video|stream|live|chunklist)?\.(?:m3u8?|mpd)""")

  /** The first address in a text. Without "https://" it is one too, if nothing else stands there. */
  fun find(text: String): String? {
    val clean = text.trim()
    ANY.find(clean)?.let { return it.value.trimEnd('.', ',', ')', ']', ';') }
    return if (BARE.matches(clean)) "https://$clean" else null
  }

  fun nameOf(address: String): String {
    val uri = runCatching { URI(address.replace(" ", "%20")) }.getOrNull() ?: return address
    val last = uri.path.orEmpty().trimEnd('/').substringAfterLast('/')
    val host = uri.host.orEmpty().removePrefix("www.")
    return if (last.isEmpty() || NO_NAME.matches(last)) host.ifEmpty { address } else last
  }

  /** Whether this looks like the address of a video itself. */
  fun isMedia(address: String) = MEDIA.containsMatchIn(address.substringBefore('?').substringBefore('#'))

  /** Why this can't be a video, going by what the server says. Null if it may be one. */
  fun trouble(address: String, status: Int, type: String?): String? {
    return when {
      status == 404 || status == 410 -> tr("There is nothing at this address any more.")
      status == 401 || status == 403 -> tr("This address wants you to sign in, which Mira can't do.")
      status >= 500 -> tr("The server has a problem. Try again later.")
      type?.startsWith("text/html", ignoreCase = true) == true && !isMedia(address) -> PAGE
      else -> null
    }
  }

  val PAGE = said("This is a web page, not a video. Mira needs the address of the video file or stream itself.")

  /** Asks the server for as little as possible. Null if nothing speaks against playing it. */
  fun check(address: String): String? {
    // The engine knows more ways than Android
    if (!Web.isWeb(address)) return null
    var connection: HttpURLConnection? = null
    return try {
      connection = Web.open(address, 0, 1)
      trouble(address, connection.responseCode, connection.contentType)
    } catch (_: UnknownHostException) {
      tr("This address can't be found. Check it, and your connection.")
    } catch (_: SocketTimeoutException) {
      tr("The server doesn't answer.")
    } catch (told: Trouble) {
      told.message
    } catch (_: IOException) {
      // It may still talk to the engine
      null
    } catch (_: IllegalArgumentException) {
      tr("This isn't a whole address.")
    } finally {
      connection?.disconnect()
    }
  }

  /** Each address once, the last one first. */
  fun added(all: List<Link>, link: Link): List<Link> = (listOf(link) + all.filter { it.address != link.address }).take(MOST)
}
