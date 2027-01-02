package com.mira.player.ui

import android.app.Activity
import android.os.Build
import android.util.Log
import android.view.Surface
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.preferredFrameRate

/*
 * How many pictures a second the screen shows. Many phones with a fast screen show an app at sixty as long as nobody asks for more. Mira's pages
 * ask for all there are while something moves on them, and a video for as many as it has itself, so that each of its pictures stays equally long.
 */

private const val USUAL = 61f

/** For the pages: the fastest way this screen has in the size it has now. While nothing moves, the phone slows it down by itself. */
fun Activity.asFastAsTheScreen() {
  @Suppress("DEPRECATION")
  val screen = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
  val now = screen.mode
  val best = screen.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
  if (best.refreshRate > USUAL) window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
}

/** Also for what goes on moving once the finger is gone. */
fun Modifier.fluid(): Modifier = if (Off.has("rate")) this else preferredFrameRate(FrameRateCategory.High)

/** For a video with so many [pictures] a second. 0 is for none, and while it stands still. */
fun Surface.takes(pictures: Double) {
  if (Build.VERSION.SDK_INT < 30 || !isValid) return
  runCatching { setFrameRate(pictures.toFloat(), if (pictures > 0) Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE else Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }.onFailure { Log.w("Mira", "the screen keeps its own pace", it) }
}
