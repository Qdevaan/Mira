package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class NamesTest {
  private fun check(file: String, title: String, season: Int? = null, episode: Int? = null, year: Int? = null) =
    assertEquals(file, Tidy(title, season, episode, year), Names.of(file))

  @Test
  fun episodes() {
    check("Show.Name.S01E04.1080p.WEB-DL.x265.mkv", "Show Name", 1, 4)
    check("The Office - 2x05 - Halloween.avi", "The Office", 2, 5)
    check("[Group] Some Anime - 07 [1080p][ABCD1234].mkv", "Some Anime", null, 7)
    check("[Group] Some Anime - 12v2 (720p).mkv", "Some Anime", null, 12)
    check("Drama Episode 12.mp4", "Drama", null, 12)
    check("Doctor.Who.2005.S03E10.720p.mkv", "Doctor Who", 3, 10)
    check("Planet_Earth_S02E01_HDR.mkv", "Planet Earth", 2, 1)
    check("Dark Season 2 Episode 3.mkv", "Dark", 2, 3)
  }

  @Test
  fun films() {
    check("Inception.2010.1080p.BluRay.x264-GROUP.mkv", "Inception", year = 2010)
    check("2012.2009.720p.mkv", "2012", year = 2009)
    check("The Matrix (1999).mkv", "The Matrix", year = 1999)
    check("Blade Runner 2049 (2017) [4K].mkv", "Blade Runner 2049", year = 2017)
    check("Spirited Away 1080p dual audio.mkv", "Spirited Away")
    check("Dune2021.1080p.mkv", "Dune", year = 2021)
    check("scout2015, Scramble up your name.mp4", "scout2015, Scramble up your name")
  }

  @Test
  fun ownVideos() {
    check("20261225_143012.mp4", "25 Dec 2026, 14:30")
    check("VID_20260704_090507.mp4", "4 Jul 2026, 09:05")
    check("PXL_20260704_090507123.mp4", "4 Jul 2026, 09:05")
    check("VID-20260704-WA0003.mp4", "WhatsApp, 4 Jul 2026")
    check("Screen_Recording_20260704_090507_Chrome.mp4", "4 Jul 2026, 09:05")
  }

  @Test
  fun leavesTheRestAlone() {
    check("holiday in rome.mp4", "holiday in rome")
    check("lecture 1920x1080.mp4", "lecture")
    check("1080p.mkv", "1080p")
    check("Mr. Robot trailer.mp4", "Mr. Robot trailer")
    check("20269999_143012.mp4", "20269999 143012")
    check("noextension", "noextension")
  }

  @Test
  fun labels() {
    assertEquals("Show Name, episode 4", Names.of("Show.Name.S01E04.mkv").label)
    assertEquals("Show Name, season 2, episode 4", Names.of("Show.Name.S02E04.mkv").label)
    assertEquals("Inception (2010)", Names.of("Inception.2010.1080p.mkv").label)
    assertEquals("Episode 3", Names.of("S01E03.mkv").label)
  }

  @Test
  fun aPieceOfAnEpisodeIsNoEpisode() {
    assertEquals("Blue Planet, episode 1 [0.52-1.04]", Names.clip("Blue Planet, episode 1", 52_400, 64_900))
    assertEquals("Inception (2010) [1.02.03-1.02.40]", Names.clip("Inception (2010)", 3_723_000, 3_760_000))
    check("Blue Planet, episode 1 [0.52-1.04].mp4", "Blue Planet, episode 1, 0:52–1:04")
    check("Inception (2010) [1.02.03-1.02.40].mp4", "Inception (2010), 1:02:03–1:02:40")
    // Others put other things into such brackets
    check("[Group] Some Anime - 07 [1080p].mkv", "Some Anime", null, 7)
  }

  @Test
  fun inLargeLetters() {
    assertEquals("Show Name", Names.of("Show.Name.S02E04.mkv").bare)
    assertEquals("Inception", Names.of("Inception.2010.1080p.mkv").bare)
    assertEquals("Episode 3", Names.of("S01E03.mkv").bare)
  }
}
