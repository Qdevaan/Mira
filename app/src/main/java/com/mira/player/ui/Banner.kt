package com.mira.player.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/**
 * The large picture that a page begins with, and how it leaves when the page goes up. It goes up more slowly than the words on it. On a dark
 * page it goes out before those reach what stays at the top, and on a light one it leaves like a sheet, with the page coming out from under it.
 */
@Stable
internal class Banner(private val state: LazyGridState, private val high: Int, private val clock: Int, val top: Int, private val dark: Boolean, private val soft: Float, private val slower: Float) {
  /** Where the words on it or below it begin. */
  var words by mutableIntStateOf(high)

  /** By so much the page has gone up. */
  val up: Int get() = if (state.firstVisibleItemIndex > 0) high * 2 else state.firstVisibleItemScrollOffset.coerceAtMost(high * 2)

  /** By so much the picture stays behind. */
  val behind: Float get() = up * slower

  /** When nothing of it may be left on a dark page. */
  private val end: Float get() = (words - top - soft).coerceAtLeast(1f)

  /** How much of its light there is. */
  val left: Float get() {
    if (!dark) return 1f
    val begin = end * 0.3f
    val part = ((up - begin) / (end - begin)).coerceIn(0f, 1f)
    return 1f - part * part * (3f - 2f * part)
  }

  /** From here on, seen from the upper edge of the screen, the page covers what goes up under the clock. */
  val from: Float get() = if (dark) 0f else (high - up).coerceAtLeast(0).toFloat()

  /** And how much it does. There is nothing to be seen of that, as the picture has gone by then. */
  val covers: Float get() = if (dark) ((up - end) / soft + 1f).coerceIn(0f, 1f) else 1f

  /** Whether the clock stands on the picture. */
  val underClock: Boolean get() = up < high - clock / 2

  /** Whether the buttons at the top do. */
  val underBar: Boolean get() = if (dark) left > 0.5f else up < high - (clock + top) / 2

  /** The shade it throws on a light page. */
  fun DrawScope.hangs(ink: Color) = shade(Shades.hero, ink, Offset(0f, -up.toFloat()), Area(size.width, high.toFloat()), Corner.sheet.toPx())

  /** How far its words have gone up under what stays at the top, as [Bar] wants to know it. */
  val gone: Float get() = up - words + top + soft
}

/** For a picture that is [high]. Below the clock, a [bar] stays as well, if there is one. */
@Composable
internal fun rememberBanner(state: LazyGridState, high: Dp, bar: Dp = Dp.Hairline): Banner {
  val density = LocalDensity.current
  val clock = WindowInsets.statusBars.getTop(density)
  val dark = colours.dark
  // Who gets dizzy has told the phone
  val still = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
  return remember(state, high, bar, clock, density, dark, still) { with(density) { Banner(state, high.roundToPx(), clock, clock + bar.roundToPx(), dark, Space.l.toPx(), if (still) 0f else SLOWER) } }
}

/** So much more slowly than the page the picture goes up. */
private const val SLOWER = 0.3f

@Composable
internal fun Modifier.leavesAbove(banner: Banner): Modifier {
  val palette = colours
  return leavesAbove({ banner.from }, { banner.covers }, { if (!palette.dark) with(banner) { hangs(palette.drop) } }) { banner.top.toFloat() }
}

/** How the picture ends: on a dark page it turns into the light of the page, and on a light one it hangs over it with round corners. */
@Composable
internal fun Modifier.melts(banner: Banner): Modifier = if (colours.dark) {
  graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
    alpha = banner.left
  }.drawWithContent {
    drawContent()
    // The clock stays where it is, and its shade with it
    strip(Fade.clock, banner.up.toFloat(), size.height * 0.2f)
    drawRect(Fade.melts, blendMode = BlendMode.DstIn)
  }
} else {
  throws(Shades.hero, colours.drop, Radius.hero).clip(Radius.hero).drawWithContent {
    drawContent()
    strip(Fade.clock, banner.up.toFloat(), size.height * 0.2f)
  }
}

/** Goes around the picture itself, inside of what [melts]. */
internal fun Modifier.staysBehind(banner: Banner): Modifier = graphicsLayer { translationY = banner.behind }

/** Says that the clock stands on a picture, for as long as it does and the page is [front]. */
@Composable
internal fun ClockOnPicture(front: Boolean, now: () -> Boolean = { true }) {
  val yes by remember(now) { derivedStateOf(now) }
  val page = remember { Any() }
  LaunchedEffect(yes, front) { Film.cover(page, front && yes) }
  DisposableEffect(Unit) { onDispose { Film.cover(page, false) } }
}

/** A round button that stays at the top, first [over] a picture and then on the page. */
@Composable
internal fun Staying(icon: ImageVector, text: String, over: Boolean, onClick: () -> Unit) =
  Crossfade(over, animationSpec = tween(Motion.NORMAL), label = "ground") { on -> if (on) OnPicture(icon, text, onClick = onClick) else Round(icon, text, onClick = onClick) }
