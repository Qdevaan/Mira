package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Video
import java.util.Collections
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** The app takes on the colours of the film one looks at. This finds them in its picture. */
object Film {
  /** The one on the first page. Null until there is one. */
  val shown = MutableStateFlow<Video?>(null)

  /** Whether its picture lies under the clock right now. */
  val covered = MutableStateFlow(false)

  /** Of each picture, whether its upper edge is light, so that the clock on it has to be dark. */
  private val light = Collections.synchronizedMap(HashMap<String, Boolean>())

  fun lightAbove(video: Video?): Boolean = light[video?.key] == true

  private val known = Collections.synchronizedMap(HashMap<String, Tones>())

  fun known(video: Video): Tones? = known[video.key]

  /** Null where there is no picture. */
  suspend fun tonesOf(context: Context, video: Video): Tones? {
    known[video.key]?.let { return it }
    val picture = Thumbs.of(context, video, false) ?: return null
    return withContext(Dispatchers.Default) {
      runCatching {
        val small = Bitmap.createScaledBitmap(picture, WIDE, HIGH, true)
        val pixels = IntArray(WIDE * HIGH).also { small.getPixels(it, 0, WIDE, 0, 0, WIDE, HIGH) }
        light[video.key] = pixels.take(WIDE * 3).map { lchOf((it shr 16 and 255) / 255f, (it shr 8 and 255) / 255f, (it and 255) / 255f)[0] }.average() > 0.72
        from(pixels)
      }.getOrNull()?.also { known[video.key] = it }
    }
  }

  private const val WIDE = 40
  private const val HIGH = 25
  private const val PARTS = 24
  private const val EACH = 360f / PARTS

  /** The hues of a part of the circle: how much there is of them, and where their middle is. */
  private class Bin(var sum: Double = 0.0, var x: Double = 0.0, var y: Double = 0.0) {
    fun add(hue: Float, much: Double) {
      sum += much
      x += cos(Math.toRadians(hue.toDouble())) * much
      y += sin(Math.toRadians(hue.toDouble())) * much
    }

    val hue: Float get() = if (hypot(x, y) == 0.0) 0f else ((Math.toDegrees(atan2(y, x)) + 360) % 360).toFloat()
  }

  /** What there is most of becomes the ground, and what stands out from it becomes the accent. */
  fun from(pixels: IntArray): Tones {
    val grounds = List(PARTS) { Bin() }
    val accents = List(PARTS) { Bin() }
    var colour = 0.0
    for (pixel in pixels) {
      val (light, much, hue) = lchOf((pixel shr 16 and 255) / 255f, (pixel shr 8 and 255) / 255f, (pixel and 255) / 255f)
      colour += much
      val part = (hue / EACH).toInt().coerceIn(0, PARTS - 1)
      // The ground is rather dark, the accent rather bright
      grounds[part].add(hue, much * (1.2 - light).coerceAtLeast(0.1))
      if (light > 0.3f) accents[part].add(hue, (much * much * light).toDouble())
    }
    val mean = (colour / pixels.size.coerceAtLeast(1)).toFloat()
    // Without colours of its own
    if (mean < GREY) return Tones(0f, 0f, 0f, 0f)
    fun List<Bin>.near(n: Int) = this[n].sum + (this[(n + 1) % PARTS].sum + this[(n + PARTS - 1) % PARTS].sum) / 2
    val ground = grounds[grounds.indices.maxBy { grounds.near(it) }].hue
    val all = accents.sumOf { it.sum }
    // Another hue, if there is enough of it to be more than a speck
    val other = accents.indices.filter { apart(it * EACH + EACH / 2, ground) > 40f && accents.near(it) > all * 0.07 }.maxByOrNull { accents.near(it) }
    val accent = other?.let { accents[it].hue } ?: ((ground + 14f) % 360f)
    return Tones(ground, (mean * 1.4f).coerceIn(0.045f, 0.078f), accent, 0.14f)
  }

  private const val GREY = 0.008f

  /** Around the circle, the short way. */
  internal fun apart(one: Float, other: Float): Float = abs(one - other).let { if (it > 180f) 360f - it else it }
}

/** Of this film. Those of the one before until they are known, so that nothing changes twice. */
@Composable
internal fun rememberTones(film: Video?): Tones {
  val context = LocalContext.current
  val tones by produceState(film?.let(Film::known) ?: App.app.tones.now.let { if (it.size == 4) Tones(it[0], it[1], it[2], it[3]) else Tones.OWN }, film?.key) {
    val now = Film.tonesOf(context, film ?: return@produceState) ?: return@produceState
    value = now
    // The app begins with them the next time
    App.app.tones.change { listOf(now.ground, now.much, now.accent, now.strong) }
  }
  return tones
}
