package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.R
import com.mira.player.data.Look
import com.mira.player.data.Tint
import com.mira.player.data.Video
import java.io.File
import java.util.Random
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The light that a film throws on the page. It is calculated once for each picture, from a few hundred points of it, and kept as a small
 * picture that is drawn larger. So it costs no more than any other picture, and nothing is blurred while the page moves.
 */
object Ambient {
  /** So many points are taken from the picture, as they lie on an upright screen. */
  internal const val WIDE = 20
  internal const val HIGH = 44

  /** So large the light is made. */
  private const val OUT_WIDE = 206
  private const val OUT_HIGH = 446

  /** Not even snow makes a dark page lighter than this. Words have to stay easy to read on it, and it has to stay a dark one. */
  private const val BRIGHTEST = 0.32f

  /** And not even a film in the dark makes a light page a grey one. */
  private const val DARKEST = 0.905f

  private val made = LruCache<String, ImageBitmap>(10)

  private fun key(what: String, dark: Boolean, strength: Float) = "$what $dark $strength"

  fun now(video: Video, dark: Boolean, strength: Float): ImageBitmap? = made.get(key(video.key, dark, strength))

  /** Null where the video has no picture. Not on the main thread. */
  suspend fun of(context: Context, video: Video, dark: Boolean, strength: Float): ImageBitmap? {
    val key = key(video.key, dark, strength)
    made.get(key)?.let { return it }
    val picture = Thumbs.soft(context, video) ?: return null
    return withContext(Dispatchers.Default) { runCatching { make(pointsOf(picture), dark, strength) }.getOrNull() }?.also { made.put(key, it) }
  }

  /** A soft light in one hue, for who has chosen a tint. */
  suspend fun of(hue: Float, dark: Boolean): ImageBitmap {
    val key = key("hue $hue", dark, 1f)
    return made.get(key) ?: withContext(Dispatchers.Default) { make(pointsOf(hue), dark, 1f) }.also { made.put(key, it) }
  }

  /** The same, if it is there already. */
  fun now(hue: Float, dark: Boolean): ImageBitmap? = made.get(key("hue $hue", dark, 1f))

  /** Until the first film has been watched, the light comes from the picture that Mira says hello with. */
  suspend fun first(context: Context, dark: Boolean): ImageBitmap? {
    val key = key("hello", dark, 1f)
    return made.get(key) ?: withContext(Dispatchers.Default) {
      val small = BitmapFactory.Options().apply {
        inSampleSize = 8
        inScaled = false
      }
      runCatching { make(pointsOf(BitmapFactory.decodeResource(context.resources, R.drawable.hello, small)), dark, 1f) }.getOrNull()
    }?.also { made.put(key, it) }
  }

  private fun make(points: IntArray, dark: Boolean, strength: Float): ImageBitmap {
    val light = Bitmap.createBitmap(paint(softened(points), dark, strength, OUT_WIDE, OUT_HIGH), OUT_WIDE, OUT_HIGH, Bitmap.Config.ARGB_8888)
    // Nothing shines through it, so the phone needn't ask what is below
    light.setHasAlpha(false)
    return light.quick().asImageBitmap()
  }

  /** Its middle, as it would fill an upright screen. */
  private fun pointsOf(picture: Bitmap): IntArray {
    val part = WIDE.toFloat() / HIGH
    val wide = minOf(picture.width, (picture.height * part).toInt()).coerceAtLeast(1)
    val high = minOf(picture.height, (picture.width / part).toInt()).coerceAtLeast(1)
    val middle = Bitmap.createBitmap(picture, (picture.width - wide) / 2, (picture.height - high) / 2, wide, high)
    // In two steps, so that every point of it counts
    val half = Bitmap.createScaledBitmap(middle, WIDE * 4, HIGH * 4, true)
    return IntArray(WIDE * HIGH).also { Bitmap.createScaledBitmap(half, WIDE, HIGH, true).getPixels(it, 0, WIDE, 0, 0, WIDE, HIGH) }
  }

  /** As if somebody had filmed a coloured lamp: bright above at the left, and a little of the next hue at the right. */
  private fun pointsOf(hue: Float): IntArray = IntArray(WIDE * HIGH) { n ->
    val x = (n % WIDE) / (WIDE - 1f)
    val y = (n / WIDE) / (HIGH - 1f)
    val near = (1f - hypot(x - 0.25f, y * 1.4f)).coerceIn(0f, 1f)
    val colour = oklch(0.35f + 0.4f * near, 0.09f + 0.07f * near, (hue + 26f * (x - 0.3f) + 360f) % 360f)
    (255 shl 24) or ((colour.red * 255).toInt() shl 16) or ((colour.green * 255).toInt() shl 8) or (colour.blue * 255).toInt()
  }

  private fun line(part: Int): Double = (part / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }

  /** From light to what a screen wants, for 4096 steps. */
  private val curve = FloatArray(4097) { n -> (n / 4096.0).let { if (it <= 0.0031308) 12.92 * it else 1.055 * it.pow(1 / 2.4) - 0.055 }.toFloat() * 255f }

  /** Blurred until nothing of the picture itself can be seen any more. Three numbers for each point: how light it is, and two for its colour. */
  internal fun softened(points: IntArray): FloatArray {
    var now = FloatArray(points.size * 3)
    points.forEachIndexed { n, point ->
      val r = line(point shr 16 and 255)
      val g = line(point shr 8 and 255)
      val b = line(point and 255)
      val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
      val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
      val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
      now[n * 3] = (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s).toFloat()
      now[n * 3 + 1] = (1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s).toFloat()
      now[n * 3 + 2] = (0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s).toFloat()
    }
    for ((across, down) in listOf(4 to 5, 4 to 5, 3 to 4)) {
      val next = FloatArray(now.size)
      val count = (2 * across + 1) * (2 * down + 1)
      for (y in 0 until HIGH) for (x in 0 until WIDE) for (c in 0..2) {
        var sum = 0f
        for (j in -down..down) for (i in -across..across) sum += now[((y + j).coerceIn(0, HIGH - 1) * WIDE + (x + i).coerceIn(0, WIDE - 1)) * 3 + c]
        next[(y * WIDE + x) * 3 + c] = sum / count
      }
      now = next
    }
    return now
  }

  /** A dark orange is a brown, and a brown page looks dirty. So warm colours lose their strength here. */
  internal fun clean(hue: Float): Float {
    val away = Film.apart(hue, 58f)
    return if (away < 48f) 0.2f else if (away < 76f) 0.2f + 0.8f * (away - 48f) / 28f else 1f
  }

  /** On a dark page the light goes out towards the bottom, and on a light one it turns into the colour of the page. A little noise keeps the eye from finding steps. */
  internal fun paint(soft: FloatArray, dark: Boolean, strength: Float, wide: Int, high: Int): IntArray {
    val out = IntArray(wide * high)
    val noise = Random(7)
    val ground = lchOf(244f / 255, 244f / 255, 246f / 255).let { (light, much, hue) -> floatArrayOf(light, much * cos(Math.toRadians(hue.toDouble())).toFloat(), much * sin(Math.toRadians(hue.toDouble())).toFloat()) }
    val lab = FloatArray(3)
    fun smooth(part: Float) = part * part * (3 - 2 * part)
    for (y in 0 until high) {
      val down = y / (high - 1f)
      val goesOut = if (dark) (1f - down / 0.92f).coerceAtLeast(0f).pow(1.25f) else (1f - down / 0.78f).coerceAtLeast(0f).pow(1.1f)
      val far = goesOut * strength
      val fromY = down * (HIGH - 1)
      val y0 = fromY.toInt()
      val y1 = minOf(HIGH - 1, y0 + 1)
      val partY = smooth(fromY - y0)
      for (x in 0 until wide) {
        val fromX = x / (wide - 1f) * (WIDE - 1)
        val x0 = fromX.toInt()
        val x1 = minOf(WIDE - 1, x0 + 1)
        val partX = smooth(fromX - x0)
        for (c in 0..2) {
          val above = soft[(y0 * WIDE + x0) * 3 + c] * (1 - partX) + soft[(y0 * WIDE + x1) * 3 + c] * partX
          val below = soft[(y1 * WIDE + x0) * 3 + c] * (1 - partX) + soft[(y1 * WIDE + x1) * 3 + c] * partX
          lab[c] = above * (1 - partY) + below * partY
        }
        val much = hypot(lab[1], lab[2]).coerceAtLeast(1e-6f)
        val pure = clean(((Math.toDegrees(atan2(lab[2], lab[1]).toDouble()) + 360) % 360).toFloat())
        if (dark) {
          val to = minOf(much * 1.25f, 0.1f) * pure * far
          lab[0] = minOf(BRIGHTEST, (0.13f + 0.36f * lab[0]) * strength) * goesOut
          lab[1] = lab[1] / much * to
          lab[2] = lab[2] / much * to
        } else {
          val to = minOf(much * 0.62f, 0.045f) * pure
          lab[0] = ground[0] + ((0.865f + 0.1f * lab[0]).coerceIn(DARKEST, 0.96f) - ground[0]) * far
          lab[1] = ground[1] + (lab[1] / much * to - ground[1]) * far
          lab[2] = ground[2] + (lab[2] / much * to - ground[2]) * far
        }
        val l = (lab[0] + 0.3963377774f * lab[1] + 0.2158037573f * lab[2]).let { it * it * it }
        val m = (lab[0] - 0.1055613458f * lab[1] - 0.0638541728f * lab[2]).let { it * it * it }
        val s = (lab[0] - 0.0894841775f * lab[1] - 1.2914855480f * lab[2]).let { it * it * it }
        val grain = (noise.nextFloat() - noise.nextFloat()) * 0.9f + 0.5f
        fun screen(light: Float) = (curve[(light.coerceIn(0f, 1f) * 4096f).toInt()] + grain).toInt().coerceIn(0, 255)
        out[y * wide + x] = (255 shl 24) or (screen(4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s) shl 16) or
          (screen(-1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s) shl 8) or screen(-0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s)
      }
    }
    return out
  }
}

/** What shines on a page right now, and what it turns from. Only ever drawn, so nothing else has to be made anew while it changes. */
@Stable
class PageLight {
  private var from by mutableStateOf<ImageBitmap?>(null)
  private var to by mutableStateOf<ImageBitmap?>(null)
  private val part = Animatable(1f)

  /** What is there already is there at once. */
  internal constructor(first: ImageBitmap?) {
    to = first
  }

  internal suspend fun turnTo(next: ImageBitmap?) {
    if (next === to) return
    from = to
    to = next
    part.snapTo(0f)
    part.animateTo(1f, tween(Motion.GLIDE))
    from = null
  }

  /** The ground of a whole page that is [whole] large. */
  internal fun DrawScope.paint(palette: Palette, whole: Area = size) {
    // Once the light is there, it covers all of it
    if (to == null || part.value < 1f) drawRect(palette.background, size = whole)
    val all = IntSize(ceil(whole.width).toInt(), ceil(whole.height).toInt())
    from?.let { drawImage(it, dstSize = all, alpha = if (to == null) 1f - part.value else 1f) }
    to?.let { drawImage(it, dstSize = all, alpha = part.value) }
  }
}

internal val LocalLight = staticCompositionLocalOf { PageLight(null) }

/** The light of a [film], or of the chosen tint. None where the page is to be black. [strength] is more where there is nothing else on the page. */
@Composable
internal fun rememberLight(film: Video?, dark: Boolean, strength: Float = 1f): PageLight {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val off = settings.look == Look.BLACK || settings.tint == Tint.PLAIN
  val own = settings.tint == Tint.FILM
  val hue = remember(settings.tint) { hueOf(settings.tint) ?: phoneTint(context)?.takeIf { settings.tint == Tint.PHONE }?.let { hueOf(it.first) } }
  val light = remember { PageLight(if (off) null else if (own) film?.let { Ambient.now(it, dark, strength) } ?: LastLight.now(dark) else hue?.let { Ambient.now(it, dark) }) }
  LaunchedEffect(film?.key, dark, off, own, hue, strength) {
    val next = when {
      off -> null
      // Until there is a film, the light of the last one stays
      own -> film?.let { Ambient.of(context, it, dark, strength) } ?: LastLight.now(dark) ?: Ambient.first(context, dark)
      else -> hue?.let { Ambient.of(it, dark) }
    }
    light.turnTo(next)
    if (own && film != null && next != null && strength == 1f) LastLight.keep(next, dark)
  }
  return light
}

/** The light the app had when one left it, so that it begins with it and not with a black page. */
object LastLight {
  private fun file(dark: Boolean) = File(App.app.cacheDir, if (dark) "light-dark.png" else "light-light.png")
  private val loaded = HashMap<Boolean, ImageBitmap?>()

  /** Small enough to be read at once: a few ms, when the app opens. */
  fun now(dark: Boolean): ImageBitmap? = synchronized(loaded) {
    loaded.getOrPut(dark) { file(dark).takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() } }
  }

  internal suspend fun keep(light: ImageBitmap, dark: Boolean) = withContext(Dispatchers.IO) {
    runCatching {
      val soft = light.asAndroidBitmap().readable()
      val new = File(file(dark).path + ".new")
      new.outputStream().use { soft.compress(Bitmap.CompressFormat.PNG, 100, it) }
      new.renameTo(file(dark))
    }
    Unit
  }
}

/** The ground of a page. */
@Composable
fun Modifier.lit(): Modifier {
  val light = LocalLight.current
  val palette = colours
  return drawBehind { with(light) { paint(palette) } }
}

/**
 * What goes up under the title of a page goes away softly there. [title] is how far down the title reaches right now, and nothing happens
 * while it is 0. It is the light of the page itself that lies over it, so that there is no bar to be seen.
 */
@Composable
fun Modifier.leavesAbove(title: Density.() -> Float): Modifier {
  val light = LocalLight.current
  val palette = colours
  val layer = remember { Paint() }
  return drawWithContent {
    drawContent()
    val high = title()
    if (high <= 0f) return@drawWithContent
    val soft = Space.l.toPx()
    val whole = size
    clipRect(bottom = high) { with(light) { paint(palette, whole) } }
    val rest = Rect(0f, high, size.width, high + soft)
    drawIntoCanvas { it.saveLayer(rest, layer) }
    clipRect(top = high, bottom = high + soft) { with(light) { paint(palette, whole) } }
    strip(Fade.leaves, high, soft, blend = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }
  }
}
