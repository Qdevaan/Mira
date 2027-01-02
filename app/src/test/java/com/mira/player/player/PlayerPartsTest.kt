package com.mira.player.player

import com.mira.player.data.PictureLook
import com.mira.player.data.Voices
import com.mira.player.ui.brief
import com.mira.player.ui.clock
import com.mira.player.ui.left
import com.mira.player.ui.times
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlayerPartsTest {
  @Test
  fun putsFiltersTogether() {
    assertEquals("", Sound.filters(Voices.OFF, false))
    assertEquals("lavfi=[${Sound.EVEN}]", Sound.filters(Voices.OFF, true))
    val both = Sound.filters(Voices.CLEARER, true)
    assertTrue(both.startsWith("lavfi=[aformat") && both.endsWith("],lavfi=[${Sound.EVEN}]"))
    // For FFmpeg on the computer that builds the app, which tries them on real sound
    File("build").mkdirs()
    File("build/filters.txt").writeText(listOf(Sound.speech(Voices.CLEARER), Sound.speech(Voices.MUCH_CLEARER), Sound.EVEN, Sound.equalizer(listOf(7, 4, 0, 0, 0)), listOf(Sound.HEADPHONES, Sound.sides(true, -40)).joinToString(",")).joinToString("\n", postfix = "\n"))
  }

  @Test
  fun whatIsAsItWasNeedsNoFilter() {
    assertNull(Sound.equalizer(listOf(0, 0, 0, 0, 0)))
    assertNull(Sound.equalizer(emptyList()))
    assertNull(Sound.sides(false, 0))
    assertEquals("aformat=channel_layouts=stereo,pan=stereo|FL=1.0*FL|FR=0.6*FR", Sound.sides(false, -40))
    assertTrue(Sound.PRESETS.all { it.second.size == Sound.BANDS.size })
    assertNull(Shaders.look(PictureLook(), false))
    assertTrue(Shaders.look(PictureLook(), true)!!.startsWith("//!HOOK OUTPUT\n"))
    // No commas in numbers, whatever the phone's language is
    assertTrue("1.2311" in Shaders.look(PictureLook(contrast = 30), false)!!)
  }

  private fun subtitles(id: Int, language: String?, forced: Boolean = false) = Track(id, TrackKind.SUBTITLES, language = language, forced = forced)

  @Test
  fun helpsInTheLanguageThatIsSpoken() {
    val english = Track(1, TrackKind.AUDIO, language = "eng", selected = true)
    assertEquals(3, Track.helper(listOf(english, subtitles(2, "de"), subtitles(3, "en")), "de")?.id)
    assertEquals(2, Track.helper(listOf(subtitles(1, "fr"), subtitles(2, "deu")), "de")?.id)
    assertEquals(1, Track.helper(listOf(subtitles(1, "fr"), subtitles(2, "it")), "de")?.id)
    assertNull(Track.helper(listOf(english, subtitles(2, "en", forced = true)), "en"))
  }

  @Test
  fun namesTracks() {
    assertEquals("English", Track(1, TrackKind.AUDIO, language = "en").label)
    assertEquals("English · Commentary", Track(1, TrackKind.AUDIO, language = "en", title = "Commentary").label)
    assertEquals("English", Track(1, TrackKind.AUDIO, language = "en", title = "english").label)
    assertEquals("Film.srt", Track(1, TrackKind.SUBTITLES, title = "srt", file = "/sdcard/Movies/Film.srt").label)
    assertEquals("German", Track(1, TrackKind.SUBTITLES, language = "de", title = "de.srt", file = "/sdcard/Movies/Film.de.srt").label)
    assertEquals("MarginL=384,MarginR=384", Track.sides("[Script Info]\r\nPlayResX: 1920\r\nPlayResY: 1080\r\n", 60))
    assertEquals("MarginL=0,MarginR=0", Track.sides("[Script Info]\nPlayResY: 288", 100))
    assertEquals("MarginL=96,MarginR=96", Track.sides("", 50))
    assertEquals("Track 4", Track(4, TrackKind.AUDIO, language = "und").label)
    assertEquals("AC-3, 5.1", Track(1, TrackKind.AUDIO, codec = "ac3", channels = 6).detail)
  }

  @Test
  fun findsTheChapter() {
    val chapters = listOf(Chapter("A", 0), Chapter("B", 10_000))
    assertEquals("A", Chapter.at(chapters, 9_999)?.title)
    assertEquals("B", Chapter.at(chapters, 10_000)?.title)
    assertNull(Chapter.at(emptyList(), 5))
  }

  @Test
  fun words() {
    assertEquals("1:23", clock(83_000))
    assertEquals("1:00:05", clock(3_605_000))
    assertEquals("0:00", clock(-5))
    assertEquals("1 min left", left(59_000))
    assertEquals("1 h 1 min left", left(3_660_000))
    assertEquals("1 h left", left(3_601_000))
    // As long as the clock says: a minute and a moment isn't two
    assertEquals("1 min", brief(60_020))
    assertEquals("1 min", brief(1_000))
    assertEquals("2 h", brief(7_195_000))
    assertEquals("1 h 31 min", brief(5_460_000))
    assertEquals("1×", times(1.0))
    assertEquals("1.25×", times(1.25))
    assertEquals("0.5×", times(0.5))
  }
}
