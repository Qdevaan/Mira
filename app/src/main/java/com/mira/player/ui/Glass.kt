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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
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
 * plays above it. These stand together, so the page is blurred once for all of them, and only as large as they are. That way the phone hardly
 * notices. Android can do that since 12. Before, they are almost solid.
 */

private val CLEAR = Build.VERSION.SDK_INT >= 31

/** What lies under the glass. */
@Stable
class Under {
  internal var layer: GraphicsLayer? = null
  internal var at = Offset.Zero

  /** The same, blurred, where a few panes stand together. */
  internal var shared: Blurred? = null
}

/** For a pane that nothing shines through. */
val Opaque = Under()

@Composable
fun rememberUnder(): Under = remember { Under() }

/** The page itself. It is drawn as always, and the glass draws the same once more. */
fun Modifier.under(what: Under): Modifier = if (CLEAR) this then UnderElement(what) else this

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

/** A part of the page, blurred. */
internal class Blurred {
  private var layer: GraphicsLayer? = null
  private var effect: RenderEffect? = null
  private var place = Rect.Zero

  fun from(context: GraphicsContext) {
    if (CLEAR) layer = context.createGraphicsLayer()
  }

  fun release(context: GraphicsContext) {
    layer?.let(context::releaseGraphicsLayer)
    layer = null
  }

  /** Whether all of that place is in it. */
  fun holds(other: Rect): Boolean =
    layer != null && other.left >= place.left - 1 && other.top >= place.top - 1 && other.right <= place.right + 1 && other.bottom <= place.bottom + 1

  /** [place] is counted from the corner of the window. */
  fun make(scope: DrawScope, under: Under, place: Rect, ground: Color) {
    val to = layer ?: return
    val below = under.layer ?: return
    this.place = place
    with(scope) {
      // What is near the edge outside belongs to the blur inside
      val more = MORE.toPx()
      to.renderEffect = effect ?: blur(BLUR.toPx() * SMALL).also { effect = it }
      to.record(IntSize(ceil((place.width + 2 * more) * SMALL).toInt(), ceil((place.height + 2 * more) * SMALL).toInt())) {
        drawRect(ground)
        scale(SMALL, SMALL, Offset.Zero) { translate(under.at.x - place.left + more, under.at.y - place.top + more) { drawLayer(below) } }
      }
    }
  }

  /** What belongs below the thing that stands [at] this place. */
  fun draw(scope: DrawScope, at: Offset) {
    val to = layer ?: return
    with(scope) {
      val more = MORE.toPx()
      translate(place.left - at.x - more, place.top - at.y - more) { scale(1 / SMALL, 1 / SMALL, Offset.Zero) { drawLayer(to) } }
    }
  }

  private fun blur(wide: Float): RenderEffect? {
    if (Build.VERSION.SDK_INT < 31) return null
    val soft = Effect.createBlurEffect(wide, wide, Shader.TileMode.CLAMP)
    return Effect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(MORE_COLOUR) }), soft).asComposeRenderEffect()
  }
}

/** Around a few panes that stand together: the page below all of them is blurred in one go. */
fun Modifier.gathers(under: Under, palette: Palette): Modifier = if (CLEAR) this then GathersElement(under, palette) else this

private data class GathersElement(val under: Under, val palette: Palette) : ModifierNodeElement<GathersNode>() {
  override fun create() = GathersNode(under, palette)

  override fun update(node: GathersNode) = node.now(under, palette)

  override fun InspectorInfo.inspectableProperties() {
    name = "gathers"
  }
}

private class GathersNode(private var under: Under, private var palette: Palette) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
  private val blurred = Blurred()
  private var at = Offset.Zero

  override fun onAttach() {
    blurred.from(requireGraphicsContext())
    under.shared = blurred
  }

  override fun onDetach() {
    if (under.shared === blurred) under.shared = null
    blurred.release(requireGraphicsContext())
  }

  fun now(under: Under, palette: Palette) {
    if (this.under !== under && this.under.shared === blurred) this.under.shared = null
    this.under = under
    this.palette = palette
    under.shared = blurred
    invalidateDraw()
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    val now = coordinates.positionInRoot()
    if (now == at) return
    at = now
    invalidateDraw()
  }

  override fun ContentDrawScope.draw() {
    blurred.make(this, under, Rect(at, size), palette.background)
    drawContent()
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
  /** For a pane that stands alone. */
  private var own: Blurred? = null
  private var at = Offset.Zero
  private val outline = Path()
  private var of = Area.Unspecified
  private var rim: Brush? = null

  override fun onDetach() {
    own?.release(requireGraphicsContext())
    own = null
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
    if (CLEAR && under.layer != null) {
      val place = Rect(at, size)
      val blurred = under.shared?.takeIf { it.holds(place) } ?: (own ?: Blurred().also {
        it.from(requireGraphicsContext())
        own = it
      }).also { it.make(this, under, place, palette.background) }
      clipPath(outline) { blurred.draw(this, at) }
      drawRoundRect(palette.glass, cornerRadius = round)
    } else {
      drawRoundRect(palette.sheet, cornerRadius = round, alpha = 0.97f)
    }
    drawContent()
    val hair = Size.hair.toPx()
    drawRoundRect(rim ?: Fade.rim(palette, size).also { rim = it }, Offset(hair / 2, hair / 2), Area(size.width - hair, size.height - hair), CornerRadius(round.x - hair / 2), style = Stroke(hair))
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
