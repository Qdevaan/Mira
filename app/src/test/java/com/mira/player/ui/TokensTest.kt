package com.mira.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.mira.player.data.Look
import com.mira.player.data.Tint
import kotlin.math.abs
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
    // How strong the glass blurs is a matter of the glass alone
    nowhere("Sizes", """\d\.(dp|sp)\b""", but = setOf("Glass.kt"))
    nowhere("Colours", """Color\((0x|\d)|Color\.(White|Black|Red|Green|Blue|Yellow|Gray)|MaterialTheme\.colorScheme""")
    nowhere("Letters", """TextStyle\(|FontWeight\.|MaterialTheme\.typography|fontSize|FontFamily""")
    nowhere("Corners", """RoundedCornerShape|CircleShape|MaterialTheme\.shapes""")
    // The light beside the picture is part of the video, and only there when it is turned on
    nowhere("Gradients", """Brush\.|\.blur\(""", but = setOf("Glow.kt"))
    nowhere("Shades", """\bshadow\(""")
    nowhere("Icons", """Icons\.|R\.drawable\.(?!(ic_(play|pause|back|on|download|search)|hello)\b)""")
  }

  private fun lch(one: Color) = lchOf(one.red, one.green, one.blue)

  /** Without a tint, no colour can be seen anywhere: what is called grey has less of it than an eye finds. */
  @Test
  fun allGreysAreOfOneTone() {
    for (look in Look.entries) for (phoneIsDark in listOf(true, false)) {
      val palette = paletteOf(look, Tint.PLAIN, phoneIsDark)
      for (one in listOf(palette.background, palette.raised, palette.high, palette.sheet, palette.text, palette.muted, palette.accent, palette.fill, palette.onAccent, palette.pill, palette.onPill, Over.text, Over.muted, Over.touched, Over.panel, Over.glass)) {
        val (_, much, hue) = lch(one.compositeOver(palette.background))
        assertTrue("$look: $one has $much", much < 0.02f)
        // And where there is a trace of one, it is the same cool one
        if (much > 0.004f) assertTrue("$look: $one leans to $hue", hue in 200f..310f)
      }
    }
  }

  @Test
  fun nothingIsHiddenBeyondTheSide() = nowhere("Rows that have to be pushed", """horizontalScroll""")

  /** A button never has two lines of text, so all of them write through the same function. */
  @Test
  fun buttonsHaveOneLine() {
    val parts = screens.first { it.name == "Parts.kt" }.readText()
    for (button in listOf("fun Solid", "fun Quiet")) {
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

  /** One font in five sizes. It has two cuts, one for small letters and one for large ones, as its makers meant it. */
  @Test
  fun oneFontInFiveSizesAndTwoWeights() {
    assertEquals(5, Type.all.map { it.fontSize }.distinct().size)
    assertEquals(2, Type.all.map { it.fontFamily }.distinct().size)
    assertTrue(Type.all.all { (it.fontSize.value >= 20) == (it.fontFamily == Type.display.fontFamily) })
    assertEquals(2, (Type.all + Type.all.map { it.strong }).map { it.fontWeight }.distinct().size)
    // Thin letters that are small can't be read
    assertTrue(Type.all.all { (it.fontWeight?.weight ?: 0) >= 500 })
    // Timers must not move
    assertTrue(Type.all.all { it.fontFeatureSettings == "tnum" })
  }

  @Test
  fun buttonsAreLargeEnough() {
    assertTrue(Size.touch.value >= 48)
    // Play is the largest, on a video and below one, and then come those beside it
    assertTrue(Size.orbLarge > Size.orb && Size.orb > Size.touch)
    assertTrue(Size.playUp > Size.orb)
  }

  private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
  }

  /**
   * How strong the light of a film can be behind words: what Ambient makes of the whitest picture, and of the strongest colours. First where
   * it is strongest, at the upper edge, and then where the cards begin, which is below the title.
   */
  private fun lights(dark: Boolean): List<Pair<Color, Color>> = listOf(0xFFFFFF, 0x000000, 0xFFD040, 0xFF5030, 0x30FF60, 0x30D0FF, 0x4050FF, 0xF040FF).map { colour ->
    val wide = 20
    val high = 100
    val painted = Ambient.paint(Ambient.softened(IntArray(Ambient.WIDE * Ambient.HIGH) { colour or (255 shl 24) }, dark), dark, wide, high)
    fun strongest(from: Int) = Color(painted.drop(from * wide).maxBy { (if (dark) 1 else -1) * Color(it).luminance() })
    strongest(0) to strongest(11)
  }

  private data class Ink(val name: String, val colour: Color, val least: Float, val places: List<Color>)

  private fun everythingCanBeRead(palette: Palette, name: String, light: Color, below: Color = light) {
    val page = light.compositeOver(palette.background)
    val lower = below.compositeOver(palette.background)
    val raised = palette.raised.compositeOver(lower)
    val sheets = listOf(palette.sheet, palette.high.compositeOver(palette.sheet))
    val cards = listOf(raised, palette.high.compositeOver(raised))
    for ((what, ink, least, places) in listOf(
      Ink("text", palette.text, 7f, listOf(page, palette.high.compositeOver(lower)) + cards + sheets),
      Ink("muted", palette.muted, 4.5f, listOf(page, palette.high.compositeOver(lower)) + cards + sheets),
      // What went wrong, and words in the colour of the film, are on a card or a sheet, or among the rows of a page, but never on a field
      Ink("word", palette.word, 4.5f, listOf(page, raised) + sheets),
      Ink("error", palette.error, 4.5f, listOf(lower, raised) + sheets),
      // Lines and signs, which are larger than letters
      Ink("accent", palette.accent, 3f, listOf(lower) + cards + sheets),
    )) for (place in places) {
      val now = contrast(ink.compositeOver(place), place)
      assertTrue("$name: $what has only $now on $place", now >= least)
    }
    assertTrue("$name: on the accent", contrast(palette.onAccent, palette.accent) >= 3f)
    assertTrue("$name: on the large button", contrast(palette.onPill, palette.pill) >= 7f)
    // The knob of a switch that is on
    assertTrue("$name: knob ${contrast(palette.knob, palette.fill)}", contrast(palette.knob, palette.fill) >= 1.5f)
  }

  @Test
  fun everythingCanBeRead() {
    for (look in Look.entries) for (tint in Tint.entries) for (phoneIsDark in listOf(true, false)) {
      val palette = paletteOf(look, tint, phoneIsDark)
      everythingCanBeRead(palette, "$look $tint", palette.background)
    }
  }

  /** Whatever film lights the page, and however bright it is. */
  @Test
  fun everyFilmsColoursCanBeRead() {
    for (look in listOf(Look.DARK, Look.BLACK, Look.LIGHT)) {
      val lights = lights(look != Look.LIGHT)
      for (hue in 0 until 360 step 15) {
        val palette = paletteOf(look, Tint.FILM, true, film = Tones(hue.toFloat(), true))
        for ((light, below) in lights) everythingCanBeRead(palette, "$look $hue $light", light, below)
      }
    }
  }

  private fun picture(vararg parts: Pair<Int, Int>) = IntArray(1000).also { all -> var at = 0; parts.forEach { (colour, count) -> repeat(count) { all[at++] = colour } } }

  @Test
  fun aFilmGivesItsColour() {
    // The strongest one counts, even where there is less of it
    val warm = Film.from(picture(0x202428 to 850, 0xF08020 to 150))
    assertTrue("$warm", warm.vivid && warm.hue in 40f..80f)
    val blue = Film.from(picture(0x2050C0 to 700, 0x808080 to 300))
    assertTrue("$blue", blue.vivid && blue.hue in 240f..280f)
    // Black and white stays without colours, and so does a film with a few specks
    assertEquals(Tones.NONE, Film.from(picture(0x202020 to 500, 0xB0B0B0 to 500)))
    assertEquals(Tones.NONE, Film.from(picture(0x202020 to 997, 0x406040 to 3)))
    assertEquals(20f, Film.apart(350f, 10f), 0.001f)
  }

  /** What stands right on a video, in the worst case: one that is all white. Large letters need 3, and small ones 4.5. */
  @Test
  fun lettersCanBeReadOverAnyVideo() {
    for (picture in listOf(Color.White, Color.Black, Color.Yellow, Color.Cyan)) {
      for ((name, pane) in listOf("glass" to Over.glass, "bar" to Over.bar, "panel" to Over.panel)) {
        val ground = pane.compositeOver(picture)
        assertTrue("$name ${contrast(Over.text, ground)}", contrast(Over.text, ground) >= 4.5f)
        assertTrue("$name ${contrast(Over.muted, ground)}", contrast(Over.muted, ground) >= 4.5f)
      }
      // All of the panel's own words
      val ground = Over.panel.compositeOver(picture)
      for (tint in Tint.entries) {
        val palette = paletteOf(Look.DARK, tint, true)
        assertTrue("$tint ${contrast(palette.accent, ground)}", contrast(palette.accent, ground) >= 4.5f)
        assertTrue("$tint", contrast(palette.muted.compositeOver(ground), ground) >= 4.5f)
        // A button that is on
        assertTrue("$tint", contrast(palette.accent, Over.glass.compositeOver(picture)) >= 3f)
      }
    }
  }

  @Test
  fun thePhonesOwnColourIsTakenWhereThereIsOne() {
    val own = Color(0xFFAACCFF) to Color(0xFF114477)
    assertEquals(own.first, paletteOf(Look.BLACK, Tint.PHONE, false, own).accent)
    assertEquals(own.second, paletteOf(Look.PHONE, Tint.PHONE, false, own).accent)
    assertEquals(paletteOf(Look.DARK, Tint.PLAIN, true).accent, paletteOf(Look.DARK, Tint.PHONE, true, null).accent)
  }

  /** The light must not have steps that an eye could find, and it must be gone where the page ends. */
  @Test
  fun theLightOfAFilmGoesOutSoftly() {
    val points = IntArray(Ambient.WIDE * Ambient.HIGH) { n -> (255 shl 24) or if (n % Ambient.WIDE < 10) 0x2060E0 else 0xE06020 }
    val wide = 60
    val high = 130
    for (dark in listOf(true, false)) {
      val out = Ambient.paint(Ambient.softened(points, dark), dark, wide, high)
      fun line(y: Int, channel: Int) = (0 until wide).map { out[y * wide + it] shr channel and 255 }.average()
      for (channel in listOf(16, 8, 0)) {
        for (y in 1 until high) assertTrue("$dark $y: ${line(y - 1, channel)} ${line(y, channel)}", abs(line(y, channel) - line(y - 1, channel)) < 3.5)
        assertTrue("$dark: ${line(high - 1, channel)}", if (dark) line(high - 1, channel) < 2 else line(high - 1, channel) in 242.0..248.0)
      }
    }
  }

  /** Whatever two colours stand side by side in a picture, the light goes from one to the other without an edge: what an eye finds is where it suddenly goes faster. */
  @Test
  fun theLightHasNoStripes() {
    val pairs = listOf(0x48FF78 to 0xB0008C, 0xFF3000 to 0x00D0FF, 0x4050FF to 0xFFB020, 0x30FF60 to 0xF04020, 0xFFFFFF to 0x202020)
    val wide = 200
    for ((left, right) in pairs) for (dark in listOf(true, false)) {
      val points = IntArray(Ambient.WIDE * Ambient.HIGH) { n -> (255 shl 24) or if (n % Ambient.WIDE < 10) left else right }
      val out = Ambient.paint(Ambient.softened(points, dark), dark, wide, 400)
      for (channel in listOf(16, 8, 0)) {
        // The mean of many lines, so that the noise in it doesn't count
        val line = (0 until wide).map { x -> (0 until 60).map { out[it * wide + x] shr channel and 255 }.average() }
        val turns = (12 until wide - 12).maxOf { abs(line[it - 12] - 2 * line[it] + line[it + 12]) }
        assertTrue("${left.toString(16)} ${right.toString(16)} $dark $channel: $turns", turns < 4)
      }
    }
  }
}
