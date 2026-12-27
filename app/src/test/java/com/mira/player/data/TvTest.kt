package com.mira.player.data

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvTest {
  private val home = InetAddress.getByName("127.0.0.1")
  private val door = ServerSocket(0, 50, home)
  private val told = CopyOnWriteArrayList<Pair<String, String>>()
  private val about = URL("http://127.0.0.1:${door.localPort}/about.xml")

  /** What it answers to a question, or null for a refusal. */
  private var answers: (String) -> String? = { "" }

  init {
    thread(isDaemon = true) {
      while (true) {
        val caller = runCatching { door.accept() }.getOrNull() ?: break
        caller.use {
          val from = it.getInputStream().bufferedReader()
          val head = generateSequence { from.readLine()?.takeIf(String::isNotEmpty) }.toList()
          val length = head.firstOrNull { line -> line.startsWith("content-length", true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
          val body = CharArray(length).also { all ->
            var got = 0
            while (got < length) got += from.read(all, got, length - got).also { n -> check(n > 0) }
          }.concatToString()
          val what = head.firstOrNull { line -> line.startsWith("soapaction", true) }?.substringAfter('#')?.trim('"')
          val (status, text) = if (what == null) 200 to ABOUT else {
            told += what to body
            answers(what)?.let { inside -> 200 to envelope("<u:${what}Response xmlns:u=\"x\">$inside</u:${what}Response>") }
              ?: (500 to envelope("<s:Fault><detail><UPnPError><errorCode>714</errorCode><errorDescription>Illegal MIME-type</errorDescription></UPnPError></detail></s:Fault>"))
          }
          it.getOutputStream().write("HTTP/1.1 $status X\r\nContent-Length: ${text.toByteArray().size}\r\nConnection: close\r\n\r\n$text".toByteArray())
        }
      }
    }
  }

  private fun envelope(inside: String) = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>$inside</s:Body></s:Envelope>"

  @After
  fun off() = door.close()

  @Test
  fun `a TV that is asked says where it describes itself`() {
    DatagramSocket(0, home).use { tv ->
      thread(isDaemon = true) {
        val question = DatagramPacket(ByteArray(2048), 2048)
        runCatching {
          tv.receive(question)
          fun say(where: String) = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: $where\r\nST: x\r\n\r\n".toByteArray().let { tv.send(DatagramPacket(it, it.size, question.socketAddress)) }
          say("http://192.0.2.1/elsewhere.xml")
          say("$about")
          say("$about")
        }
      }
      val found = ArrayList<URL>()
      Tv.call(null, "127.0.0.1", tv.localPort, 1_500) { found += it }
      // Once, and not the one that leads to somebody else
      assertEquals(listOf(about), found)
    }
  }

  @Test
  fun `it is told what to play, where, and how loud`() {
    val tv = Tv.at(about)!!
    assertEquals("Living room & kitchen", tv.name)
    answers = { what ->
      when (what) {
        "GetTransportInfo" -> "<CurrentTransportState>PAUSED_PLAYBACK</CurrentTransportState>"
        "GetPositionInfo" -> "<TrackDuration>1:02:03.500</TrackDuration><RelTime>0:01:05</RelTime>"
        "GetVolume" -> "<CurrentVolume>17</CurrentVolume>"
        else -> ""
      }
    }
    tv.open("http://127.0.0.1/a?b&c", "Tom & <Jerry>", "video/mp4", 5)
    // Twice wrapped: the description is a text inside of the question
    assertTrue(told.last().second, "Tom &amp;amp; &amp;lt;Jerry&amp;gt;" in told.last().second && "http://127.0.0.1/a?b&amp;c" in told.last().second)
    tv.seek(3_725_000)
    assertTrue("<Target>1:02:05</Target>" in told.last().second)
    val now = tv.now()
    assertEquals(Tv.State.RESTS, now.state)
    assertEquals(65_000L, now.positionMs)
    assertEquals(3_723_500L, now.durationMs)
    assertEquals(17, tv.loudness())
    tv.setLoudness(20)
    assertTrue("<DesiredVolume>20</DesiredVolume>" in told.last().second)
  }

  @Test
  fun `a refusal says why`() {
    val tv = Tv.at(about)!!
    answers = { null }
    val refused = runCatching { tv.play() }.exceptionOrNull()
    assertEquals(714, (refused as Tv.Refused).code)
    assertNull(tv.loudness())
  }

  @Test
  fun `times are read, and what isn't one is nothing`() {
    assertEquals(3_661_000L, Tv.ms("01:01:01"))
    assertNull(Tv.ms("NOT_IMPLEMENTED"))
    assertEquals("0:00:09", Tv.clock(9_999))
    assertEquals("11:00:00", Tv.clock(39_600_000))
  }

  @Test
  fun `a small text can't become a huge one`() {
    val bomb = "<?xml version=\"1.0\"?><!DOCTYPE a [<!ENTITY b \"bbbb\">]><a>&b;</a>".toByteArray()
    assertTrue(runCatching { Tv.parse(bomb) }.exceptionOrNull() is IOException)
  }

  private companion object {
    const val ABOUT = """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device><friendlyName>Living room &amp; kitchen</friendlyName><UDN>uuid:1</UDN><serviceList>
<service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/sound</controlURL></service>
<service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/play</controlURL></service></serviceList></device></root>"""
  }
}
