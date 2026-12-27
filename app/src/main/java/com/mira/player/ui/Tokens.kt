package com.mira.player.ui

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring as springOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mira.player.R
import com.mira.player.data.Look
import com.mira.player.data.Tint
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
object Radius {
  /** Pictures of videos. */
  val art = RoundedCornerShape(20.dp)

  /** Small pictures in a row, and the coloured places of signs. */
  val small = RoundedCornerShape(14.dp)

  /** Groups of rows, folders, and all else that lies on the page. */
  val control = RoundedCornerShape(28.dp)

  /** What comes from below, and the piece at the bottom of the screen. */
  val sheet = RoundedCornerShape(36.dp)

  /** The large picture of the first page: it hangs from the upper edge. */
  val hero = RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp)

  /** Signs of other apps. */
  val door = RoundedCornerShape(19.dp)

  /** Buttons, tracks, and whatever glides in them. */
  val play = CircleShape

  /** Small marks on a picture. */
  val mark = RoundedCornerShape(8.dp)

  /** The play button turns from round into this while a video runs. */
  fun running(part: Float) = RoundedCornerShape(percent = (50 - 16 * part).toInt())

  /** A quick button that is on. */
  fun pressed(part: Float) = RoundedCornerShape(percent = (50 - 15 * part).toInt())
}

/** How large things are. */
object Size {
  /** The least that a finger hits for sure. */
  val touch = 48.dp
  val play = 64.dp

  /** Buttons with words. */
  val button = 56.dp
  val icon = 24.dp
  val iconSmall = 16.dp
  val iconLarge = 32.dp

  /** How far a video has gone. */
  val progress = 5.dp

  /** The line of the player, and while a finger holds it. */
  val line = 8.dp
  val progressHeld = 20.dp
  val hair = 1.dp

  /** Around what the arrow keys or the Tab key of a keyboard have reached. */
  val ring = 2.dp

  val switchWidth = 54.dp
  val switchHeight = 32.dp
  val knob = 24.dp

  /** A slider is as high as a finger is wide, and its end is marked by a bar. */
  val slide = 44.dp
  val bar = 6.dp
  val barHigh = 22.dp

  /** The coloured place of a sign, at the beginning of a row. */
  val sign = 42.dp

  /** A row with one. */
  val row = 68.dp

  /** Of another app, and the quick buttons of the player. */
  val door = 60.dp
  val quick = 56.dp
  val dot = 8.dp
  val dotNow = 28.dp

  /** To pull a page down with. */
  val grip = 40.dp

  /** The sign on a folder. */
  val emblem = 60.dp

  /** Where it came from, on a picture. */
  val from = 24.dp

  /** The tabs at the bottom, and the track of a few answers side by side. */
  val track = 52.dp

  /** A place in the piece at the bottom, upright and lying. */
  val place = 58.dp
  val dock = 560.dp
  val dockLow = 880.dp
  val low = 480.dp

  /** The large play button in the middle of a video. */
  val playLarge = 88.dp

  /** Around it, while one waits for the video. */
  val playRing = 112.dp

  /** How far a button follows the finger. */
  val pull = 8.dp

  /** A menu is as wide as its words, but not more than this. */
  val menu = 260.dp

  /** Between pictures of a wall. */
  val seam = 4.dp

  /** Pictures of videos, 16 by 9, and posters, 2 by 3. */
  val thumb = 128.dp
  val thumbSmall = 88.dp
  val card = 200.dp
  val poster = 128.dp
  val preview = 120.dp

  /** Above the page, a picture is at least so high. */
  val hero = 280.dp
  val previewTall = 168.dp

  /** The least width of a row, so that there are two next to each other where there is room. */
  val column = 340.dp

  /** From here on a screen is wide. */
  val wide = 600.dp
  val panel = 400.dp
  val sheet = 520.dp

  /** What the upright player needs below its picture. */
  val deck = 400.dp

  /** From here on the buttons of a video have their names beside them. */
  val words = 720.dp

  /** Longer lines are hard to read. */
  val reading = 480.dp

  /** The time at the left of a line, and at the ends of the timeline. */
  val time = 48.dp
  val level = 160.dp

  /** Along the edges of a video a swipe belongs to Android. */
  val edge = 28.dp

  /** In a row of episodes. */
  val episode = 168.dp

  /** So wide should two pictures side by side be at least, for a row of a mosaic. */
  val mosaic = 132.dp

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
  const val NORMAL = 200
  const val SLOW = 300

  /** The whole app takes on another colour. */
  const val GLIDE = 450

  /** So long a finger has to rest on what can't be undone. */
  const val HOLD = 900

  /** Lands with a small swing, as things do that have a weight. */
  fun <T> spring(): SpringSpec<T> = springOf(dampingRatio = 0.72f, stiffness = 420f)

  /** Without the swing: for what must not go beyond its place. */
  fun <T> settle(): SpringSpec<T> = springOf(dampingRatio = 1f, stiffness = 480f)

  /** For what is let go of. */
  fun <T> loose(): SpringSpec<T> = springOf(dampingRatio = 0.5f, stiffness = 260f)
}

@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: FontWeight) = Font(R.font.figtree, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val Figtree = FontFamily(figtree(FontWeight.Medium), figtree(FontWeight.Bold))

/** Only for codes: its zero has a stroke through it, so that it is no O. */
private val Archivo = FontFamily(Font(R.font.archivo_regular, FontWeight.Medium))

/** One font, five sizes, two weights. All digits are equally wide, so that no timer moves while it runs. */
object Type {
  private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Medium, close: Double = 0.0) =
    TextStyle(fontFamily = Figtree, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = close.em, fontFeatureSettings = "tnum")

  val display = style(32, 36, FontWeight.Bold, -0.025)
  val title = style(20, 25, FontWeight.Bold, -0.01)
  val body = style(16, 22)
  val label = style(14, 19)
  val caption = style(13, 17)

  val all = listOf(display, title, body, label, caption)
}

/** For codes and addresses, which somebody may copy by hand. */
val TextStyle.code: TextStyle get() = copy(fontFamily = Archivo, letterSpacing = 0.em, fontFeatureSettings = "tnum, zero")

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

val TextStyle.strong: TextStyle get() = copy(fontWeight = FontWeight.Bold)

@Immutable
data class Palette(
  val dark: Boolean,
  val background: Color,
  /** What lies on it: groups of rows. */
  val raised: Color,
  /** What lies on that: fields, tracks, the piece at the bottom, places where pictures come. */
  val high: Color,
  val text: Color,
  val muted: Color,
  /** Only for the play button, for how far a video has gone, and for what is chosen or playing. */
  val accent: Color,
  val onAccent: Color,
  val error: Color,
  /** What is above others darkens them in their own colour. */
  val shade: Color,
)

/** Two hues, each with how much of it there is: the one of the ground, and the one of what one can press. A film brings its own. */
@Immutable
data class Tones(val ground: Float, val much: Float, val accent: Float, val strong: Float) {
  companion object {
    /** While there is no film to take them from. */
    val OWN = Tones(335f, 0.078f, 178f, 0.14f)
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

private fun tonesOf(tint: Tint, film: Tones): Tones = when (tint) {
  Tint.FILM -> film
  Tint.PLAIN -> Tones(0f, 0f, 0f, 0f)
  Tint.PINK -> Tones(350f, 0.06f, 355f, 0.14f)
  Tint.RED -> Tones(20f, 0.055f, 25f, 0.14f)
  Tint.ORANGE -> Tones(45f, 0.05f, 55f, 0.14f)
  Tint.YELLOW -> Tones(80f, 0.04f, 95f, 0.15f)
  Tint.LIME -> Tones(125f, 0.045f, 122f, 0.16f)
  Tint.GREEN -> Tones(155f, 0.05f, 150f, 0.14f)
  Tint.TEAL -> Tones(200f, 0.05f, 190f, 0.12f)
  Tint.BLUE -> Tones(255f, 0.07f, 245f, 0.12f)
  Tint.PURPLE -> Tones(295f, 0.08f, 300f, 0.14f)
  Tint.PHONE -> film
}

/** [phone] is the colour the phone goes by, light and dark, if it has one. [film] is what the picture of a video brings along. */
fun paletteOf(look: Look, tint: Tint, phoneIsDark: Boolean, phone: Pair<Color, Color>? = null, film: Tones = Tones.OWN): Palette {
  val dark = when (look) {
    Look.DARK, Look.BLACK -> true
    Look.LIGHT -> false
    Look.PHONE -> phoneIsDark
  }
  val wanted = if (tint == Tint.PHONE && phone == null) Tint.PLAIN else tint
  val own = phone?.takeIf { wanted == Tint.PHONE }?.let { if (dark) it.first else it.second }
  val (ground, much, hue, strong) = if (own != null) hueOf(own).let { Tones(it, 0.045f, it, 0.12f) } else tonesOf(wanted, film)
  // Letters and shades only take a breath of it
  val part = (much / 0.06f).coerceAtMost(1f)
  val palette = if (dark) {
    Palette(
      dark = true, background = oklch(0.23f, much, ground), raised = oklch(0.3f, much, ground), high = oklch(0.385f, much, ground), text = oklch(0.985f, 0.008f * part, ground),
      muted = oklch(0.83f, 0.035f * part, ground), accent = oklch(if (strong == 0f) 0.985f else 0.84f, strong, hue), onAccent = oklch(0.22f, if (strong == 0f) 0f else 0.05f, hue),
      error = oklch(0.8f, 0.13f, 22f), shade = oklch(0.1f, much / 2, ground),
    )
  } else {
    Palette(
      dark = false, background = oklch(0.925f, much * 0.75f, ground), raised = oklch(0.985f, much * 0.2f, ground), high = oklch(0.885f, much, ground), text = oklch(0.22f, 0.05f * part, ground),
      muted = oklch(0.4f, 0.05f * part, ground), accent = oklch(if (strong == 0f) 0.22f else 0.46f, strong * 1.07f, hue), onAccent = oklch(1f, 0f, 0f),
      error = oklch(0.45f, 0.17f, 27f), shade = oklch(0.45f, much, ground),
    )
  }
  return palette.copy(
    background = if (look == Look.BLACK) Over.ground else palette.background, raised = if (look == Look.BLACK) oklch(0.21f, much * 0.7f, ground) else palette.raised,
    high = if (look == Look.BLACK) oklch(0.31f, much * 0.85f, ground) else palette.high, accent = own ?: palette.accent,
  )
}

/** Which hue a colour has, in degrees. */
internal fun hueOf(colour: Color): Float = lchOf(colour.red, colour.green, colour.blue)[2]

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

/** The places of signs. Each part of the app has one, so that one finds it again. */
enum class Hue(light: Float, much: Float, hue: Float) {
  RED(0.6f, 0.19f, 22f), ORANGE(0.66f, 0.16f, 50f), GREEN(0.6f, 0.14f, 152f), TEAL(0.6f, 0.1f, 200f), BLUE(0.58f, 0.17f, 255f), VIOLET(0.56f, 0.19f, 292f), PINK(0.62f, 0.2f, 350f), SLATE(0.5f, 0.03f, 260f);

  val colour: Color = oklch(light, much, hue)

  /** With words on it. */
  val deep: Color = oklch(0.5f, much, hue)

  companion object {
    val ink = Color(0xFFFFFFFF)
  }
}

/** The colours by which one knows the signs of other apps, and the one of the sign itself. */
fun doorOf(name: String): Pair<Color, Color> = when (name) {
  "Instagram" -> Color(0xFFE1306C) to Hue.ink
  "TikTok" -> Color(0xFF000000) to Hue.ink
  "X" -> Hue.ink to Color(0xFF000000)
  "Facebook" -> Color(0xFF0866FF) to Hue.ink
  "Reddit" -> Color(0xFFFF4500) to Hue.ink
  else -> Hue.SLATE.colour to Hue.ink
}

/** Lies above the page, and darkens it in its own colour. */
@Composable
fun Modifier.lifted(shape: Shape): Modifier {
  val shade = colours.shade
  return shadow(16.dp, shape, ambientColor = shade, spotColor = shade)
}

/** On top of a video, which may be of any brightness. Readable on white and on black. */
object Over {
  val ground = Color(0xFF000000)
  val bar = ground.copy(alpha = 0.8f)

  /** Over the whole video while its buttons are there. */
  val dim = ground.copy(alpha = 0.66f)

  /** Behind a page that comes up from below. */
  val shade = ground.copy(alpha = 0.4f)
  val text = Color(0xFFF7F7F7)
  val muted = Color(0xFFDDDDDD)
  val rest = text.copy(alpha = 0.28f)

  /** Where a finger is. In between, so that it can be seen on a light button as well as on a dark page. */
  val touched = Color(0xFF808080)

  /** Of the timeline, as far as it is already here. */
  val loaded = text.copy(alpha = 0.55f)
}
