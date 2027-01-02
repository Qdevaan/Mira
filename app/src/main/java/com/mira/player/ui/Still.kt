package com.mira.player.ui

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.mira.player.data.Seen
import com.mira.player.data.Video
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/*
 * The picture of a video, with what stands on it. All of that is drawn in one go by a single piece, and not put together from six: a wall of
 * thousands of them then moves as if there were nothing on it. The picture is fetched once the piece is there, and given up when it goes.
 */

/** Measures the few letters on pictures. One for the whole app, because most of them are the same again and again. */
internal val LocalLetters = staticCompositionLocalOf<TextMeasurer?> { null }

@Composable
internal fun rememberLetters(): TextMeasurer = rememberTextMeasurer(cacheSize = 96)

/** What is written on a picture. */
enum class Marks { NONE, TIME, ALL }

/** [seen] says how far one has come. [words] is what stands beside that, such as how long is left. */
@Composable
fun Still(video: Video, modifier: Modifier = Modifier, seen: Seen? = null, cut: Cut = Cut.SMALL, corner: Dp = Corner.art, marks: Marks = Marks.NONE, words: String = "") {
  val duration = video.durationMs.takeIf { it > 0 } ?: seen?.durationMs ?: 0
  val begun = seen?.begun == true
  val text = when {
    marks == Marks.NONE -> ""
    begun -> words
    duration > 0 -> clock(duration)
    else -> ""
  }
  Spacer(modifier.then(StillElement(video, cut, corner, text, if (begun && marks != Marks.NONE) seen.part else -1f, marks == Marks.ALL || begun, Type.caption.strong.atMost(1.3f), colours)))
}

private data class StillElement(
  val video: Video, val cut: Cut, val corner: Dp, val text: String, val part: Float, val chip: Boolean, val style: TextStyle, val palette: Palette,
) : ModifierNodeElement<StillNode>() {
  override fun create() = StillNode(this)

  override fun update(node: StillNode) = node.now(this)

  override fun InspectorInfo.inspectableProperties() {
    name = "still"
  }
}

private val triangle: Path by lazy { PathParser().parsePathString("M5.9 5.61c0-1.72 1.86-2.8 3.36-1.95l11.06 6.4c1.5.87 1.5 3.03 0 3.9L9.26 20.35c-1.5.87-3.36-.22-3.36-1.95z").toPath() }

private class StillNode(private var what: StillElement) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private var picture: android.graphics.Bitmap? = null
  private var brush: ShaderBrush? = null
  private var of = Area.Unspecified
  private var letters: TextLayoutResult? = null
  private val there = Animatable(1f)
  private var load: Job? = null

  override fun onAttach() = fetch()

  override fun onDetach() {
    picture = null
    brush = null
  }

  fun now(new: StillElement) {
    val other = new.video.key != what.video.key || new.cut != what.cut
    if (new.text != what.text || new.style != what.style) letters = null
    what = new
    if (other) fetch()
    invalidateDraw()
  }

  private fun fetch() {
    load?.cancel()
    val video = what.video
    val cut = what.cut
    take(Thumbs.now(video, cut))
    if (Thumbs.has(video, cut) && !video.web) return
    load = coroutineScope.launch {
      val context = currentValueOf(LocalContext)
      // Only of what is on the internet there is another one later
      Thumbs.turn(video).collect {
        Thumbs.now(video, cut)?.takeIf { it !== picture }?.let(::take)
        if (Thumbs.has(video, cut)) return@collect
        // The small one is there much sooner
        if (cut != Cut.SMALL && picture == null) Thumbs.of(context, video)?.let { show(it) }
        Thumbs.of(context, video, cut)?.let { show(it) }
      }
    }
  }

  private fun take(new: android.graphics.Bitmap?) {
    picture = new
    brush = null
    invalidateDraw()
  }

  /** Comes in softly where it had to be fetched, and is simply there where it was seen before. */
  private suspend fun show(new: android.graphics.Bitmap) {
    val first = picture == null
    take(new)
    if (!first) return
    there.snapTo(0f)
    there.animateTo(1f, tween(Motion.NORMAL))
  }

  /** Fills the place, and what is too much at the sides is not drawn. */
  private fun brushOf(picture: android.graphics.Bitmap, size: Area): ShaderBrush {
    brush?.let { if (of == size) return it }
    val part = maxOf(size.width / picture.width, size.height / picture.height)
    val shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply {
      setScale(part, part)
      postTranslate((size.width - picture.width * part) / 2, (size.height - picture.height * part) * if (picture.height > picture.width) 0.38f else 0.5f)
    })
    of = size
    return ShaderBrush(shader).also { brush = it }
  }

  override fun ContentDrawScope.draw() {
    val round = CornerRadius(what.corner.toPx())
    val palette = what.palette
    val now = picture
    if (now == null || there.value < 1f) {
      drawRoundRect(palette.high, cornerRadius = round)
      if (now == null) sign(palette)
    }
    if (now != null) drawRoundRect(brushOf(now, size), cornerRadius = round, alpha = there.value)
    if (what.corner > Dp.Hairline) {
      val hair = Size.hair.toPx()
      drawRoundRect(Over.rim, Offset(hair / 2, hair / 2), Area(size.width - hair, size.height - hair), CornerRadius(round.x - hair / 2), Stroke(hair))
    }
    if (what.part >= 0f) far(round) else if (what.text.isNotEmpty()) time()
    drawContent()
  }

  private fun ContentDrawScope.sign(palette: Palette) {
    val side = minOf(size.minDimension * 0.24f, Size.iconLarge.toPx())
    translate((size.width - side) / 2, (size.height - side) / 2) { scale(side / 24f, Offset.Zero) { drawPath(triangle, palette.faint) } }
  }

  private fun lettersOf(): TextLayoutResult? {
    letters?.let { return it }
    if (what.text.isEmpty()) return null
    return currentValueOf(LocalLetters)?.measure(what.text, what.style, softWrap = false, maxLines = 1).also { letters = it }
  }

  /** How long it is, in the corner. */
  private fun ContentDrawScope.time() {
    val text = lettersOf() ?: return
    val mirrored = currentValueOf(LocalLayoutDirection) == LayoutDirection.Rtl
    val beside = (Space.xs * 1.5f).toPx()
    val above = (Space.xs / 2).toPx()
    val wide = text.size.width + beside * 2
    val high = text.size.height + above * 2
    val edge = Space.s.toPx()
    val x = if (mirrored) edge else size.width - edge - wide
    val y = size.height - edge - high
    if (what.chip) drawRoundRect(Over.bar, Offset(x, y), Area(wide, high), CornerRadius(Corner.mark.toPx())) else strip(Fade.foot, size.height * 0.55f, size.height * 0.45f, CornerRadius(what.corner.toPx()))
    drawText(text, Over.text, Offset(x + beside, y + above))
  }

  /** How far one has come: the sign, a short line, and how long is left. */
  private fun ContentDrawScope.far(round: CornerRadius) {
    val mirrored = currentValueOf(LocalLayoutDirection) == LayoutDirection.Rtl
    val edge = minOf(Space.m.toPx(), size.height * 0.11f)
    val high = minOf(size.height, Space.xxl.toPx() * 2)
    // As round below as the picture, and above nothing can be seen of it
    strip(Fade.foot, size.height - high, high, round)
    val line = Size.progress.toPx()
    val text = lettersOf()
    val side = if (text != null) text.size.height * 0.62f else line * 2
    val middle = size.height - edge - maxOf(side, line) / 2 - (Space.xs / 2).toPx()
    var x = edge
    fun place(from: Float, wide: Float) = if (mirrored) size.width - from - wide else from
    if (text != null) {
      translate(place(x, side), middle - side / 2) { scale(side / 24f, Offset.Zero) { drawPath(triangle, Over.text) } }
      x += side + Space.s.toPx()
    }
    val wide = if (text != null) minOf(Size.glance.toPx(), size.width - x - edge) else size.width - edge * 2
    val end = CornerRadius(line / 2)
    drawRoundRect(Over.rest, Offset(place(x, wide), middle - line / 2), Area(wide, line), end)
    val done = (wide * what.part.coerceIn(0f, 1f)).coerceAtLeast(line)
    drawRoundRect(Over.text, Offset(place(x, done), middle - line / 2), Area(done, line), end)
    x += wide + Space.s.toPx()
    if (text != null && x + text.size.width <= size.width - edge / 2) drawText(text, Over.text, Offset(place(x, text.size.width.toFloat()), middle - text.size.height / 2f))
  }
}
