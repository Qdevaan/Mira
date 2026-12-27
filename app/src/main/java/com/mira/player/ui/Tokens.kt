package com.mira.player.ui

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring as springOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mira.player.R
import com.mira.player.data.Look
import com.mira.player.data.Tint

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

/** By what a thing is for. Rows of a list have none. */
object Radius {
  val art = RoundedCornerShape(12.dp)
  val control = RoundedCornerShape(16.dp)

  /** The play button, and whatever glides: a pill in a track. */
  val play = CircleShape

  /** Rows of a menu inside its corners, and small marks on a picture. */
  val mark = RoundedCornerShape(8.dp)
}

/** How large things are. */
object Size {
  /** The least that a finger hits for sure. */
  val touch = 48.dp
  val play = 64.dp
  val icon = 24.dp
  val iconSmall = 16.dp
  val iconLarge = 32.dp

  /** How far a video has gone. */
  val progress = 4.dp
  val progressHeld = 8.dp
  val hair = 1.dp

  /** Around what the arrow keys or the Tab key of a keyboard have reached. */
  val ring = 2.dp
  val playhead = 16.dp
  val playheadHeld = 24.dp

  val switchWidth = 48.dp
  val switchHeight = 28.dp
  val knob = 20.dp

  /** The tabs at the bottom, and the track of a few answers side by side. */
  val track = 48.dp

  /** The large play button in the middle of a video. */
  val playLarge = 80.dp

  /** Around it, while one waits for the video. */
  val playRing = 104.dp

  /** How far a button follows the finger. */
  val pull = 8.dp

  /** A menu is as wide as its words, but not more than this. */
  val menu = 260.dp

  /** Between pictures of a wall. */
  val seam = 4.dp

  /** Pictures of videos, 16 by 9, and posters, 2 by 3. */
  val thumb = 128.dp
  val thumbSmall = 96.dp
  val card = 200.dp
  val poster = 128.dp
  val preview = 120.dp
  val previewTall = 168.dp

  /** The least width of a row, so that there are two next to each other where there is room. */
  val column = 340.dp

  /** From here on a screen is wide. */
  val wide = 600.dp
  val panel = 360.dp

  /** From here on the buttons of a video have their names beside them. */
  val words = 720.dp

  /** Longer lines are hard to read. */
  val reading = 480.dp

  /** The time at the left of a line, and at the ends of the timeline. */
  val time = 48.dp
  val level = 160.dp

  /** Along the edges of a video a swipe belongs to Android. */
  val edge = 28.dp

  /** What stands at the bottom of a video, together. */
  val controls = 112.dp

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

  /** So long a finger has to rest on what can't be undone. */
  const val HOLD = 900

  /** Lands with a small swing, as things do that have a weight. */
  fun <T> spring(): SpringSpec<T> = springOf(dampingRatio = 0.72f, stiffness = 420f)

  /** Without the swing: for what must not go beyond its place. */
  fun <T> settle(): SpringSpec<T> = springOf(dampingRatio = 1f, stiffness = 480f)

  /** For what is let go of. */
  fun <T> loose(): SpringSpec<T> = springOf(dampingRatio = 0.5f, stiffness = 260f)
}

private val Archivo = FontFamily(Font(R.font.archivo_regular, FontWeight.Normal), Font(R.font.archivo_semibold, FontWeight.SemiBold))

/** One font, five sizes, two weights. All digits are equally wide, so that no timer moves while it runs. */
object Type {
  private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Archivo, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, fontFeatureSettings = "tnum")

  val display = style(32, 36, FontWeight.SemiBold)
  val title = style(20, 24, FontWeight.SemiBold)
  val body = style(16, 24)
  val label = style(14, 20)
  val caption = style(12, 16)

  val all = listOf(display, title, body, label, caption)
}

/** For codes and addresses, which somebody may copy by hand: a zero has a stroke through it, so that it is no O. */
val TextStyle.code: TextStyle get() = copy(fontFeatureSettings = "tnum, zero")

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

val TextStyle.strong: TextStyle get() = copy(fontWeight = FontWeight.SemiBold)

@Immutable
data class Palette(
  val dark: Boolean,
  val background: Color,
  /** What lies on it: panels, the bar of what plays. */
  val raised: Color,
  /** What lies on that: fields, places where pictures come. */
  val high: Color,
  val text: Color,
  val muted: Color,
  /** Only for the play button, for how far a video has gone, and for what is chosen or playing. */
  val accent: Color,
  val onAccent: Color,
  val error: Color,
)

private val INK = Color(0xFF141414)
private val PAPER = Color(0xFFF0F0F0)

private val DARK = Palette(
  dark = true, background = Color(0xFF121212), raised = Color(0xFF1E1E1E), high = Color(0xFF2B2B2B),
  text = PAPER, muted = Color(0xFFABABAB), accent = PAPER, onAccent = INK, error = Color(0xFFFF8A80),
)
private val BLACK = DARK.copy(background = Color(0xFF000000), raised = Color(0xFF141414), high = Color(0xFF242424))
private val LIGHT = Palette(
  dark = false, background = Color(0xFFF7F7F7), raised = Color(0xFFFFFFFF), high = Color(0xFFE6E6E6),
  text = INK, muted = Color(0xFF595959), accent = INK, onAccent = Color(0xFFFFFFFF), error = Color(0xFFB3261E),
)

/** [phone] is the colour the phone goes by, light and dark, if it has one. */
fun paletteOf(look: Look, tint: Tint, phoneIsDark: Boolean, phone: Pair<Color, Color>? = null): Palette {
  val plain = when (look) {
    Look.DARK -> DARK
    Look.BLACK -> BLACK
    Look.LIGHT -> LIGHT
    Look.PHONE -> if (phoneIsDark) DARK else LIGHT
  }
  val (light, deep) = when (tint) {
    Tint.PLAIN -> return plain
    Tint.PINK -> Color(0xFFFF8FC7) to Color(0xFFA81C62)
    Tint.RED -> Color(0xFFFF8B7D) to Color(0xFFB02A1E)
    Tint.ORANGE -> Color(0xFFFFA25C) to Color(0xFF8F4200)
    Tint.YELLOW -> Color(0xFFFFD84A) to Color(0xFF735600)
    Tint.LIME -> Color(0xFFC6E65A) to Color(0xFF4C6200)
    Tint.GREEN -> Color(0xFF62D48F) to Color(0xFF17663A)
    Tint.TEAL -> Color(0xFF55D6CC) to Color(0xFF005F59)
    Tint.BLUE -> Color(0xFF7DBDFF) to Color(0xFF0A5AA8)
    Tint.PURPLE -> Color(0xFFC6A8FF) to Color(0xFF6536BD)
    Tint.PHONE -> phone ?: return plain
  }
  val accent = if (plain.dark) light else deep
  // What lies on the ground takes a breath of the colour, so that the whole app belongs together. Too little to disturb the reading
  return plain.copy(accent = accent, raised = if (plain.dark) lerp(plain.raised, accent, 0.05f) else plain.raised, high = lerp(plain.high, accent, if (plain.dark) 0.09f else 0.06f))
}

/** On top of a video, which may be of any brightness. Readable on white and on black. */
object Over {
  val ground = Color(0xFF000000)
  val bar = ground.copy(alpha = 0.8f)

  /** Over the whole video while its buttons are there. */
  val dim = ground.copy(alpha = 0.66f)

  /** Behind a page that comes up from below. */
  val shade = ground.copy(alpha = 0.4f)
  val text = PAPER
  val muted = Color(0xFFDDDDDD)
  val rest = text.copy(alpha = 0.28f)

  /** Where a finger is. In between, so that it can be seen on a light button as well as on a dark page. */
  val touched = Color(0xFF808080)

  /** Of the timeline, as far as it is already here. */
  val loaded = text.copy(alpha = 0.55f)
}
