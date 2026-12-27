package com.mira.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.mira.player.data.Look
import com.mira.player.data.Tint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Sees to it that no screen has a number, a colour or a corner of its own, and that everything can be read. */
class TokensTest {
  private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.toList()

  /** Where the rules are made, and the icons. */
  private val screens = sources.filter { it.name != "Tokens.kt" && it.name != "Glyphs.kt" }

  private fun nowhere(what: String, pattern: String, but: Set<String> = emptySet()) {
    val regex = Regex(pattern)
    val found = screens.filter { it.name !in but }.flatMap { file ->
      file.readLines().withIndex().filter { (_, line) -> !line.startsWith("import ") && regex.containsMatchIn(line) }.map { (n, line) -> "${file.name}:${n + 1} ${line.trim()}" }
    }
    assertTrue("$what:\n" + found.joinToString("\n"), found.isEmpty())
  }

  @Test
  fun screensAreMadeOfTokensOnly() {
    assertTrue(screens.size > 30)
    nowhere("Sizes", """\d\.(dp|sp)\b""")
    nowhere("Colours", """Color\((0x|\d)|Color\.(White|Black|Red|Green|Blue|Yellow|Gray)|MaterialTheme\.colorScheme""")
    nowhere("Letters", """TextStyle\(|FontWeight\.|MaterialTheme\.typography|fontSize""")
    nowhere("Corners", """RoundedCornerShape|CircleShape|MaterialTheme\.shapes""")
    // The light beside the picture is part of the video, and only there when it is turned on
    nowhere("Gradients", """Brush\.|\.blur\(|\.shadow\(""", but = setOf("Glow.kt"))
    nowhere("Icons", """Icons\.|R\.drawable\.(?!ic_(play|pause|back|on|download)\b)""")
  }

  /** Without a tint, everything is of one grey: neither warm nor cold. */
  @Test
  fun allGreysAreOfOneTone() {
    for (look in Look.entries) for (phoneIsDark in listOf(true, false)) {
      val palette = paletteOf(look, Tint.PLAIN, phoneIsDark)
      for (one in listOf(palette.background, palette.raised, palette.high, palette.text, palette.muted, palette.accent, palette.onAccent, Over.text, Over.muted, Over.touched)) {
        assertTrue("$look: $one", one.red == one.green && one.green == one.blue)
      }
    }
  }

  @Test
  fun nothingIsHiddenBeyondTheSide() = nowhere("Rows that have to be pushed", """horizontalScroll""")

  /** A button never has two lines of text, so all of them write through the same function. */
  @Test
  fun buttonsHaveOneLine() {
    val parts = screens.first { it.name == "Parts.kt" }.readText()
    for (button in listOf("fun Solid", "fun Quiet", "fun Doors")) {
      val body = parts.substringAfter(button).substringBefore("\n}\n")
      assertTrue(button, Regex("""\bName\(""").containsMatchIn(body) && !Regex("""\bText\(""").containsMatchIn(body))
    }
  }

  @Test
  fun aZeroInACodeIsNoLetter() = assertTrue("zero" in Type.label.code.fontFeatureSettings.orEmpty())

  @Test
  fun distancesAreOfTheScale() {
    assertEquals(listOf(4f, 8f, 12f, 16f, 24f, 32f), listOf(Space.xs, Space.s, Space.m, Space.l, Space.xl, Space.xxl).map { it.value })
  }

  @Test
  fun oneFontInFiveSizesAndTwoWeights() {
    assertEquals(5, Type.all.map { it.fontSize }.distinct().size)
    assertEquals(1, Type.all.map { it.fontFamily }.distinct().size)
    assertEquals(2, (Type.all + Type.all.map { it.strong }).map { it.fontWeight }.distinct().size)
    // Timers must not move
    assertTrue(Type.all.all { it.fontFeatureSettings == "tnum" })
  }

  @Test
  fun buttonsAreLargeEnough() {
    assertTrue(Size.touch.value >= 48)
    // Play is the largest
    assertTrue(Size.play > Size.touch)
  }

  private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
  }

  @Test
  fun everythingCanBeRead() {
    for (look in Look.entries) for (tint in Tint.entries) for (phoneIsDark in listOf(true, false)) {
      val palette = paletteOf(look, tint, phoneIsDark)
      for (ground in listOf(palette.background, palette.raised, palette.high)) {
        for ((name, ink) in listOf("text" to palette.text, "muted" to palette.muted, "accent" to palette.accent, "error" to palette.error)) {
          val now = contrast(ink, ground)
          assertTrue("$look $tint: $name has only $now", now >= 4.5f)
        }
      }
      assertTrue("$look $tint: on the accent", contrast(palette.onAccent, palette.accent) >= 4.5f)
    }
  }

  /** Films from everywhere around the circle, pale and strong ones. */
  private val films = (0 until 360 step 15).flatMap { hue -> listOf(0f, 0.045f, 0.078f).flatMap { much -> listOf(14f, 120f, 180f).map { Tones(hue.toFloat(), much, (hue + it) % 360, if (much == 0f) 0f else 0.14f) } } }

  @Test
  fun everyFilmsColoursCanBeRead() {
    for (look in listOf(Look.DARK, Look.BLACK, Look.LIGHT)) for (film in films) {
      val palette = paletteOf(look, Tint.FILM, true, film = film)
      for (ground in listOf(palette.background, palette.raised, palette.high)) {
        for ((name, ink) in listOf("text" to palette.text, "muted" to palette.muted, "accent" to palette.accent, "error" to palette.error)) {
          val now = contrast(ink, ground)
          assertTrue("$look ${film.ground} ${film.much} ${film.accent}: $name has only $now", now >= 4.5f)
        }
      }
      assertTrue("$look ${film.accent}: on the accent", contrast(palette.onAccent, palette.accent) >= 4.5f)
      if (look != Look.LIGHT) for (picture in listOf(Color.White, Color.Black)) {
        assertTrue("$film over a video", contrast(palette.accent, Over.dim.compositeOver(picture)) >= 3f && contrast(palette.accent, Over.bar.compositeOver(picture)) >= 4.5f)
      }
    }
  }

  /** The signs are large, and the names on a folder are not. */
  @Test
  fun signsCanBeSeenOnTheirColours() = Hue.entries.forEach { hue ->
    assertTrue("$hue: ${contrast(Hue.ink, hue.colour)}", contrast(Hue.ink, hue.colour) >= 3f)
    assertTrue("$hue: ${contrast(Hue.ink, hue.deep)}", contrast(Hue.ink, hue.deep) >= 4.5f)
  }

  @Test
  fun aFilmGivesItsColours() {
    fun picture(vararg parts: Pair<Int, Int>) = IntArray(1000).also { all -> var at = 0; parts.forEach { (colour, count) -> repeat(count) { all[at++] = colour } } }
    // A blue film with something orange in it
    val blue = Film.from(picture(0x102040 to 850, 0xF08020 to 150))
    assertTrue("$blue", blue.ground in 220f..290f)
    assertTrue("$blue", blue.accent in 30f..80f)
    // Black and white stays without colours
    assertEquals(Tones(0f, 0f, 0f, 0f), Film.from(picture(0x202020 to 500, 0xB0B0B0 to 500)))
    assertEquals(20f, Film.apart(350f, 10f), 0.001f)
  }

  @Test
  fun lettersCanBeReadOverAnyVideo() {
    for (picture in listOf(Color.White, Color.Black, Color.Yellow, Color.Cyan)) {
      val ground = Over.bar.compositeOver(picture)
      assertTrue(contrast(Over.text, ground) >= 4.5f)
      assertTrue(contrast(Over.muted, ground) >= 4.5f)
      for (tint in Tint.entries) assertTrue("$tint", contrast(paletteOf(Look.DARK, tint, true).accent, ground) >= 4.5f)
    }
  }

  /** The buttons are there for a moment, and the video is to stay visible behind them. */
  @Test
  fun buttonsCanBeReadOverADimmedVideo() {
    for (picture in listOf(Color.White, Color.Black, Color.Yellow, Color.Cyan)) {
      val ground = Over.dim.compositeOver(picture)
      assertTrue(contrast(Over.text, ground) >= 4.5f)
      assertTrue(contrast(Over.muted, ground) >= 4.5f)
      // Of the accent are only the timeline and icons
      for (tint in Tint.entries) assertTrue("$tint", contrast(paletteOf(Look.DARK, tint, true).accent, ground) >= 3f)
    }
  }

  @Test
  fun thePhonesOwnColourIsTakenWhereThereIsOne() {
    val own = Color(0xFFAACCFF) to Color(0xFF114477)
    assertEquals(own.first, paletteOf(Look.BLACK, Tint.PHONE, false, own).accent)
    assertEquals(own.second, paletteOf(Look.PHONE, Tint.PHONE, false, own).accent)
    assertEquals(paletteOf(Look.DARK, Tint.PLAIN, true), paletteOf(Look.DARK, Tint.PHONE, true, null))
  }
}
