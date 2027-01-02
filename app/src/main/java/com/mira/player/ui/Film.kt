package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import com.mira.player.App
import com.mira.player.data.Video
import java.util.Collections
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** The film one looks at gives the app its light and its one vivid colour. This finds the colour in its picture. */
object Film {
  /** The one on the first page. Null until there is one. */
  val shown = MutableStateFlow<Video?>(null)

  /** Whether a picture lies under the clock right now, so that the clock has to be white. */
  val covered = MutableStateFlow(false)
  private val covering = HashSet<Any>()

  /** While one page goes and the next one comes there are two of them, and each speaks for itself. Only on the main thread. */
  fun cover(page: Any, yes: Boolean) {
    if (yes) covering += page else covering -= page
    covered.value = covering.isNotEmpty()
  }

  private val known = Collections.synchronizedMap(HashMap<String, Tones>())

  fun known(video: Video): Tones? = known[Thumbs.nameOf(video)]

  /** That of the last film, for the moment until the next one is known. */
  fun last(): Tones = App.app.tones.now.let { if (it.size == 2) Tones(it[0], it[1] > 0f) else Tones.NONE }

  /** Null where there is no picture. */
  suspend fun tonesOf(context: Context, video: Video): Tones? {
    val name = Thumbs.nameOf(video)
    known[name]?.let { return it }
    val picture = Thumbs.soft(context, video) ?: return null
    return withContext(Dispatchers.Default) {
      runCatching { from(IntArray(SIDE * SIDE).also { Bitmap.createScaledBitmap(picture, SIDE, SIDE, true).getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }) }.getOrNull()?.also { known[name] = it }
    }
  }

  private const val SIDE = 64
  private const val PARTS = 36

  /** The hue of which there is most, where strong colours count more than pale ones. */
  internal fun from(pixels: IntArray): Tones {
    val much = DoubleArray(PARTS)
    val x = DoubleArray(PARTS)
    val y = DoubleArray(PARTS)
    for (pixel in pixels) {
      val (light, strong, hue) = lchOf((pixel shr 16 and 255) / 255f, (pixel shr 8 and 255) / 255f, (pixel and 255) / 255f)
      if (light < 0.22f || light > 0.97f || strong < 0.045f) continue
      val weight = strong * strong * 20.0 * minOf(1f, light * 1.4f)
      val part = (hue / 360f * PARTS).toInt() % PARTS
      much[part] += weight
      x[part] += strong * cos(Math.toRadians(hue.toDouble())) * weight
      y[part] += strong * sin(Math.toRadians(hue.toDouble())) * weight
    }
    // A few coloured specks don't make a colourful film
    if (much.sum() < pixels.size * 0.003) return Tones.NONE
    fun near(n: Int) = much[n] + 0.7 * (much[(n + 1) % PARTS] + much[(n + PARTS - 1) % PARTS])
    val best = (0 until PARTS).maxBy(::near)
    val three = listOf(best, (best + 1) % PARTS, (best + PARTS - 1) % PARTS)
    return Tones(((Math.toDegrees(atan2(three.sumOf { y[it] }, three.sumOf { x[it] })) + 360) % 360).toFloat(), true)
  }

  /** Around the circle, the short way. */
  internal fun apart(one: Float, other: Float): Float = abs(one - other).let { if (it > 180f) 360f - it else it }
}
