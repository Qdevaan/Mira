package com.mira.player.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font as PhoneFont
import android.graphics.fonts.FontFamily as PhoneFontFamily
import android.graphics.fonts.FontStyle as PhoneFontStyle
import android.os.Build
import androidx.annotation.FontRes
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring as springOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.mira.player.R
import com.mira.player.data.Letters
import com.mira.player.data.Look
import com.mira.player.data.Tint
import java.nio.ByteBuffer
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin


/*
 * Everything the screens are made of. No screen has a number, a colour or a corner of its own: TokensTest sees to that.
 */

/** All distances. There are no others. */
object Space {
  val xs = 4.dp
  val s = 8.dp
  val m = 12.dp
  val l = 16.dp
  val xl = 24.dp
  val xxl = 32.dp
}

/** By what a thing is for. The larger a thing, the rounder it is. */
object Corner {
  val mark = 8.dp
  val small = 12.dp
  val art = 16.dp
  val control = 24.dp
  val sheet = 32.dp
}

object Radius {
  /** Small marks on a picture. */
  val mark = RoundedCornerShape(Corner.mark)

  /** Small pictures in a row, and sliders. */
  val small = RoundedCornerShape(Corner.small)

  /** Pictures of videos. */
  val art = RoundedCornerShape(Corner.art)

  /** Groups of rows, and all else that lies on the page. */
  val control = RoundedCornerShape(Corner.control)

  /** What comes from below. It goes down to the edge, so only its upper corners can be seen. */
  val sheet = RoundedCornerShape(topStart = Corner.sheet, topEnd = Corner.sheet)

  /** What floats beside a video. */
  val panel = RoundedCornerShape(Corner.sheet)

  /** The large picture of a light page: it hangs from the upper edge. */
  val hero = RoundedCornerShape(bottomStart = Corner.sheet, bottomEnd = Corner.sheet)

  /** Buttons, tracks, and whatever glides in them. */
  val play = CircleShape
}

/** How large things are. */
object Size {
  /** The least that a finger hits for sure. */
  val touch = 48.dp

  /** Buttons with words, and the round ones beside them. */
  val button = 52.dp
  val icon = 24.dp
  val iconSmall = 20.dp

  /** In the middle of a video, and where there is nothing to show yet. */
  val iconLarge = 32.dp
  val iconPlay = 36.dp
  val iconHuge = 48.dp

  /** In a button, beside its words. */
  val inButton = 18.dp

  /** How far a video has gone: on a picture, and on a page. */
  val progress = 4.dp
  val glance = 44.dp
  val reach = 92.dp

  /** The line of the player: lying, upright, and while a finger holds it. */
  val line = 6.dp
  val lineUp = 8.dp
  val lineHeld = 14.dp
  val cut = 3.dp
  val hair = 1.dp

  /** Around what the arrow keys or the Tab key of a keyboard have reached. */
  val ring = 2.dp

  val switchWidth = 52.dp
  val switchHeight = 32.dp
  val knob = 26.dp

  /** A few answers side by side, or a way from little to much. */
  val track = 40.dp

  /** The line that blinks where one writes. What stands there before one does begins behind it. */
  val caret = 2.dp

  /** What one holds on that way: a fine line. */
  val hold = 3.dp
  val holdHigh = 14.dp

  /** A row, and one that says more below its name. */
  val row = 52.dp
  val rowTall = 64.dp

  /** To pull a page down with. */
  val grip = 36.dp

  /** The pieces of glass at the bottom. */
  val dock = 64.dp
  val dockWide = 520.dp

  /** So much of the first page shows between its large picture and them: what one was watching, down to the names. On a light page the words stand below the picture too. */
  val first = 324.dp
  val firstBelow = 400.dp

  /** How high the ground rises behind them. */
  val fade = 136.dp
  val clock = 56.dp

  /** Lower than this, a screen lies. */
  val low = 480.dp

  /** The buttons of a video: in the middle of it, and below it. */
  val orb = 64.dp
  val orbLarge = 88.dp
  val playUp = 84.dp
  val skip = 40.dp

  /** Around the middle one, while one waits for the video. */
  val playRing = 104.dp

  /** So much room the player needs below its picture, when the phone stands. */
  val under = 336.dp

  /** How far a button follows the finger. */
  val pull = 6.dp

  /** A menu is as wide as its words, but not more than this. */
  val menu = 264.dp

  /** Between pictures of a wall. */
  val seam = 2.dp

  /** A picture in a row, 16 by 9, a smaller one, and the one of what plays. */
  val thumb = 128.dp
  val thumbSmall = 112.dp
  val mini = 48.dp

  /** An episode, and something that was downloaded. */
  val episode = 144.dp
  val square = 56.dp

  /** On a shelf. */
  val card = 240.dp

  /** The least width of a picture in a wall of them, and of a poster. */
  val cell = 168.dp
  val poster = 104.dp
  val still = 116.dp

  /** Above the finger, while it looks for a place. */
  val preview = 240.dp

  /** The least width of a row, so that there are two next to each other where there is room. */
  val column = 340.dp

  /** From here on a screen is wide. */
  val wide = 600.dp
  val panel = 348.dp
  val sheet = 560.dp

  /** From here on the buttons of a video have their names beside them. */
  val words = 720.dp

  /** Longer lines are hard to read. */
  val reading = 480.dp

  /** The time at the ends of a line. */
  val time = 48.dp
  val level = 148.dp

  /** Along the edges of a video a swipe belongs to Android. */
  val edge = 28.dp

  /** How far a download has come. */
  val circle = 40.dp
  val circleLine = 3.dp
  val curve = 72.dp
  val band = 12.dp

  /** A tint one can choose, and the mark on a picture that is chosen. */
  val tint = 32.dp
  val tick = 26.dp
  val dot = 6.dp

  /** A tile with an icon and a word. */
  val tile = 72.dp

  /** A code that another phone reads with its camera. */
  val code = 220.dp

  /** Where there is less room, such as beside a video. */
  val codeSmall = 144.dp

  /** The picture on which one sets the gestures. */
  val sketch = 184.dp
}

/** In ms. */
object Motion {
  const val QUICK = 150
  const val NORMAL = 220
  const val SLOW = 300

  /** The light of a page turns into that of the next film. */
  const val GLIDE = 500

  /** So long a finger has to rest on what can't be undone. */
  const val HOLD = 900

  /** How far something gives way under a finger. */
  const val GIVES = 0.035f

  /** For what a finger let go of: it lands with the smallest of swings. */
  fun <T> spring(): SpringSpec<T> = springOf(dampingRatio = 0.82f, stiffness = 380f)

  /** For everything else. It slows down and is there. */
  fun <T> settle(): SpringSpec<T> = springOf(dampingRatio = 1f, stiffness = 420f)

  /** A whole page. */
  fun <T> page(): SpringSpec<T> = springOf(dampingRatio = 1f, stiffness = 340f)

  /** What gives way under a finger does so at once. */
  fun <T> firm(): SpringSpec<T> = springOf(dampingRatio = 1f, stiffness = 1600f)

  /** And comes back softly. */
  fun <T> loose(): SpringSpec<T> = springOf(dampingRatio = 0.7f, stiffness = 420f)
}

private val MEDIUM = FontWeight(540)
private val STRONG = FontWeight(680)

/** Inter is drawn for each size anew: open for small letters, and close for large ones. */
private fun inter(cut: Float) = FontFamily(listOf(MEDIUM, STRONG).map { InterCut(cut, it) })

/**
 * Inter has neither Arabic letters nor those of Hindi. The phone adds them from fonts of its own, but strong ones for strong words only when it
 * is told how strong those are. Compose doesn't say that, so the letters are put together here.
 */
@OptIn(ExperimentalTextApi::class)
private class InterCut(val size: Float, override val weight: FontWeight) :
  AndroidFont(FontLoadingStrategy.Blocking, Letterer, FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.Setting("opsz", size))) {
  override val style get() = FontStyle.Normal
}

private object Letterer : AndroidFont.TypefaceLoader {
  /** The file, once for all cuts of it. */
  private var file: ByteBuffer? = null

  @Synchronized
  private fun file(context: Context): ByteBuffer = file ?: context.resources.openRawResource(R.font.inter).use { it.readBytes() }.let { all ->
    ByteBuffer.allocateDirect(all.size).apply {
      put(all)
      rewind()
    }
  }.also { file = it }

  override fun loadBlocking(context: Context, font: AndroidFont): Typeface {
    val cut = font as InterCut
    // One can tell the phone to make all letters bolder
    val more = if (Build.VERSION.SDK_INT >= 31) context.resources.configuration.fontWeightAdjustment.takeIf { it != Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED } ?: 0 else 0
    val weight = (cut.weight.weight + more).coerceIn(1, 1000)
    val axes = "'wght' $weight, 'opsz' ${cut.size}"
    if (Build.VERSION.SDK_INT < 29) return Paint().apply {
      typeface = ResourcesCompat.getFont(context, R.font.inter)
      fontVariationSettings = axes
    }.typeface
    val inter = PhoneFont.Builder(file(context)).setFontVariationSettings(axes).setWeight(weight).build()
    return Typeface.CustomFallbackBuilder(PhoneFontFamily.Builder(inter).build()).setStyle(PhoneFontStyle(weight, PhoneFontStyle.FONT_SLANT_UPRIGHT)).build()
  }

  override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface = loadBlocking(context, font)
}

private val Small = inter(14f)
private val Large = inter(32f)

/** One font, five sizes, two weights. All digits are equally wide, so that no timer moves while it runs. */
object Type {
  private fun style(size: Int, line: Int, weight: FontWeight = MEDIUM, close: Double = 0.0, family: FontFamily = Small) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = close.em, fontFeatureSettings = "tnum")

  val display = style(32, 40, STRONG, -0.026, Large)
  val title = style(20, 24, STRONG, -0.018, Large)
  val body = style(16, 20, close = -0.012)
  val label = style(14, 18, close = -0.007)
  val caption = style(12, 16)

  val all = listOf(display, title, body, label, caption)

  /** Reads the letters beforehand, so that the first page needn't wait for them. */
  suspend fun ready(context: Context) = createFontFamilyResolver(context).let { all ->
    all.preload(Small)
    all.preload(Large)
  }
}

/** For codes and addresses, which somebody may copy by hand: its zero has a stroke through it, so that it is no O. */
val TextStyle.code: TextStyle get() = copy(letterSpacing = 0.em, fontFeatureSettings = "tnum, zero")

/** So much smaller, and a hair more, since letters don't shrink evenly. */
fun TextStyle.smaller(part: Float): TextStyle = copy(fontSize = fontSize * (part * 0.97f))

/** For the few words that stand side by side, and would be cut off if they grew without an end. */
@Composable
fun TextStyle.atMost(scale: Float): TextStyle {
  val now = LocalDensity.current.fontScale
  return if (now <= scale) this else copy(fontSize = fontSize * (scale / now), lineHeight = lineHeight * (scale / now))
}

/** For samples of letters whose size one sets. */
fun TextStyle.times(scale: Float): TextStyle = copy(fontSize = fontSize * scale, lineHeight = lineHeight * scale)

val TextStyle.strong: TextStyle get() = copy(fontWeight = STRONG)

/** As the letters of the subtitles are, for a sample of them. */
fun TextStyle.like(letters: Letters): TextStyle = copy(
  fontFamily = when (letters) {
    Letters.PLAIN -> fontFamily
    Letters.SERIF -> FontFamily.Serif
    Letters.TYPEWRITER -> FontFamily.Monospace
    Letters.HANDWRITING -> FontFamily.Cursive
  },
)

/** Right on a video, which may be as light as the letters are. */
val TextStyle.onVideo: TextStyle get() = copy(shadow = Shadow(BLACK.copy(alpha = 0.7f), Offset(0f, 2f), 18f))

/** Lines of about the same length, so that no word is left alone on the last one. */
val TextStyle.even: TextStyle get() = copy(lineBreak = LineBreak.Heading)

/**
 * The hands in which the names of films stand on the posters that Mira makes. The one place with other letters than the app's own, since a
 * poster belongs to its film. [size] is in parts of the poster's width, [high] whether the name stands at the top.
 */
enum class Hand(@FontRes font: Int, val size: Float, private val line: Float, private val wide: Double, val capitals: Boolean, val high: Boolean) {
  UNICA(R.font.poster_unica, 0.175f, 1.05f, 0.1, true, false),
  PLAYFAIR(R.font.poster_playfair, 0.16f, 1.06f, -0.01, false, false),
  ANTONIO(R.font.poster_antonio, 0.225f, 1.02f, 0.02, true, false),
  CINZEL(R.font.poster_cinzel, 0.135f, 1.2f, 0.06, true, true),
  CORMORANT(R.font.poster_cormorant, 0.185f, 1f, 0.0, false, true),
  BIG(R.font.poster_big, 0.2f, 1.04f, 0.09, true, true),
  BEBAS(R.font.poster_bebas, 0.225f, 0.98f, 0.06, true, false),
  SERIF(R.font.poster_serif, 0.16f, 1.1f, 0.0, false, false),
  ANTON(R.font.poster_anton, 0.155f, 1.1f, 0.03, true, false);

  private val family = FontFamily(Font(font, FontWeight.Normal))

  /** For a poster that is [width] wide. It doesn't grow with the letters of the phone: it is a picture. */
  fun style(width: Dp, fontScale: Float, part: Float = 1f): TextStyle {
    val large = (width.value * size * part / fontScale).sp
    return TextStyle(Over.text, large, FontWeight.Normal, FontStyle.Normal, fontFamily = family, letterSpacing = wide.em, lineHeight = large * line, textAlign = TextAlign.Center, lineBreak = LineBreak.Heading)
  }
}

/** The one vivid colour of the app, in the four ways it is used. */
@Immutable
data class Accent(
  /** How far a video has gone, and the sign at what is chosen. */
  val ink: Color,
  /** What stands on it. */
  val on: Color,
  /** For larger places, such as a switch that is on. */
  val fill: Color,
  /** For words. On a light page a colour that can be read would be a dull one, so they stay dark there. */
  val word: Color,
  /** What slides over a [fill]. */
  val knob: Color = WHITE,
)

/**
 * The colours of a page. What lies on it lets the light of the page through, so most of them are white or black with little strength.
 * The accent changes with the film one looks at. Who reads it is drawn anew then, and nothing else.
 */
@Stable
class Palette(
  val dark: Boolean,
  val background: Color,
  /** What lies on the page: groups of rows. */
  val raised: Color,
  /** What lies on that: fields, tracks, places where pictures come. */
  val high: Color,
  /** Between rows, and around what lies on the page. */
  val hair: Color,
  /** Behind the one that is chosen among a few. */
  val lens: Color,
  val text: Color,
  val muted: Color,
  /** Only for signs that say little, such as an arrow at the end of a row. */
  val faint: Color,
  /** The one large button of a page. */
  val pill: Color,
  val onPill: Color,
  /** The part of a line that is still to come. */
  val track: Color,
  val error: Color,
  /** Of a pane, its upper and lower rim, its sides, and what it throws on the page. */
  val glass: Color,
  val bright: Color,
  val dim: Color,
  val drop: Color,
  /** What comes from below. */
  val sheet: Color,
  private val accents: State<Accent>,
) {
  val accent: Color get() = accents.value.ink
  val onAccent: Color get() = accents.value.on
  val fill: Color get() = accents.value.fill
  val knob: Color get() = accents.value.knob
  val word: Color get() = accents.value.word
}

private val WHITE = Color(0xFFFFFFFF)
private val BLACK = Color(0xFF000000)
private val COOL = Color(0xFFEBEBF5)
private val INK = Color(0xFF0B0B0D)
private val DEEP = Color(0xFF141420)
private val PAGE = Color(0xFFF4F4F6)

private fun Color.at(alpha: Float) = copy(alpha = alpha)

private fun darkOf(accents: State<Accent>) = Palette(
  dark = true, background = BLACK, raised = WHITE.at(0.08f), high = WHITE.at(0.11f), hair = WHITE.at(0.1f), lens = WHITE.at(0.17f),
  text = WHITE, muted = COOL.at(0.74f), faint = COOL.at(0.4f), pill = WHITE, onPill = BLACK, track = WHITE.at(0.26f), error = Color(0xFFFF8A82),
  glass = Color(0xFF1A1A1E).at(0.56f), bright = WHITE.at(0.34f), dim = WHITE.at(0.08f), drop = BLACK.at(0.4f), sheet = Color(0xFF18181B), accents,
)

private fun lightOf(accents: State<Accent>) = Palette(
  dark = false, background = PAGE, raised = WHITE.at(0.82f), high = DEEP.at(0.07f), hair = DEEP.at(0.07f), lens = WHITE,
  text = INK, muted = Color(0xFF181820).at(0.7f), faint = Color(0xFF181820).at(0.42f), pill = INK, onPill = WHITE, track = DEEP.at(0.16f), error = Color(0xFFB02018),
  glass = WHITE.at(0.62f), bright = WHITE, dim = WHITE.at(0.5f), drop = Color(0xFF1E1E32).at(0.16f), sheet = Color(0xFFFCFCFD), accents,
)

/** Which colour a film has, in degrees, and whether it has one at all. */
@Immutable
data class Tones(val hue: Float, val vivid: Boolean) {
  companion object {
    /** Of a film in black and white, and while there is no film. */
    val NONE = Tones(0f, false)
  }
}

private fun straight(part: Double) = if (part <= 0.0031308) part * 12.92 else 1.055 * part.pow(1 / 2.4) - 0.055

/** Lightness, how much colour, and which. Equally light means equally easy to read, whatever the hue. Too much colour for a screen is taken back. */
internal fun oklch(light: Float, much: Float, hue: Float): Color {
  fun rgb(chroma: Double): DoubleArray {
    val turn = Math.toRadians(hue.toDouble())
    val a = chroma * cos(turn)
    val b = chroma * sin(turn)
    val l = (light + 0.3963377774 * a + 0.2158037573 * b).pow(3)
    val m = (light - 0.1055613458 * a - 0.0638541728 * b).pow(3)
    val s = (light - 0.0894841775 * a - 1.2914855480 * b).pow(3)
    return doubleArrayOf(
      straight(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s), straight(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s), straight(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s),
    )
  }
  if (much == 0f) return straight(light.toDouble().pow(3)).toFloat().coerceIn(0f, 1f).let { Color(it, it, it) }
  var fits = 0.0
  var most = much.toDouble()
  if (rgb(most).any { it < -0.0005 || it > 1.0005 }) {
    repeat(12) {
      val half = (fits + most) / 2
      if (rgb(half).any { it < -0.0005 || it > 1.0005 }) most = half else fits = half
    }
  } else {
    fits = most
  }
  val (r, g, b) = rgb(fits).map { it.toFloat().coerceIn(0f, 1f) }
  return Color(r, g, b)
}

/** Lightness, how much colour, and which. */
internal fun lchOf(red: Float, green: Float, blue: Float): FloatArray {
  fun line(v: Float) = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
  val r = line(red)
  val g = line(green)
  val b = line(blue)
  val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
  val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
  val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
  val x = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
  val y = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
  return floatArrayOf((0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s).toFloat(), hypot(x, y).toFloat(), ((Math.toDegrees(atan2(y, x)) + 360) % 360).toFloat())
}

/** Which hue a colour has, in degrees. */
internal fun hueOf(colour: Color): Float = lchOf(colour.red, colour.green, colour.blue)[2]

/** Which hue a chosen tint has, or null for those that have none of their own. */
internal fun hueOf(tint: Tint): Float? = when (tint) {
  Tint.FILM, Tint.PLAIN, Tint.PHONE -> null
  Tint.PINK -> 355f
  Tint.RED -> 25f
  Tint.ORANGE -> 52f
  Tint.YELLOW -> 82f
  Tint.LIME -> 122f
  Tint.GREEN -> 150f
  Tint.TEAL -> 185f
  Tint.BLUE -> 250f
  Tint.PURPLE -> 300f
}

private val PLAIN_DARK = Accent(WHITE, BLACK, WHITE, WHITE, INK)
private val PLAIN_LIGHT = Accent(INK, WHITE, Color(0xFF3A3A40), INK)

/** Around these, a colour that is as dark as the others would be a brown. */
private fun warm(hue: Float) = hue > 30f && hue < 125f

private fun accentOf(hue: Float, dark: Boolean): Accent = if (dark) {
  // Red and blue are strongest when they are a little darker
  val light = if (hue < 40f || hue > 230f) 0.79f else 0.84f
  val ink = oklch(light, 0.15f, hue)
  Accent(ink, BLACK, oklch(0.68f, 0.16f, hue), ink)
} else {
  val ink = oklch(if (warm(hue)) 0.595f else 0.55f, 0.18f, hue)
  Accent(ink, WHITE, oklch(if (warm(hue)) 0.69f else 0.62f, 0.18f, hue), INK)
}

/** [phone] is the colour the phone goes by, light and dark, if it has one. [film] is what the picture of a video brings along. */
internal fun accentOf(tint: Tint, dark: Boolean, phone: Pair<Color, Color>? = null, film: Tones = Tones.NONE): Accent {
  val plain = if (dark) PLAIN_DARK else PLAIN_LIGHT
  return when (tint) {
    Tint.FILM -> if (film.vivid) accentOf(film.hue, dark) else plain
    Tint.PHONE -> phone?.let { if (dark) it.first else it.second }?.let { Accent(it, if (dark) BLACK else WHITE, accentOf(hueOf(it), dark).fill, if (dark) it else INK) } ?: plain
    else -> hueOf(tint)?.let { accentOf(it, dark) } ?: plain
  }
}

/** Halfway from one to the other, and everywhere between. */
internal fun between(from: Accent, to: Accent, part: Float) = Accent(lerp(from.ink, to.ink, part), if (part < 0.5f) from.on else to.on, lerp(from.fill, to.fill, part), lerp(from.word, to.word, part), lerp(from.knob, to.knob, part))

fun isDark(look: Look, phoneIsDark: Boolean): Boolean = when (look) {
  Look.DARK, Look.BLACK -> true
  Look.LIGHT -> false
  Look.PHONE -> phoneIsDark
}

internal fun paletteOf(dark: Boolean, accents: State<Accent>): Palette = if (dark) darkOf(accents) else lightOf(accents)

fun paletteOf(look: Look, tint: Tint, phoneIsDark: Boolean, phone: Pair<Color, Color>? = null, film: Tones = Tones.NONE): Palette =
  isDark(look, phoneIsDark).let { dark -> paletteOf(dark, mutableStateOf(accentOf(tint, dark, phone, film))) }

/** What a thing throws on what lies under it: how far [below] itself, how [soft], and how [much] of [Palette.drop]. */
@Immutable
class Shade(val below: Dp, val soft: Dp, val much: Float)

object Shades {
  /** What lies above the page, such as the bar and a menu. */
  val pane = listOf(Shade(12.dp, 32.dp, 1f))

  /** The large picture of a light page. */
  val hero = listOf(Shade(16.dp, 40.dp, 1.12f))

  /** What lies on a light page: one that shows its edge, and one that lifts it. */
  val card = listOf(Shade(1.dp, 2.dp, 0.31f), Shade(6.dp, 20.dp, 0.31f))

  /** What glides in a track, and the knob of a switch. */
  val lens = listOf(Shade(1.dp, 4.dp, 0.75f))
  val knob = listOf(Shade(2.dp, 6.dp, 1f))

  /** Around a menu there has to be as much room for it. */
  val beside = 32.dp
  val above = 24.dp
  val under = 48.dp
}

/** Lies above the page. */
@Composable
fun Modifier.lifted(shape: Shape): Modifier = throws(Shades.pane, colours.drop, shape)

/** On top of a video, which may be of any brightness. Readable on white and on black. */
object Over {
  val ground = BLACK

  /** Behind a few letters. */
  val bar = ground.copy(alpha = 0.64f)

  /** Over the whole video while its buttons are there. */
  val dim = ground.copy(alpha = 0.4f)

  /** Behind what comes from below. */
  val shade = ground.copy(alpha = 0.6f)

  /** Under the knob of a switch. */
  val knobs = ground.copy(alpha = 0.25f)

  /** Capsules on a video, and the panel beside it. */
  val glass = Color(0xFF14161A).copy(alpha = 0.7f)
  val panel = Color(0xFF121417).copy(alpha = 0.92f)

  /** On a picture of the page, such as the way back. */
  val button = ground.copy(alpha = 0.36f)
  val text = WHITE
  val muted = Color(0xFFE2E2E8)
  val rest = text.copy(alpha = 0.3f)
  val rim = text.copy(alpha = 0.16f)

  /** Where the light falls on the edge of a pane. */
  val edge = text.copy(alpha = 0.36f)

  /** Where a finger is. In between, so that it can be seen on a light button as well as on a dark page. */
  val touched = Color(0xFF808080)

  /** Of the timeline, as far as it is already here. */
  val loaded = text.copy(alpha = 0.5f)
}

/** One colour that turns into another, or into nothing. The eye must not find a line where it ends, so none of them is straight. */
object Fade {
  /** Under the words on a picture. */
  val foot = Brush.verticalGradient(0f to Color.Transparent, 0.42f to BLACK.copy(alpha = 0.34f), 1f to BLACK.copy(alpha = 0.72f))

  /** Under the clock, where a picture lies below it. */
  val clock = Brush.verticalGradient(0f to BLACK.copy(alpha = 0.4f), 0.5f to BLACK.copy(alpha = 0.14f), 1f to Color.Transparent)

  /** What is left of a picture that melts into its page. */
  val melts = Brush.verticalGradient(0.54f to BLACK, 0.66f to BLACK.copy(alpha = 0.9f), 0.79f to BLACK.copy(alpha = 0.55f), 0.91f to BLACK.copy(alpha = 0.17f), 1f to Color.Transparent)

  /** What is left of the page where a list goes away under its title. */
  val leaves = Brush.verticalGradient(0f to BLACK, 0.3f to BLACK.copy(alpha = 0.86f), 0.7f to BLACK.copy(alpha = 0.3f), 1f to Color.Transparent)

  /** The same the other way round. */
  val comes = Brush.verticalGradient(0f to Color.Transparent, 0.3f to BLACK.copy(alpha = 0.3f), 0.7f to BLACK.copy(alpha = 0.86f), 1f to BLACK)

  /** Over a whole video: dark where the buttons are, and clear in the middle. */
  val video = Brush.verticalGradient(0f to BLACK.copy(alpha = 0.52f), 0.3f to BLACK.copy(alpha = 0.16f), 0.52f to BLACK.copy(alpha = 0.2f), 0.7f to BLACK.copy(alpha = 0.46f), 1f to BLACK.copy(alpha = 0.76f))

  /** On posters: below the name at the bottom, or at the top. */
  val low = Brush.verticalGradient(0.36f to Color.Transparent, 0.62f to BLACK.copy(alpha = 0.34f), 1f to BLACK.copy(alpha = 0.82f))
  val high = Brush.verticalGradient(0f to BLACK.copy(alpha = 0.7f), 0.34f to BLACK.copy(alpha = 0.22f), 0.5f to Color.Transparent, 0.74f to Color.Transparent, 1f to BLACK.copy(alpha = 0.42f))

  /** Under the speed of a download. */
  fun below(ink: Color) = Brush.verticalGradient(listOf(ink.copy(alpha = 0.42f), ink.copy(alpha = 0.03f)))

  /** For a line that comes from the left: it isn't cut off there, but comes out of nothing. It leaves what is right of [wide]. */
  fun begins(wide: Float) = Brush.horizontalGradient(0f to BLACK.copy(alpha = 0f), 1f to BLACK, startX = 0f, endX = wide)

  /** For a line around an upper edge: where the corners end, [high] below it, it is gone. */
  fun ends(ink: Color, high: Float) = Brush.verticalGradient(0f to ink, 0.4f to ink, 1f to ink.copy(alpha = 0f), startY = 0f, endY = high)

  /** From the page up into nothing, behind what floats at the bottom. */
  fun rises(ground: Color, from: Float, to: Float) =
    Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.24f to ground.copy(alpha = 0.3f), 0.5f to ground.copy(alpha = 0.78f), 0.74f to ground, 1f to ground, startY = from, endY = to)

  /** Around a pane: bright where the light falls on its edge, above at the left and below at the right. */
  fun rim(palette: Palette, size: Area): Brush = rim(palette.bright, palette.dim, size)

  fun rim(bright: Color, dim: Color, size: Area): Brush {
    val lean = size.height * 0.27f
    return Brush.linearGradient(0f to bright, 0.32f to dim, 0.68f to dim, 1f to bright, start = Offset(size.width / 2 - lean / 2, 0f), end = Offset(size.width / 2 + lean / 2, size.height))
  }

  /** All hues around a circle, for the tint that comes from the film. */
  val wheel = Brush.sweepGradient(listOf(25f, 80f, 145f, 195f, 255f, 310f, 385f).map { oklch(0.8f, 0.13f, it) })
}

/** A [brush] over a strip that is [high], from [top] on. Otherwise Compose lets its colours run over everything, however small the strip is. */
internal fun DrawScope.strip(brush: Brush, top: Float, high: Float, round: CornerRadius = CornerRadius.Zero, blend: BlendMode = BlendMode.SrcOver) = inset(0f, top, 0f, size.height - top - high) {
  if (round == CornerRadius.Zero) drawRect(brush, blendMode = blend) else drawRoundRect(brush, cornerRadius = round, blendMode = blend)
}
