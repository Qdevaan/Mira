package com.mira.player.player

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mira.player.ui.Over
import com.mira.player.ui.size
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val WIDE = 24
private const val HIGH = 14
private const val EDGE = 3

/** Where the picture is on the screen, if it is as large as fits. [lift] is -1 where it touches the upper edge, and 0 in the middle. */
fun placeOf(aspect: Float, screen: IntSize, lift: Float = 0f): Rect {
  val own = screen.width.toFloat() / screen.height
  return if (aspect > own) {
    val height = (screen.width / aspect).roundToInt()
    val top = ((screen.height - height) / 2f * (1 + lift)).roundToInt()
    Rect(0, top, screen.width, top + height)
  } else {
    val width = (screen.height * aspect).roundToInt()
    val left = (screen.width - width) / 2
    Rect(left, 0, left + width, screen.height)
  }
}

/** Mixes a new picture into the one before, so that the light changes softly. Returns the largest change. */
internal fun soften(now: FloatArray, pixels: IntArray, how: Float): Float {
  var most = 0f
  for (i in pixels.indices) {
    for (channel in 0..2) {
      val at = i * 3 + channel
      val change = ((pixels[i] shr (16 - channel * 8) and 0xFF) - now[at]) * how
      now[at] += change
      most = maxOf(most, kotlin.math.abs(change))
    }
  }
  return most
}

/** The colours at the edge of the picture shine into the black bars next to it. */
@Composable
fun Glow(aspect: Float, screen: IntSize, lift: Float, playing: Boolean, copy: suspend (Rect, Bitmap) -> Boolean) {
  if (screen.width == 0 || screen.height == 0) return
  val place = remember(aspect, screen, lift) { placeOf(aspect, screen, lift) }
  // Too thin to be seen
  if (place.left < 12 && place.top < 12) return
  val take by rememberUpdatedState(copy)
  val now = remember(place) { FloatArray(WIDE * HIGH * 3) }
  var light by remember(place) { mutableStateOf<ImageBitmap?>(null) }

  val life = LocalLifecycleOwner.current.lifecycle
  // Behind other apps nobody sees it
  LaunchedEffect(place, playing) { life.repeatOnLifecycle(Lifecycle.State.STARTED) {
    val small = Bitmap.createBitmap(WIDE, HIGH, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(WIDE * HIGH)
    while (true) {
      if (take(place, small)) {
        small.getPixels(pixels, 0, WIDE, 0, 0, WIDE, HIGH)
        // At once the first time and when it stands still, softly while it plays
        val change = soften(now, pixels, if (light == null || !playing) 1f else 0.18f)
        val mixed = IntArray(pixels.size) { i ->
          (0xFF shl 24) or (now[i * 3].toInt() shl 16) or (now[i * 3 + 1].toInt() shl 8) or now[i * 3 + 2].toInt()
        }
        light = Bitmap.createBitmap(mixed, WIDE, HIGH, Bitmap.Config.ARGB_8888).asImageBitmap()
        // A still picture needs a look only now and then. Never none, because the first one may have come too early
        if (!playing && change < 0.5f) delay(900)
      }
      delay(100)
    }
  } }

  val shown = light ?: return
  Canvas(Modifier.fillMaxSize()) {
    if (place.left > 0) {
      val bar = place.left
      beside(shown, IntOffset(0, 0), IntSize(EDGE, HIGH), IntOffset(0, 0), IntSize(bar, screen.height), sideways = true)
      beside(shown, IntOffset(WIDE - EDGE, 0), IntSize(EDGE, HIGH), IntOffset(place.right, 0), IntSize(screen.width - place.right, screen.height), sideways = true)
      drawRect(Brush.horizontalGradient(DARKER, endX = bar.toFloat()), size = Size(bar.toFloat(), size.height))
      drawRect(Brush.horizontalGradient(DARKER.reversed(), startX = place.right.toFloat()), Offset(place.right.toFloat(), 0f))
    } else {
      val bar = place.top
      if (bar > 0) beside(shown, IntOffset(0, 0), IntSize(WIDE, EDGE), IntOffset(0, 0), IntSize(screen.width, bar), sideways = false)
      beside(shown, IntOffset(0, HIGH - EDGE), IntSize(WIDE, EDGE), IntOffset(0, place.bottom), IntSize(screen.width, screen.height - place.bottom), sideways = false)
      if (bar > 0) drawRect(Brush.verticalGradient(DARKER, endY = bar.toFloat()), size = Size(size.width, bar.toFloat()))
      drawRect(Brush.verticalGradient(DARKER.reversed(), startY = place.bottom.toFloat()), Offset(0f, place.bottom.toFloat()))
    }
  }
}

private val DARKER = listOf(Over.ground.copy(alpha = 0.88f), Over.ground.copy(alpha = 0.35f))

/** Mirrored, so that the colours meet the picture where they come from. */
private fun DrawScope.beside(light: ImageBitmap, from: IntOffset, part: IntSize, to: IntOffset, size: IntSize, sideways: Boolean) {
  val middle = Offset(to.x + size.width / 2f, to.y + size.height / 2f)
  scale(if (sideways) -1f else 1f, if (sideways) 1f else -1f, middle) {
    drawImage(light, from, part, to, size, filterQuality = FilterQuality.Low)
  }
}
