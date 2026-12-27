package com.mira.player.data

import com.mira.player.player.Light
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostersTest {
  private fun video(name: String, minutes: Int = 100, hidden: Boolean = false) = Video("content://media/1", name, durationMs = minutes * 60_000L, hidden = hidden)

  @Test
  fun `only films are asked about`() {
    assertTrue(Posters.isFilm(video("Inception.2010.1080p.BluRay.x264.mkv")))
    assertTrue(Posters.isFilm(video("Some.Film.WEB-DL.mkv")))
    assertFalse("too short", Posters.isFilm(video("Inception.2010.mkv", minutes = 3)))
    assertFalse("private", Posters.isFilm(video("Inception.2010.mkv", hidden = true)))
    assertFalse("an episode", Posters.isFilm(video("Show.S01E01.1080p.BluRay.mkv")))
    assertFalse("filmed", Posters.isFilm(video("20261225_143012.mp4")))
    assertFalse("a lecture", Posters.isFilm(video("lecture 1080p.mp4")))
  }

  private fun show(id: Long, title: String) = Found(id, title, "", "", "https://example.org/$id.jpg", "")

  private fun picked(title: String, vararg found: Found, elsewhere: Map<Long, List<String>> = emptyMap()) =
    runBlocking { Posters.pick(title, found.toList()) { elsewhere[it.id].orEmpty() }?.id }

  @Test
  fun `a show is known by its name, here or elsewhere`() {
    assertEquals(1L, picked("The Office", show(1, "The Office"), show(2, "The Office")))
    assertEquals(2L, picked("Mr Robot", show(1, "Robot Wars"), show(2, "Mr. Robot")))
    assertEquals(3L, picked("Blue Planet", show(1, "Blue Planet III"), show(2, "Blue Planet II"), show(3, "The Blue Planet")))
    val heist = arrayOf(show(1, "Money Heist: Korea - Joint Economic Area"), show(2, "La Casa de Papel"))
    assertEquals(2L, picked("Money Heist", *heist, elsewhere = mapOf(1L to listOf("House of Paper"), 2L to listOf("Money Heist"))))
    assertEquals(1L, picked("Frieren", show(1, "Frieren: Beyond Journey's End"), show(2, "Frieden")))
    assertNull(picked("Maths lessons", show(1, "Lessons"), show(2, "Math")))
    assertNull(picked("Anything"))
  }

  @Test
  fun `reads what TVmaze says`() {
    val answer = """[{"score":1.1,"show":{"id":169,"url":"https://www.tvmaze.com/shows/169/x","name":"Some Show","genres":["Drama","Crime"],"premiered":"2008-01-20",
      "image":{"medium":"https://a/m.jpg","original":"https://a/o.jpg"},"summary":"<p><b>Some Show</b> is about<br> Tom &amp; Ann.</p>"}},
      {"score":0.5,"show":{"id":2,"url":"u","name":"No picture","genres":[],"premiered":null,"image":null,"summary":null}}]"""
    val (one, two) = Posters.shows(answer)
    assertEquals(Found(169, "Some Show", "2008, Drama, Crime", "Some Show is about Tom & Ann.", "https://a/o.jpg", "https://www.tvmaze.com/shows/169/x"), one)
    assertNull(two.picture)
    assertEquals("", two.about)
    assertEquals(listOf("La casa"), Posters.names("""[{"name":"La casa","country":null}]"""))
    assertTrue(Posters.shows("").isEmpty())
  }

  private fun page(index: Int, title: String, description: String, extract: String, wide: Int = 260, high: Int = 385) =
    """{"index":$index,"title":"$title","description":"$description","extract":"$extract","fullurl":"https://en.wikipedia.org/$index","thumbnail":{"source":"https://upload/$index.jpg","width":$wide,"height":$high}}"""

  private fun film(name: String, vararg pages: String) = Posters.film(Names.of(name), """{"query":{"pages":[${pages.joinToString(",")}]}}""")

  @Test
  fun `a film is the right one, from the right year`() {
    val metropolis = arrayOf(
      page(2, "Metropolis (2001 film)", "2001 anime film", "Metropolis is a 2001 film"), page(3, "Metropolis (novel)", "1926 novel", "made into a 1927 film"),
      page(1, "Metropolis (1927 film)", "German silent film", "Metropolis is a 1927 film", 500, 1107),
    )
    assertEquals("Metropolis (1927 film)", film("Metropolis.1927.mkv", *metropolis)?.title)
    assertEquals("Metropolis (2001 film)", film("Metropolis.2001.mkv", *metropolis)?.title)
    assertNull(film("Metropolis.1999.mkv", *metropolis))
    assertEquals("Seven (1995 film)", film("Se7en.1995.mkv", page(1, "Seven (1995 film)", "1995 film", "Seven (stylized as Se7en) is a 1995 film"))?.title)
    assertEquals("Dune: Part Two", film("Dune.Part.Two.2024.mkv", page(1, "Dune: Part Two", "Film by D. V.", "Dune: Part Two is a 2024 film"))?.title)
    assertNull(film("Inception.2010.mkv", page(1, "Inception (soundtrack)", "2010 soundtrack album", "music of the film")))
    assertNull("what one did oneself", film("Holiday in Rome 2019.mkv", page(1, "Roman Holiday", "1953 comedy", "Roman Holiday is a 1953 film")))
    assertNull("a picture that is no poster", film("The.Batman.2022.mkv", page(1, "The Batman (film)", "2022 film", "a 2022 film", 330, 210))?.picture)
    assertNull(Posters.film(Names.of("Nothing.2010.mkv"), """{"batchcomplete":true}"""))
  }

  @Test
  fun `asks Wikipedia in its way`() {
    val question = Posters.question(Names.of("Tom & Ann (2010).mkv"))
    assertTrue(question, "gsrsearch=Tom+%26+Ann+2010+film" in question)
  }

  @Test
  fun `knows what is HDR and how bright it may be`() {
    assertTrue(Light.isHdr("pq") && Light.isHdr("hlg"))
    assertFalse(Light.isHdr("bt.1886") || Light.isHdr(null))
    assertTrue(listOf("Sea.2024.2160p.HDR10+.mkv", "Sea.HDR.mkv", "Sea.2160p.DV.mkv", "Sea [Dolby Vision].mkv").all(Names::isHdr))
    assertFalse(listOf("Hdrive.mkv", "Sea.HDRip.mkv", "DVD Sea.mkv").any(Names::isHdr))
    assertEquals(1000, Light.fitting(2600f))
    assertEquals(600, Light.fitting(600f))
    assertEquals(400, Light.fitting(120f))
    assertEquals(1000, Light.fitting(0f))
    assertEquals(1000, Light.fitting(Float.NaN))
  }
}
