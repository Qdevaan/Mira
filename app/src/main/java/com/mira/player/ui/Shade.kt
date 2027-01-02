package com.mira.player.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect as Cells
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * What lies above the page throws a soft shade on it. Android's own shades are grey, hardly to be seen on most pages, and each of them costs
 * a layer. These are painted once, and as small as they can be, since nothing in them is sharp. Then they are only stretched: a card of a
 * thousand rows needs the same small picture as a button.
 */

/** Below everything that is drawn here. [ink] is what it is made of, and each of the [shades] says how much of it. */
fun Modifier.throws(shades: List<Shade>, ink: Color, shape: Shape): Modifier = this then ThrowsElement(shades, ink, shape)

private data class ThrowsElement(val shades: List<Shade>, val ink: Color, val shape: Shape) : ModifierNodeElement<ThrowsNode>() {
  override fun create() = ThrowsNode(this)

  override fun update(node: ThrowsNode) = node.now(this)

  override fun InspectorInfo.inspectableProperties() {
    name = "throws"
  }
}

private class ThrowsNode(private var what: ThrowsElement) : Modifier.Node(), DrawModifierNode {
  private var of = Area.Unspecified
  private var round = 0f

  fun now(new: ThrowsElement) {
    what = new
    of = Area.Unspecified
    invalidateDraw()
  }

  override fun ContentDrawScope.draw() {
    if (of != size) {
      // A page's large picture is only round below. Above it nobody sees any shade
      round = (what.shape.createOutline(size, layoutDirection, this) as? Outline.Rounded)?.roundRect?.bottomLeftCornerRadius?.x ?: 0f
      of = size
    }
    shade(what.shades, what.ink, Offset.Zero, size, round)
    drawContent()
  }
}

/** The shade of what is drawn at [at] next, and is as round as [round]. */
internal fun DrawScope.shade(shades: List<Shade>, ink: Color, at: Offset, area: Area, round: Float, alpha: Float = 1f) {
  if (area.width < 1f || area.height < 1f) return
  drawIntoCanvas { canvas ->
    shades.forEach { one -> Soft.draw(canvas.nativeCanvas, one.soft.toPx() / 2, ink.copy(alpha = (ink.alpha * one.much * alpha).coerceIn(0f, 1f)), at.x, at.y + one.below.toPx(), area, round) }
  }
}

/** Only for the thread that draws. */
private object Soft {
  /** How far a blur goes before nobody sees it any more, and how soft it is in the small pictures. */
  private const val FAR = 2.5f
  private const val FINE = 4f

  /** In the middle of a picture, where all points are alike. One of them is stretched, with one more on each side of it. */
  private const val PLAIN = 3

  private data class Kind(val wide: Int, val high: Int, val round: Int, val soft: Float)

  private val kept = LruCache<Kind, Bitmap>(48)
  private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
  private val from = Cells()
  private val to = RectF()

  /** Along one side: where the picture is cut, and where those cuts go. */
  private class Cuts(val cells: Int, val from: IntArray, val to: FloatArray)

  fun draw(canvas: Canvas, soft: Float, ink: Color, x: Float, y: Float, area: Area, round: Float) {
    if (ink.alpha <= 0f) return
    val small = minOf(1f, FINE / soft)
    val edge = ceil(FAR * soft * small).toInt().coerceAtLeast(1)
    val corner = (minOf(round, area.minDimension / 2) * small).roundToInt()
    val most = (edge + corner) * 2 + PLAIN
    val across = cuts(x, area.width, small, edge, most)
    val down = cuts(y, area.height, small, edge, most)
    val kind = Kind(across.cells, down.cells, corner, soft * small)
    val picture = kept.get(kind) ?: painted(kind, edge).also { kept.put(kind, it) }
    paint.color = ink.toArgb()
    for (row in 0 until down.from.size - 1) for (column in 0 until across.from.size - 1) {
      from.set(across.from[column], down.from[row], across.from[column + 1], down.from[row + 1])
      to.set(across.to[column], down.to[row], across.to[column + 1], down.to[row + 1])
      canvas.drawBitmap(picture, from, to, paint)
    }
  }

  private fun cuts(at: Float, long: Float, small: Float, edge: Int, most: Int): Cuts {
    val cells = (long * small).roundToInt().coerceAtLeast(1)
    if (cells <= most) {
      // All of it is round or soft, and so none of it can be stretched
      val each = long / cells
      return Cuts(cells, intArrayOf(0, cells + edge * 2), floatArrayOf(at - edge * each, at + long + edge * each))
    }
    val side = edge + most / 2
    val far = (most / 2) / small
    return Cuts(most, intArrayOf(0, side, side + 1, most + edge * 2), floatArrayOf(at - edge / small, at + far, at + long - far, at + long + edge / small))
  }

  private fun painted(kind: Kind, edge: Int): Bitmap {
    val picture = Bitmap.createBitmap(kind.wide + edge * 2, kind.high + edge * 2, Bitmap.Config.ALPHA_8)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    // Android counts a blur in another way
    val blur = (kind.soft - 0.5f) / 0.57735f
    if (blur > 0f) brush.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    Canvas(picture).drawRoundRect(edge.toFloat(), edge.toFloat(), (edge + kind.wide).toFloat(), (edge + kind.high).toFloat(), kind.round.toFloat(), kind.round.toFloat(), brush)
    return picture
  }
}
