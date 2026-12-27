package com.mira.player.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * A television, or a box at one, in the same network, that plays what it is told to. Nearly all of them understand this without an app of
 * their own: it is called UPnP AV, or DLNA. Everything here waits for the network.
 */
class Tv(val name: String, val id: String, private val player: Service, private val sound: Service?) {
  class Service(val kind: String, val address: URL)

  enum class State { PLAYS, RESTS, WAITS, STOPPED }

  class Now(val state: State, val positionMs: Long?, val durationMs: Long?)

  /** It said no. The number is one of the standard's. */
  class Refused(val code: Int, why: String) : IOException("$code $why")

  /** The TV fetches the video from the [address] by itself. */
  fun open(address: String, title: String, kind: String, size: Long) {
    val about = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""" +
      """<item id="1" parentID="0" restricted="1"><dc:title>${safe(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class>""" +
      """<res protocolInfo="http-get:*:$kind:$FEATURES"${if (size > 0) " size=\"$size\"" else ""}>${safe(address)}</res></item></DIDL-Lite>"""
    tell("SetAVTransportURI", "CurrentURI" to address, "CurrentURIMetaData" to about)
  }

  fun play() {
    tell("Play", "Speed" to "1")
  }

  fun pause() {
    tell("Pause")
  }

  fun stop() {
    tell("Stop")
  }

  fun seek(toMs: Long) {
    tell("Seek", "Unit" to "REL_TIME", "Target" to clock(toMs))
  }

  fun now(): Now {
    val state = when (tell("GetTransportInfo")["CurrentTransportState"]) {
      "PLAYING" -> State.PLAYS
      "PAUSED_PLAYBACK" -> State.RESTS
      "TRANSITIONING" -> State.WAITS
      else -> State.STOPPED
    }
    val place = tell("GetPositionInfo")
    return Now(state, place["RelTime"]?.let(::ms), place["TrackDuration"]?.let(::ms)?.takeIf { it > 0 })
  }

  /** From 0 to 100. Null if it doesn't say. */
  fun loudness(): Int? = sound?.let { runCatching { ask(it, "GetVolume", "Channel" to "Master")["CurrentVolume"]?.toInt() }.getOrNull() }

  fun setLoudness(new: Int) {
    ask(sound ?: return, "SetVolume", "Channel" to "Master", "DesiredVolume" to "$new")
  }

  private fun tell(what: String, vararg with: Pair<String, String>) = ask(player, what, *with)

  companion object {
    /** Skipping by bytes is possible, and it comes as fast as it can. */
    const val FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

    private const val EVERYONE = "239.255.255.250"
    private const val PORT = 1900
    private const val MOST = 512 * 1024
    private const val WAIT_MS = 5_000
    private val WHERE = Regex("""(?im)^location:\s*(\S+)""")

    private fun safe(text: String) = Near.safe(text)

    fun clock(ms: Long): String = (ms / 1000).let { String.format(Locale.ROOT, "%d:%02d:%02d", it / 3600, it / 60 % 60, it % 60) }

    /** Null for "NOT_IMPLEMENTED" and the like. */
    fun ms(clock: String): Long? {
      val parts = clock.trim().split(':').map { it.toDoubleOrNull() ?: return null }
      return if (parts.size != 3) null else ((parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000).toLong()
    }

    /**
     * Calls out to everybody in the network that this phone is in [from] the address of its own, or only [to] one, and tells where those who
     * answer describe themselves.
     */
    fun call(from: String?, to: String = EVERYONE, port: Int = PORT, waitMs: Long = 4_000, onAnswer: (URL) -> Unit) {
      val whom = InetSocketAddress(InetAddress.getByName(to), port)
      val question = "M-SEARCH * HTTP/1.1\r\nHOST: $to:$port\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n".toByteArray()
      MulticastSocket(InetSocketAddress(0)).use { socket ->
        // With a hotspot, Android would otherwise ask the mobile network
        if (from != null) runCatching { socket.networkInterface = NetworkInterface.getByInetAddress(InetAddress.getByName(from)) }
        socket.timeToLive = 4
        val known = HashSet<String>()
        val until = System.nanoTime() + waitMs * 1_000_000
        var asked = 0
        val answer = DatagramPacket(ByteArray(4096), 4096)
        while (System.nanoTime() < until) {
          // Some of these get lost on the way
          if (asked < 3 && System.nanoTime() > until - (waitMs - asked * 700) * 1_000_000) {
            asked++
            socket.send(DatagramPacket(question, question.size, whom))
          }
          socket.soTimeout = 300
          answer.length = 4096
          try {
            socket.receive(answer)
          } catch (_: SocketTimeoutException) {
            continue
          }
          val where = WHERE.find(String(answer.data, 0, answer.length, Charsets.ISO_8859_1))?.groupValues?.get(1) ?: continue
          // Nobody can send the app to somebody else that way
          val url = runCatching { URL(where) }.getOrNull()?.takeIf { it.protocol == "http" && it.host == answer.address.hostAddress } ?: continue
          if (known.add(where)) onAnswer(url)
        }
      }
    }

    /** Null for what doesn't play videos. */
    fun at(address: URL): Tv? {
      val connection = (address.openConnection() as HttpURLConnection).apply {
        connectTimeout = WAIT_MS
        readTimeout = WAIT_MS
        instanceFollowRedirects = false
      }
      val about = try {
        read(connection)
      } finally {
        connection.disconnect()
      }
      val services = about.all("service").mapNotNull { one ->
        val kind = one.text("serviceType") ?: return@mapNotNull null
        val url = runCatching { URL(address, one.text("controlURL") ?: return@mapNotNull null) }.getOrNull()
        url?.takeIf { it.protocol == "http" && it.host == address.host }?.let { Service(kind, it) }
      }
      val player = services.firstOrNull { ":AVTransport:" in it.kind } ?: return null
      return Tv(about.text("friendlyName")?.takeIf { it.isNotBlank() } ?: address.host, about.text("UDN") ?: "$address", player, services.firstOrNull { ":RenderingControl:" in it.kind })
    }

    private fun ask(service: Service, what: String, vararg with: Pair<String, String>): Map<String, String> {
      val inside = (listOf("InstanceID" to "0") + with).joinToString("") { (name, value) -> "<$name>${safe(value)}</$name>" }
      val question = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">""" +
        """<s:Body><u:$what xmlns:u="${safe(service.kind)}">$inside</u:$what></s:Body></s:Envelope>"""
      val connection = (service.address.openConnection() as HttpURLConnection).apply {
        connectTimeout = WAIT_MS
        readTimeout = WAIT_MS
        instanceFollowRedirects = false
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
        setRequestProperty("SOAPACTION", "\"${service.kind}#$what\"")
      }
      try {
        connection.outputStream.use { it.write(question.toByteArray()) }
        val answer = read(connection)
        answer.text("errorCode")?.toIntOrNull()?.let { throw Refused(it, answer.text("errorDescription").orEmpty()) }
        if (connection.responseCode != 200) throw IOException("the TV answers with ${connection.responseCode}")
        return answer.all("${what}Response").firstOrNull()?.children().orEmpty().associate { it.tagName.substringAfter(':') to it.textContent.trim() }
      } finally {
        connection.disconnect()
      }
    }

    private fun read(connection: HttpURLConnection): Element {
      val from = (if (connection.responseCode < 400) connection.inputStream else connection.errorStream) ?: throw IOException("the TV says nothing")
      val bytes = from.use { stream ->
        val all = java.io.ByteArrayOutputStream()
        val part = ByteArray(8192)
        while (true) {
          val got = stream.read(part)
          if (got < 0) break
          all.write(part, 0, got)
          if (all.size() > MOST) throw IOException("the TV says too much")
        }
        all.toByteArray()
      }
      return parse(bytes)
    }

    internal fun parse(bytes: ByteArray): Element {
      // Nobody needs one here, and one can make a small text a huge one
      if ("<!DOCTYPE" in String(bytes, Charsets.ISO_8859_1)) throw IOException("not what a TV says")
      return try {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
      } catch (e: Exception) {
        throw IOException("what the TV says can't be read", e)
      }
    }

    private fun Element.all(name: String): List<Element> = getElementsByTagName("*").let { all -> (0 until all.length).mapNotNull { all.item(it) as? Element } }.filter { it.tagName.substringAfter(':') == name }
    private fun Element.children(): List<Element> = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
    private fun Element.text(name: String): String? = all(name).firstOrNull()?.textContent?.trim()
  }
}
