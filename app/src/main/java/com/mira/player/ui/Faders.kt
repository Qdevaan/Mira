package com.mira.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import com.mira.player.held
import com.mira.player.listed
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Values side by side, each with a knob that goes up and down, and one line through all of them. Only a finger that comes down at a knob moves
 * it. Everywhere else it scrolls the page, so that nothing changes by accident.
 */
@Composable
internal fun Faders(values: List<Int>, range: IntRange, names: List<Pair<String, String>>, text: (Int) -> String, modifier: Modifier = Modifier, onChange: (Int, Int) -> Unit) {
  val palette = colours
  val now by rememberUpdatedState(values)
  val change by rememberUpdatedState(onChange)
  val haptic = LocalHapticFeedback.current
  val places = values.map { value -> animateFloatAsState((value - range.first).toFloat() / (range.last - range.first), Motion.settle(), label = "knob") }
  val line = remember { Path() }
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
    Row(Modifier.fillMaxWidth()) {
      values.forEach { value -> Text(held(text(value)), Modifier.weight(1f), style = Type.caption.strong.atMost(1.2f), color = if (value == 0) palette.muted else palette.text, textAlign = TextAlign.Center, maxLines = 1) }
    }
    Box(Modifier.fillMaxWidth().height(Size.level)) {
      Canvas(Modifier.fillMaxSize()) {
        val knob = Size.knob.toPx() / 2
        val high = size.height - knob * 2
        val wide = size.width / values.size
        fun x(n: Int) = wide * (n + 0.5f)
        fun y(n: Int) = knob + high * (1f - places[n].value)
        line.reset()
        line.moveTo(0f, y(0))
        line.lineTo(x(0), y(0))
        for (n in 1 until values.size) line.cubicTo((x(n - 1) + x(n)) / 2, y(n - 1), (x(n - 1) + x(n)) / 2, y(n), x(n), y(n))
        line.lineTo(size.width, y(values.size - 1))
        // The middle changes nothing
        val rest = knob + high * (1f - (0f - range.first) / (range.last - range.first))
        drawLine(palette.hair, Offset(0f, rest), Offset(size.width, rest), Size.hair.toPx())
        values.indices.forEach { n -> drawLine(palette.track, Offset(x(n), 0f), Offset(x(n), size.height), Size.progress.toPx(), StrokeCap.Round, alpha = 0.5f) }
        drawPath(line, palette.accent, style = Stroke(Size.ring.toPx(), cap = StrokeCap.Round))
        line.lineTo(size.width, size.height)
        line.lineTo(0f, size.height)
        line.close()
        drawPath(line, Fade.below(palette.accent), alpha = 0.6f)
        values.indices.forEach { n ->
          drawCircle(Over.ground, knob + Size.hair.toPx(), Offset(x(n), y(n) + Size.hair.toPx()), alpha = 0.16f)
          drawCircle(Over.text, knob, Offset(x(n), y(n)))
        }
      }
      Row(Modifier.fillMaxSize()) {
        values.forEachIndexed { n, value ->
          val name = listOf(names[n].second, names[n].first).listed()
          Spacer(
            Modifier.weight(1f).fillMaxHeight().semantics {
              contentDescription = name
              stateDescription = text(value)
              progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
              setProgress {
                onChange(n, it.roundToInt().coerceIn(range))
                true
              }
            }.pointerInput(n, range) {
              val knob = Size.knob.toPx() / 2
              fun to(y: Float) {
                val part = 1f - ((y - knob) / (size.height - knob * 2)).coerceIn(0f, 1f)
                val at = (range.first + part * (range.last - range.first)).roundToInt()
                // It rests in the middle, which one feels
                val new = if (at in -1..1) 0 else at
                if (new == now[n]) return
                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                change(n, new)
              }
              awaitEachGesture {
                val down = awaitFirstDown()
                val at = knob + (size.height - knob * 2) * (1f - (now[n] - range.first).toFloat() / (range.last - range.first))
                if (abs(down.position.y - at) <= Size.touch.toPx() / 2) {
                  val from = at - down.position.y
                  drag(down.id) {
                    it.consume()
                    to(it.position.y + from)
                  }
                } else {
                  waitForUpOrCancellation()?.let { to(it.position.y) }
                }
              }
            },
          )
        }
      }
    }
    Row(Modifier.fillMaxWidth()) { names.forEach { (short, _) -> Text(held(short), Modifier.weight(1f), style = Type.caption.atMost(1.2f), color = palette.muted, textAlign = TextAlign.Center, maxLines = 1) } }
  }
}
