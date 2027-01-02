package com.mira.player.player

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mira.player.tr
import com.mira.player.ui.Fade
import com.mira.player.ui.Motion
import com.mira.player.ui.Over
import com.mira.player.ui.Radius
import com.mira.player.ui.Size as Sizes
import com.mira.player.ui.Space
import com.mira.player.ui.Type
import com.mira.player.ui.atMost
import com.mira.player.ui.clock
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop


/**
 * A line in pieces, one for each chapter. It gets thick under a finger, and needs no knob for that. Where it is comes as a question, which is
 * only asked while the line is drawn: so nothing else has to be made anew while a video goes on, or a finger moves.
 */
@Composable
fun Timeline(
  positionMs: () -> Long,
  durationMs: Long,
  chapters: List<Chapter>,
  dragging: Boolean,
  /** Until where it is already here, for what comes over the internet or from a PC. */
  loadedMs: () -> Long?,
  onDrag: (Long) -> Unit,
  onDrop: (Long) -> Unit,
  modifier: Modifier = Modifier,
  ink: Color = Over.text,
  /** What is still to come. */
  rest: Color = Over.rest,
  /** How thick it is while nobody touches it. */
  high: Dp = Sizes.line,
) {
  val thickness = animateDpAsState(if (dragging) Sizes.lineHeld else high, Motion.spring(), label = "thickness")
  val haptic = LocalHapticFeedback.current
  val position by rememberUpdatedState(positionMs)
  val duration by rememberUpdatedState(durationMs)
  val drag by rememberUpdatedState(onDrag)
  val drop by rememberUpdatedState(onDrop)
  // A finger feels where a chapter begins
  if (dragging) LaunchedEffect(chapters) { snapshotFlow { Chapter.at(chapters, position()) }.drop(1).collect { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) } }
  val starts = remember(chapters, durationMs) { if (durationMs <= 0) listOf(0f) else (listOf(0f) + chapters.map { it.startMs.toFloat() / durationMs }).filter { it in 0f..1f }.distinct().sorted() }

  Canvas(
    modifier.fillMaxWidth().height(Sizes.touch)
      .semantics {
        contentDescription = tr("Timeline")
        stateDescription = "${clock(position())} / ${clock(durationMs)}"
        progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat(), 0f..durationMs.coerceAtLeast(1).toFloat())
        setProgress {
          onDrop(it.toLong())
          true
        }
      }
      .pointerInput(Unit) {
        awaitEachGesture {
          fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).toDouble().times(duration).toLong()
          val down = awaitFirstDown()
          down.consume()
          var x = down.position.x
          if (duration <= 0) return@awaitEachGesture
          drag(at(x))
          while (true) {
            val finger = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!finger.pressed) break
            if (finger.position.x != x) {
              x = finger.position.x
              drag(at(x))
            }
            finger.consume()
          }
          drop(at(x))
        }
      },
  ) {
    val height = thickness.value.toPx()
    val top = (size.height - height) / 2
    val round = CornerRadius(height / 2)
    val gap = Sizes.cut.toPx()
    val here = if (durationMs > 0) (positionMs().toFloat() / durationMs).coerceIn(0f, 1f) * size.width else 0f
    val ready = loadedMs()?.takeIf { durationMs > 0 }?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) * size.width } ?: 0f
    var from = 0f
    var index = 0
    while (index < starts.size) {
      // Chapters that are shorter than the gap between them are left out
      var next = index + 1
      while (next < starts.size && starts[next] * size.width < from + gap * 2) next++
      val end = starts.getOrNull(next)?.times(size.width)?.takeIf { it < size.width - gap * 2 }
      if (end == null) next = starts.size
      val to = end?.minus(gap) ?: size.width
      drawRoundRect(rest, Offset(from, top), Size(to - from, height), round)
      if (ready > from) drawRoundRect(Over.loaded, Offset(from, top), Size(minOf(ready, to) - from, height), round)
      if (here > from) drawRoundRect(ink, Offset(from, top), Size(minOf(here, to) - from, height), round)
      from = end ?: size.width
      index = next
    }
  }
}

/**
 * The picture at the place where the finger is, with its time and its chapter on it. It fills the screen it is on, and puts itself above
 * [line], the place of the timeline, without leaving the screen by more than [side].
 */
@Composable
internal fun PreviewCard(
  preview: Preview, visible: Boolean, withPicture: Boolean, aspect: Float, atMs: () -> Long, durationMs: Long, line: () -> Rect, side: Dp, chapter: () -> String?, modifier: Modifier = Modifier,
) {
  // Tall videos get a tall picture, but not one that covers the screen
  val shape = aspect.coerceIn(0.5f, 2.4f)
  val height: Dp = if (shape < 1f) Sizes.preview else Sizes.preview / shape
  val width: Dp = height * shape
  val there by animateFloatAsState(if (visible) 1f else 0f, tween(Motion.QUICK), label = "preview")
  Box(
    modifier.fillMaxSize().layout { card, room ->
      val whole = card.measure(Constraints())
      layout(room.maxWidth, room.maxHeight) {
        val part = if (durationMs > 0) (atMs().toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val below = line()
        val keep = side.roundToPx()
        val x = (below.left + below.width * part - whole.width / 2f).roundToInt().coerceIn(keep, (room.maxWidth - whole.width - keep).coerceAtLeast(keep))
        whole.place(x, (below.top.roundToInt() - whole.height - Space.m.roundToPx()).coerceAtLeast(0))
      }
    }.graphicsLayer { alpha = there },
  ) {
    Box(Modifier.size(width, height).clip(Radius.art).background(Over.ground)) {
      // Always there, because a picture can only be drawn where there is a place for it
      AndroidView(
        factory = { context ->
          TextureView(context).apply {
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
              private var surface: Surface? = null

              override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                surface = Surface(texture).also { preview.attach(it, width, height) }
              }

              override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = preview.resize(width, height)

              override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                surface?.let { preview.detach(it) { texture.release() } }
                surface = null
                return false
              }

              override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
            }
          }
        },
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (withPicture) 1f else 0f },
      )
      Column(Modifier.fillMaxSize().background(Fade.foot).border(Sizes.hair, Over.edge, Radius.art).padding(Space.m), Arrangement.spacedBy(Space.xs / 2, Alignment.Bottom)) {
        Text(remember { derivedStateOf { clock(atMs()) } }.value, color = Over.text, style = Type.title.atMost(1.3f), maxLines = 1)
        val ask by rememberUpdatedState(chapter)
        val name = remember { derivedStateOf { ask() } }.value
        if (name != null) Text(name, color = Over.text, style = Type.caption.atMost(1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}
