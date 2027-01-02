package com.mira.player.data

import com.mira.player.tr
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Something that one can be told as it is. */
open class Trouble(message: String) : IOException(message)

/** The server said no. */
class Refused(val status: Int) : IOException(tr("The server refuses ({0}).", status))

internal object Web {
  const val AGENT = "Mira (Android video player)"
  private const val WAIT = 15_000
  private const val MOST_TEXT = 32 * 1024 * 1024

  /** Which page each server's videos belong to, by the server's name. Some only give them to who comes from there, as the page itself does. */
  private val pages = ConcurrentHashMap<String, String>()

  /** What such a page left for this address with the app's own browser, as any browser sends it along. */
  @Volatile var cookies: (String) -> String? = { null }

  /** What the app's own browser calls itself. What was begun there goes on under the same name, or a page doesn't know it again. */
  private val browsers = ConcurrentHashMap<String, String>()

  fun belongs(address: String, page: String, browser: String? = null) {
    val host = Pages.host(address)
    if (host.isEmpty() || !isWeb(page)) return
    pages[host] = page
    if (browser != null) browsers[host] = browser else browsers.remove(host)
  }

  fun browserOf(address: String): String? = browsers[Pages.host(address)]

  /** The page that gave this address, if the app's own browser was there. */
  fun pageOf(address: String): String? = pages[Pages.host(address)]

  fun isWeb(address: String) = address.startsWith("https://", ignoreCase = true) || address.startsWith("http://", ignoreCase = true)

  /** What is sent along for an address, for when the engine asks for it and not Mira. */
  fun headers(address: String): Map<String, String> = buildMap {
    put("User-Agent", browserOf(address) ?: AGENT)
    pageOf(address)?.let { page ->
      put("Referer", "https://${Pages.host(page)}/")
      cookies(address)?.let { put("Cookie", it) }
    }
  }

  /** An address that another one gives, which may be a part only. */
  fun resolve(base: String, address: String): String = runCatching { URL(URL(base), address.trim()).toString() }.getOrDefault(address)

  /** Those that wait for their answer right now. */
  private val waiting: MutableSet<HttpURLConnection> = ConcurrentHashMap.newKeySet()

  /** In which network the phone is, counted from the first one. */
  @Volatile private var network = 0

  /** The phone went from one network to another. What was asked over the old one gets no answer any more, so it is asked again over the new one. */
  fun anew() {
    network++
    waiting.forEach { runCatching { it.disconnect() } }
  }

  /**
   * Also follows from http to https and back, which Java doesn't.
   * [from] and [to], which belongs to it, are asked for. Not every server cares. With [same] only if the file is still the same.
   * [began] gets every connection before it waits for an answer, so that it can be cut.
   */
  fun open(
    address: String, from: Long = 0, to: Long = -1, same: String? = null, extra: Map<String, String> = emptyMap(), began: (HttpURLConnection) -> Unit = {},
  ): HttpURLConnection {
    var at = address
    var step = 0
    var again = 2
    while (step < 8) {
      if (!isWeb(at)) throw Trouble(tr("Only links that begin with http:// or https:// can be downloaded."))
      val connection = URL(at).openConnection() as HttpURLConnection
      connection.connectTimeout = WAIT
      connection.readTimeout = WAIT
      connection.instanceFollowRedirects = false
      connection.setRequestProperty("User-Agent", browsers[Pages.host(at)] ?: AGENT)
      connection.setRequestProperty("Accept-Encoding", "identity")
      // Only for the server they are meant for. Where it sends one on to, a password has no business
      if (step == 0) extra.forEach { (name, value) -> connection.setRequestProperty(name, value) }
      pages[Pages.host(at)]?.let { page ->
        connection.setRequestProperty("Referer", "https://${Pages.host(page)}/")
        cookies(at)?.let { connection.setRequestProperty("Cookie", it) }
      }
      if (from > 0 || to >= 0) {
        connection.setRequestProperty("Range", "bytes=$from-${if (to >= 0) to else ""}")
        if (same != null) connection.setRequestProperty("If-Range", same)
      }
      began(connection)
      val before = network
      waiting += connection
      val status = try {
        connection.responseCode
      } catch (cut: Exception) {
        // One that is cut right now stumbles over itself, and then throws anything
        if (network == before || again-- == 0) throw cut as? IOException ?: IOException(cut)
        continue
      } finally {
        waiting -= connection
      }
      val next = if (status in setOf(301, 302, 303, 307, 308)) connection.getHeaderField("Location") else null
      if (next == null) return connection
      connection.disconnect()
      at = resolve(at, next)
      step++
    }
    throw Trouble(tr("This address leads round in circles."))
  }

  /** A small file, and where it really is. */
  fun text(address: String): Pair<String, String> {
    val connection = open(address)
    try {
      if (connection.responseCode !in 200..299) throw Refused(connection.responseCode)
      val into = java.io.ByteArrayOutputStream()
      connection.inputStream.use { stream ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          val read = stream.read(buffer)
          if (read < 0) break
          into.write(buffer, 0, read)
          if (into.size() > MOST_TEXT) throw Trouble(tr("This isn't a stream."))
        }
      }
      return connection.url.toString() to into.toByteArray().decodeToString()
    } finally {
      connection.disconnect()
    }
  }
}
