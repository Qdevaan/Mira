package com.mira.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.mira.player.loading.Downloads


/*
 * How a download is doing: a ring for how far it is, and a curve for how fast it was.
 */

/** How far a download is, around what one can do with it. Below zero nobody knows, and the ring turns. */
@Composable
internal fun Ring(part: Float, icon: ImageVector, text: String, going: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val palette = colours
  val far by animateFloatAsState(part.coerceIn(0f, 1f), tween(Motion.GLIDE, easing = LinearEasing), label = "far")
  val turn = if (part < 0f) rememberInfiniteTransition(label = "turns").animateFloat(0f, 360f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "turn") else null
  Box(
    modifier.magnetic().size(Size.touch).clip(Radius.play).clickable(role = Role.Button, onClick = onClick).drawBehind {
      val line = Size.circleLine.toPx()
      val side = Size.circle.toPx() - line
      val at = Offset((size.width - side) / 2, (size.height - side) / 2)
      drawCircle(palette.track, side / 2, style = Stroke(line))
      val ink = if (going) palette.accent else palette.muted
      if (turn != null) drawArc(ink, turn.value, 90f, false, at, Area(side, side), style = Stroke(line, cap = StrokeCap.Round))
      if (turn == null && far > 0f) drawArc(ink, -90f, 360f * far, false, at, Area(side, side), style = Stroke(line, cap = StrokeCap.Round))
    },
    contentAlignment = Alignment.Center,
  ) { Icon(icon, text, Modifier.size(Size.inButton), tint = palette.text) }
}

/** So many of the last speeds fill the width at first. Later it is all that is remembered. */
private const val FIRST = 12

/** How fast it was in the last half minute, in bytes per second. It moves on evenly, although there is something new only twice a second. */
@Composable
internal fun Curve(past: List<Long>, modifier: Modifier = Modifier) {
  val palette = colours
  val slide = remember { Animatable(1f) }
  LaunchedEffect(past) {
    slide.snapTo(0f)
    slide.animateTo(1f, tween(Motion.GLIDE, easing = LinearEasing))
  }
  val most by animateFloatAsState((past.maxOrNull() ?: 0L).coerceAtLeast(1L) * 1.2f, tween(Motion.GLIDE), label = "most")
  val many by animateFloatAsState(past.size.coerceIn(FIRST, Downloads.PAST).toFloat(), tween(Motion.GLIDE, easing = LinearEasing), label = "many")
  val line = remember { Path() }
  val density = LocalDensity.current
  val begins = remember(density) { Fade.begins(with(density) { Size.touch.toPx() }) }
  Canvas(modifier.fillMaxWidth().height(Size.curve).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.clearAndSetSemantics { }) {
    if (past.size < 2) return@Canvas
    val wide = Size.ring.toPx()
    val step = size.width / (many - 1)
    val high = size.height - wide * 2
    // Two beyond the left edge, so that the line goes on there
    val some = past.takeLast(many.toInt() + 3)
    fun x(n: Int) = size.width - (some.size - 1 - n) * step + step * (1f - slide.value)
    fun y(n: Int) = wide + high * (1f - some[n.coerceIn(0, some.size - 1)] / most).coerceIn(0f, 1f)
    line.reset()
    line.moveTo(x(0), y(0))
    for (n in 0 until some.size - 1) {
      line.cubicTo(x(n) + step / 3, y(n) + (y(n + 1) - y(n - 1)) / 6, x(n + 1) - step / 3, y(n + 1) - (y(n + 2) - y(n)) / 6, x(n + 1), y(n + 1))
    }
    clipRect {
      drawPath(line, palette.accent, style = Stroke(wide * 1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round))
      line.lineTo(x(some.size - 1), size.height)
      line.lineTo(x(0), size.height)
      line.close()
      drawPath(line, Fade.below(palette.accent))
    }
    translate(x(0).coerceAtLeast(0f)) { drawRect(begins, Offset(-size.width, 0f), Area(size.width * 2, size.height), blendMode = BlendMode.DstIn) }
  }
}
