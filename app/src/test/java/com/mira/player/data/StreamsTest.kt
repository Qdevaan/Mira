package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamsTest {
  private val master = """
    #EXTM3U
    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="sound/en.m3u8"
    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="Deutsch",LANGUAGE="de",URI="sound/de.m3u8"
    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="ac3",NAME="English",LANGUAGE="en",URI="sound/en-ac3.m3u8"
    #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",LANGUAGE="en",URI="subs/en.m3u8"
    #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="Español, forced",LANGUAGE="es",URI="subs/es.m3u8"
    #EXT-X-STREAM-INF:BANDWIDTH=1200000,AVERAGE-BANDWIDTH=1000000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="aac",SUBTITLES="subs"
    360.m3u8
    #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,FRAME-RATE=59.940,CODECS="avc1.640028,mp4a.40.2",AUDIO="aac",SUBTITLES="subs"
    /films/1080.m3u8?key=a,b
    #EXT-X-STREAM-INF:BANDWIDTH=6000100,RESOLUTION=1920x1080,FRAME-RATE=59.940,CODECS="avc1.640028,ac-3",AUDIO="ac3",SUBTITLES="subs"
    1080-ac3.m3u8
    #EXT-X-STREAM-INF:BANDWIDTH=130000,CODECS="mp4a.40.2",AUDIO="aac"
    sound/en.m3u8
  """.trimIndent()

  private val at = "https://example.org/films/open-sea/master.m3u8?t=1"

  @Test
  fun `lists the qualities, sounds and subtitles of a stream`() {
    assertTrue(Hls.isOne(master))
    assertTrue(Hls.isMaster(master))
    val asked = ArrayList<String>()
    val offering = Offerings.offer(at, Hls.master(master, at)) { asked += it; emptyList() }
    assertEquals("open-sea", offering.name)
    assertEquals(listOf("1080p 60", "360p"), offering.pictures.map { it.label })
    val best = offering.pictures.first()
    assertEquals(listOf("English", "German"), offering.soundsOf(best).map { it.label })
    assertEquals(listOf("English", "Spanish, Español, forced"), offering.subtitlesOf(best).map { it.label })
    best.pieces!!()
    offering.soundsOf(best)[1].pieces!!()
    assertEquals(listOf("https://example.org/films/1080.m3u8?key=a,b", "https://example.org/films/open-sea/sound/de.m3u8"), asked)
    // Asked again, they are called the same
    assertEquals(offering.pictures.map { it.id }, Offerings.offer(at, Hls.master(master, at)) { emptyList() }.pictures.map { it.id })
  }

  @Test
  fun `sound that is already in the picture needs no pieces`() {
    val text = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=360x640\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS=\"mp4a.40.5\"\nsound.m3u8\n"
    val offering = Offerings.offer(at, Hls.master(text, at)) { emptyList() }
    assertEquals(listOf("360p"), offering.pictures.map { it.label })
    assertTrue(offering.soundsOf(offering.pictures.first()).isEmpty())
    assertEquals(listOf(Offerings.ONLY_SOUND), offering.soundsOf(null).map { it.id })
  }

  @Test
  fun `reads the pieces of a stream`() {
    val list = Hls.playlist(
      "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\na.ts\n#EXTINF:4.5,Title\nhttps://cdn.example.org/b.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:6,\nc.ts\n#EXT-X-ENDLIST\n",
      "https://example.org/x/list.m3u8",
    )
    assertTrue(list.ended)
    assertFalse(list.locked)
    assertEquals(16.5, list.seconds, 0.001)
    assertEquals(listOf("https://example.org/x/a.ts", "https://cdn.example.org/b.ts", "https://example.org/x/c.ts"), list.pieces.map { it.address })
    assertEquals(listOf(0, 0, 1), list.pieces.map { it.section })
  }

  @Test
  fun `reads parts of one file, and heads`() {
    val list = Hls.playlist(
      """#EXTM3U
        |#EXT-X-MAP:URI="all.mp4",BYTERANGE="800@0"
        |#EXTINF:4,
        |#EXT-X-BYTERANGE:1000@800
        |all.mp4
        |#EXTINF:4,
        |#EXT-X-BYTERANGE:500
        |all.mp4
        |#EXT-X-DISCONTINUITY
        |#EXTINF:4,
        |#EXT-X-BYTERANGE:100
        |all.mp4
        |#EXT-X-MAP:URI="other.mp4"
        |#EXTINF:4,
        |o1.m4s
        |#EXT-X-ENDLIST""".trimMargin(),
      "https://example.org/list.m3u8",
    )
    assertEquals(listOf(0L to 800L, 800L to 1000L, 1800L to 500L, 0L to 800L, 2300L to 100L, 0L to -1L, 0L to -1L), list.pieces.map { it.from to it.length })
    assertEquals(listOf(0, 0, 0, 1, 1, 2, 2), list.pieces.map { it.section })
  }

  @Test
  fun `tells what can't be downloaded`() {
    assertFalse(Hls.playlist("#EXTM3U\n#EXTINF:6,\na.ts\n", at).ended)
    assertTrue(Hls.playlist("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n#EXTINF:6,\na.ts\n#EXT-X-ENDLIST", at).locked)
    assertFalse(Hls.playlist("#EXTM3U\n#EXT-X-KEY:METHOD=NONE\n#EXTINF:6,\na.ts\n#EXT-X-ENDLIST", at).locked)
    val locked = """<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" mediaPresentationDuration="PT10S"><Period><AdaptationSet mimeType="video/mp4"><ContentProtection schemeIdUri="urn:uuid:x"/>
      <Representation id="1" bandwidth="1" width="2" height="2"><BaseURL>a.mp4</BaseURL></Representation></AdaptationSet></Period></MPD>"""
    assertTrue(Dash.read(locked, at).locked)
  }

  @Test
  fun `reads DASH with templates, times and whole files`() {
    val text = """<?xml version="1.0"?><MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="P0Y0M0DT0H0M10.5S"><BaseURL>v/</BaseURL><Period>
      <AdaptationSet contentType="video" mimeType="video/mp4" frameRate="25/1"><SegmentTemplate timescale="1000" duration="4000" startNumber="1" initialization="${'$'}RepresentationID${'$'}/init.mp4" media="${'$'}RepresentationID${'$'}/${'$'}Number%05d${'$'}.m4s"/>
        <Representation id="hd" codecs="avc1.640028" bandwidth="5000000" width="1920" height="1080"/><Representation id="sd" codecs="avc1.4d401e" bandwidth="900000" width="640" height="360"/></AdaptationSet>
      <AdaptationSet mimeType="audio/mp4" lang="en" codecs="mp4a.40.2"><SegmentTemplate timescale="100" initialization="a.mp4" media="a-${'$'}Time${'$'}.m4s"><SegmentTimeline><S t="0" d="400" r="1"/><S d="250"/></SegmentTimeline></SegmentTemplate>
        <Representation id="a" bandwidth="128000"/></AdaptationSet>
      <AdaptationSet mimeType="audio/webm" lang="en" codecs="opus"><Representation id="o" bandwidth="96000"><BaseURL>o.webm</BaseURL></Representation></AdaptationSet>
      <AdaptationSet mimeType="text/vtt" lang="fr"><Representation id="t" bandwidth="1"><BaseURL>fr.vtt</BaseURL></Representation></AdaptationSet></Period></MPD>"""
    val list = Dash.read(text, "https://example.org/film/manifest.mpd")
    assertEquals(10.5, list.seconds, 0.001)
    val offering = Offerings.offer("https://example.org/film/manifest.mpd", list)
    assertEquals("film", offering.name)
    assertEquals(listOf("1080p", "360p"), offering.pictures.map { it.label })
    assertEquals(listOf("init.mp4", "00001.m4s", "00002.m4s", "00003.m4s").map { "https://example.org/film/v/hd/$it" }, offering.pictures.first().pieces!!().map { it.address })
    assertEquals(10.5, offering.pictures.first().pieces!!().sumOf { it.seconds }, 0.001)
    // Opus doesn't fit into the same file as this picture
    assertEquals(listOf("mp4a.40.2"), offering.sounds.map { it.codecs })
    assertEquals(listOf("a.mp4", "a-0.m4s", "a-400.m4s", "a-800.m4s"), offering.sounds.single().pieces!!().map { it.address.substringAfterLast('/') })
    assertEquals("French", offering.subtitles.single().label)
    assertEquals("https://example.org/film/v/fr.vtt", offering.subtitles.single().pieces!!().single().address)
  }

  @Test
  fun `knows what fits into which file`() {
    assertEquals(Codec.Container.MP4, Codec.container("avc1.640028,mp4a.40.2"))
    assertEquals(Codec.Container.MP4, Codec.container("hvc1.1.6.L93"))
    assertEquals(Codec.Container.WEBM, Codec.container("vp09.00.40.08,opus"))
    assertNull(Codec.container("avc1.640028,ec-3"))
    assertNull(Codec.container("av01.0.08M.08", newPhone = false))
    assertEquals(Codec.Container.MP4, Codec.container(""))
  }

  @Test
  fun `names fit for files`() {
    assertEquals("What If Part 2", Offerings.clean("What: If?  Part/2 "))
    assertEquals("Video", Offerings.clean("???"))
    assertEquals("big-buck-bunny", Offerings.nameOf("https://cdn.example.org/vod/big-buck-bunny/hls/1080p/index.m3u8".replace("1080p/", "")))
    assertEquals("trailer_hd", Offerings.nameOf("https://cdn.example.org/a/trailer_hd.m3u8"))
  }

  @Test
  fun `subtitles in pieces become one file`() {
    val one = "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\n\n00:00:01.000 --> 00:00:02.000\nHello\n".toByteArray()
    // The clock of the video says 10 s when it begins
    assertEquals(listOf(Line(1000, 2000, "Hello")), Lines.piece(one, 10.0))
    assertEquals(listOf(Line(2400, 3400, "Hello")), Lines.piece(one, 8.6))
    // It has nothing to do with that of the video
    assertEquals(listOf(Line(1000, 2000, "Hello")), Lines.piece(one, 50_000.0))
    val all = Lines.together(listOf(listOf(Line(0, 1000, "a"), Line(1000, 3000, "b\nc")), listOf(Line(1000, 3000, "b\nc"), Line(3_700_500, 3_701_000, "d"))))
    val srt = Lines.srt(all)
    assertTrue(srt, srt.startsWith("1\n00:00:00,000 --> 00:00:01,000\na\n\n2\n"))
    assertTrue(srt, "01:01:40,500 --> 01:01:41,000" in srt)
    assertEquals(all, Lines.read(srt.toByteArray()))
  }
}
