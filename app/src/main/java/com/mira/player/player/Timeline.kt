package com.mira.player.player

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mira.player.ui.clock

/** A line in pieces, one for each chapter. */
@Composable
fun Timeline(
  positionMs: Long,
  durationMs: Long,
  chapters: List<Chapter>,
  dragging: Boolean,
  onDrag: (Long) -> Unit,
  onDrop: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val thickness by animateDpAsState(if (dragging) 10.dp else 5.dp, label = "thickness")
  val knob by animateDpAsState(if (dragging) 22.dp else 14.dp, label = "knob")
  val color = MaterialTheme.colorScheme.primary
  val duration by rememberUpdatedState(durationMs)
  val drag by rememberUpdatedState(onDrag)
  val drop by rememberUpdatedState(onDrop)

  Canvas(
    modifier.fillMaxWidth().height(40.dp)
      .semantics {
        contentDescription = "Timeline"
        stateDescription = "${clock(positionMs)} of ${clock(durationMs)}"
        progressBarRangeInfo = ProgressBarRangeInfo(positionMs.toFloat(), 0f..durationMs.coerceAtLeast(1).toFloat())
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
    val height = thickness.toPx()
    val top = (size.height - height) / 2
    val gap = 3.dp.toPx()
    val round = CornerRadius(height / 2)
    val part = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val here = part * size.width
    val starts = if (durationMs <= 0) listOf(0f) else
      (listOf(0f) + chapters.map { it.startMs.toFloat() / durationMs * size.width }.filter { it > gap * 2 && it < size.width - gap * 2 }).distinct().sorted()
    starts.forEachIndexed { index, from ->
      val to = (starts.getOrNull(index + 1)?.minus(gap)) ?: size.width
      if (to <= from) return@forEachIndexed
      drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(from, top), Size(to - from, height), round)
      val done = minOf(here, to)
      if (done > from) drawRoundRect(color, Offset(from, top), Size(done - from, height), round)
    }
    drawCircle(color, knob.toPx() / 2, Offset(here.coerceIn(knob.toPx() / 2, size.width - knob.toPx() / 2), size.height / 2))
  }
}

/** The picture, the time and the chapter at the place where the finger is. */
@Composable
fun PreviewCard(preview: Preview, visible: Boolean, withPicture: Boolean, aspect: Float, atMs: Long, durationMs: Long, chapter: String?, modifier: Modifier = Modifier) {
  // Tall videos get a tall picture, but not one that covers the screen
  val shape = aspect.coerceIn(0.5f, 2.4f)
  val height: Dp = if (shape < 1f) 150.dp else 108.dp
  val width: Dp = height * shape
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val part = if (durationMs > 0) (atMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val place = (maxWidth * part - width / 2).coerceIn(0.dp, (maxWidth - width).coerceAtLeast(0.dp))
    Column(
      Modifier.offset(x = place).width(width).alpha(if (visible) 1f else 0f),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
        modifier = Modifier.size(width, height).alpha(if (withPicture) 1f else 0f).clip(RoundedCornerShape(14.dp))
          .border(1.5.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
      )
      Column(
        Modifier.padding(top = 6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(clock(atMs), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        if (chapter != null) {
          Text(chapter, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}
