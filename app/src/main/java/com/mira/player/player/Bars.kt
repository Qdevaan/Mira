package com.mira.player.player

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay

/** How much of a picture is black at each side, in parts of its size. */
data class Bars(val left: Float, val top: Float, val right: Float, val bottom: Float) {
  /** The part that is a picture, in the pixels of the video, as mpv wants it. Null if there is nothing worth cutting off. */
  fun crop(width: Int, height: Int): String? = inside(width, height)?.let { (x, y, wide, high) -> "${wide}x$high+$x+$y" }

  /** The same as numbers: where it begins, and how large it is. */
  fun inside(width: Int, height: Int): List<Int>? {
    val sides = minOf(left, right)
    val ends = minOf(top, bottom)
    val x = if (sides > LEAST) even(sides * width) else 0
    val y = if (ends > LEAST) even(ends * height) else 0
    return if (x == 0 && y == 0) null else listOf(x, y, width - 2 * x, height - 2 * y)
  }

  /** What is black in both. A dark scene has more black at its edges than the bars. */
  fun and(other: Bars) = Bars(minOf(left, other.left), minOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))

  companion object {
    const val SIZE = 160
    private const val LEAST = 0.02f
    private const val DARK = 22

    private fun even(pixels: Float) = pixels.toInt() / 2 * 2

    /** Null when it is so dark that nothing can be told. */
    fun of(pixels: IntArray, size: Int = SIZE): Bars? {
      fun lit(pixel: Int) = maxOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF) > DARK
      // A few bright dots, such as a channel's logo, are no picture
      val enough = size / 20
      val inRow = IntArray(size) { y -> (0 until size).count { x -> lit(pixels[y * size + x]) } }
      val rows = (0 until size).filter { y -> inRow[y] > enough }
      val columns = (0 until size).filter { x -> (0 until size).count { y -> lit(pixels[y * size + x]) } > enough }
      if (rows.size < size / 4 || columns.size < size / 4) return null
      // Subtitles are often in the lower bar, and fill only a part of it. So below, the picture is what fills more than that. That this isn't
      // just a dark scene is told by the upper bar, because no more is cut off below than above
      val last = (size - 1 downTo 0).firstOrNull { y -> inRow[y] > size * 0.6 } ?: rows.last()
      return Bars(
        columns.first() / size.toFloat(), rows.first() / size.toFloat(),
        (size - 1 - columns.last()) / size.toFloat(), (size - 1 - last) / size.toFloat(),
      )
    }
  }
}

/** Looks at some pictures of the video until it is clear which edges are always black. Then they are cut off. */
@Composable
fun FindBars(video: String?, aspect: Float, screen: IntSize, lift: Float, playing: Boolean, copy: suspend (Rect, Bitmap) -> Boolean, onFound: (Bars) -> Unit) {
  val take by rememberUpdatedState(copy)
  val found by rememberUpdatedState(onFound)
  LaunchedEffect(video, playing, screen, lift) {
    if (!playing || screen.width == 0 || screen.height == 0) return@LaunchedEffect
    val place = placeOf(aspect, screen, lift)
    val small = Bitmap.createBitmap(Bars.SIZE, Bars.SIZE, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(Bars.SIZE * Bars.SIZE)
    var all: Bars? = null
    var seen = 0
    // A minute of darkness is no reason to go on forever
    repeat(60) {
      delay(700)
      if (!take(place, small)) return@repeat
      small.getPixels(pixels, 0, Bars.SIZE, 0, 0, Bars.SIZE, Bars.SIZE)
      val now = Bars.of(pixels) ?: return@repeat
      all = all?.and(now) ?: now
      if (++seen >= 5) {
        Log.i("Mira", "black at the edges: $all")
        all?.let(found)
        return@LaunchedEffect
      }
    }
  }
}
