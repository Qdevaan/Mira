package com.mira.player.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as Effect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/*
 * What floats at the bottom is of glass: the page shines through it, blurred and with more colour. Only the bar, the search beside it and what
 * plays above it, and only as large as they are, so that the phone hardly notices. Android can do that since 12. Before, they are almost solid.
 */

private val CLEAR = Build.VERSION.SDK_INT >= 31

/** What lies under the glass. */
@Stable
class Under {
  internal var layer: GraphicsLayer? = null
  internal var at = Offset.Zero
}

@Composable
fun rememberUnder(): Under = remember { Under() }

/** The page itself. It is drawn as always, and the glass draws the same once more. */
fun Modifier.under(what: Under): Modifier = if (CLEAR && !Off.has("glass")) this then UnderElement(what) else this

private data class UnderElement(val under: Under) : ModifierNodeElement<UnderNode>() {
  override fun create() = UnderNode(under)

  override fun update(node: UnderNode) = node.now(under)

  override fun InspectorInfo.inspectableProperties() {
    name = "under"
  }
}

private class UnderNode(private var under: Under) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
  private var layer: GraphicsLayer? = null

  override fun onAttach() {
    layer = requireGraphicsContext().createGraphicsLayer().also { under.layer = it }
  }

  override fun onDetach() {
    layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
    layer = null
    under.layer = null
  }

  fun now(new: Under) {
    under = new
    new.layer = layer
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    under.at = coordinates.positionInRoot()
  }

  override fun ContentDrawScope.draw() {
    val to = layer ?: return drawContent()
    to.record { this@draw.drawContent() }
    drawLayer(to)
  }
}

/** A pane over what is [under] it, with a rim where the light falls on its edge. [corner] is how round it is, and as round as it can be where that is more. */
fun Modifier.glass(under: Under, palette: Palette, corner: Dp): Modifier = this then GlassElement(under, palette, corner)

private data class GlassElement(val under: Under, val palette: Palette, val corner: Dp) : ModifierNodeElement<GlassNode>() {
  override fun create() = GlassNode(under, palette, corner)

  override fun update(node: GlassNode) = node.now(under, palette, corner)

  override fun InspectorInfo.inspectableProperties() {
    name = "glass"
  }
}

private class GlassNode(private var under: Under, private var palette: Palette, private var corner: Dp) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
  private var pane: GraphicsLayer? = null
  private var effect: RenderEffect? = null
  private var at = Offset.Zero
  private val outline = Path()
  private var of = Area.Unspecified
  private var rim: Brush? = null

  override fun onAttach() {
    if (CLEAR && !Off.has("glass")) pane = requireGraphicsContext().createGraphicsLayer()
  }

  override fun onDetach() {
    pane?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
    pane = null
  }

  fun now(under: Under, palette: Palette, corner: Dp) {
    this.under = under
    this.palette = palette
    this.corner = corner
    of = Area.Unspecified
    invalidateDraw()
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    val now = coordinates.positionInRoot()
    if (now == at) return
    at = now
    invalidateDraw()
  }

  override fun ContentDrawScope.draw() {
    val round = CornerRadius(minOf(corner.toPx(), size.minDimension / 2))
    if (of != size) {
      outline.reset()
      outline.addRoundRect(RoundRect(0f, 0f, size.width, size.height, round))
      of = size
      rim = null
    }
    val below = under.layer
    val to = pane
    if (Build.VERSION.SDK_INT >= 31 && below != null && to != null) {
      // What is near the edge outside belongs to the blur inside
      val more = MORE.toPx()
      to.renderEffect = if (Off.has("blur")) null else effect ?: blur(BLUR.toPx() * SMALL).also { effect = it }
      to.record(IntSize(ceil((size.width + 2 * more) * SMALL).toInt(), ceil((size.height + 2 * more) * SMALL).toInt())) {
        drawRect(palette.background)
        scale(SMALL, SMALL, Offset.Zero) { translate(under.at.x - at.x + more, under.at.y - at.y + more) { drawLayer(below) } }
      }
      if (Off.has("clip")) translate(-more, -more) { scale(1 / SMALL, 1 / SMALL, Offset.Zero) { drawLayer(to) } } else clipPath(outline) { translate(-more, -more) { scale(1 / SMALL, 1 / SMALL, Offset.Zero) { drawLayer(to) } } }
      drawRoundRect(palette.glass, cornerRadius = round)
    } else {
      drawRoundRect(palette.sheet, cornerRadius = round, alpha = 0.97f)
    }
    drawContent()
    val hair = Size.hair.toPx()
    drawRoundRect(rim ?: Fade.rim(palette, size).also { rim = it }, Offset(hair / 2, hair / 2), Area(size.width - hair, size.height - hair), CornerRadius(round.x - hair / 2), style = Stroke(hair))
  }

  private fun blur(wide: Float): RenderEffect? {
    if (Build.VERSION.SDK_INT < 31) return null
    val soft = Effect.createBlurEffect(wide, wide, Shader.TileMode.CLAMP)
    if (Off.has("colour")) return soft.asComposeRenderEffect()
    return Effect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(MORE_COLOUR) }), soft).asComposeRenderEffect()
  }
}

/** Android counts a blur in another way: this is one of 24 dp. */
private val BLUR = 41.dp
private val MORE = 48.dp

/** What is blurred may be as small as this before. Nobody can see it, and the phone has a sixteenth of the work with every picture. */
private const val SMALL = 0.25f
private const val MORE_COLOUR = 1.7f

/**
 * A pane on a video. What is below it can't be blurred there, since the phone's video chip draws that, and so the pane is darker instead.
 * As round as it can be, or [corner].
 */
fun Modifier.pane(ground: Color = Over.glass, shape: Shape = Radius.play, corner: Dp = Size.orbLarge): Modifier = rim(Over.edge, Over.rim, corner).clip(shape).background(ground)

/** The same rim around something that isn't of glass, such as the buttons on a video. */
fun Modifier.rim(bright: Color, dim: Color, corner: Dp): Modifier = drawWithCache {
  val hair = Size.hair.toPx()
  val round = CornerRadius(minOf(corner.toPx(), size.minDimension / 2) - hair / 2)
  val brush = Fade.rim(bright, dim, size)
  val inner = Area((size.width - hair).coerceAtLeast(0f), (size.height - hair).coerceAtLeast(0f))
  onDrawWithContent {
    drawContent()
    drawRoundRect(brush, Offset(hair / 2, hair / 2), inner, round, style = Stroke(hair))
  }
}
