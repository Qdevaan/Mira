package com.mira.player.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp


/** Belongs on a card, together with those above and below that do too. [indent] is where its words begin, and so the line above it. */
private class OnCard(val indent: Dp) : ParentDataModifier {
  override fun Density.modifyParentData(parentData: Any?) = this@OnCard
}

internal fun Modifier.onCard(indent: Dp = Space.l): Modifier = this then OnCard(indent)

private object Between : ParentDataModifier {
  override fun Density.modifyParentData(parentData: Any?) = this@Between
}

/** Ends a card, so that the next row begins another one. */
@Composable
fun Apart() = Spacer(Between)

/** One card: from where to where, and the lines between its rows, each with where it begins. */
private class Card(val top: Int, var bottom: Int, val lines: ArrayList<Pair<Int, Int>> = ArrayList())

/**
 * One thing below the other. Rows that follow each other lie on a card together, and everything else stands free. So a page only says what is
 * on it, and never where a card begins.
 * [edge] is how far a card stands from the side, and [margin] how far the rest does, where that has none of its own.
 */
@Composable
fun Grouped(modifier: Modifier = Modifier, edge: Dp = LocalEdge.current, margin: Dp = Dp.Hairline, gap: Dp = Space.s, content: @Composable () -> Unit) {
  var cards by remember { mutableStateOf(emptyList<Card>()) }
  val palette = colours
  // A sheet is a card already
  val flat = LocalFlat.current
  Layout(
    { CompositionLocalProvider(LocalOnCard provides true, content) },
    modifier.drawWithContent {
      if (cards.isEmpty() || flat) return@drawWithContent drawContent()
      val side = edge.toPx()
      val round = CornerRadius(ROUND.toPx())
      val wide = size.width - side * 2
      // A finger's shade ends where the card ends
      val whole = Path()
      var free = 0f
      cards.forEach { card ->
        val high = (card.bottom - card.top).toFloat()
        val at = Offset(side, card.top.toFloat())
        val hair = Size.hair.toPx()
        // On a light page it is the shade that lifts it, and on a dark one its edge
        if (!palette.dark) drawRoundRect(palette.drop, at + Offset(0f, hair), Area(wide, high), round, alpha = 0.5f)
        drawRoundRect(palette.raised, at, Area(wide, high), round)
        if (palette.dark) drawRoundRect(palette.hair, at + Offset(hair / 2, hair / 2), Area(wide - hair, high - hair), CornerRadius(round.x - hair / 2), Stroke(hair))
        whole.addRect(Rect(0f, free, size.width, card.top.toFloat()))
        whole.addRoundRect(RoundRect(Rect(Offset(side, card.top.toFloat()), Area(wide, high)), round))
        free = card.bottom.toFloat()
      }
      whole.addRect(Rect(0f, free, size.width, size.height + 1f))
      clipPath(whole) { this@drawWithContent.drawContent() }
      val turned = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
      val end = Space.l.toPx()
      cards.forEach { card ->
        card.lines.forEach { (y, indent) ->
          val from = side + indent
          val long = size.width - from - side - end
          drawRect(palette.hair, Offset(if (turned) side + end else from, y.toFloat()), Area(long, Size.hair.toPx()))
        }
      }
    },
  ) { all, room ->
    val side = edge.roundToPx()
    val free = margin.roundToPx()
    val between = gap.roundToPx()
    val wide = room.maxWidth
    val made = ArrayList<Card>()
    var y = 0
    var on = false
    val placed = all.map { one ->
      if (one.parentData === Between) {
        if (on) y += between
        on = false
      }
      val card = one.parentData as? OnCard
      val inset = if (card != null) side else free
      val part = one.measure(Constraints(minWidth = if (card != null) (wide - inset * 2).coerceAtLeast(0) else 0, maxWidth = (wide - inset * 2).coerceAtLeast(0)))
      // What is not there right now makes no gap, such as the answers of a closed list
      if (part.height > 0) {
        if (card != null) {
          val last = made.lastOrNull()
          if (on && last != null) {
            last.lines += y to card.indent.roundToPx()
            last.bottom = y + part.height
          } else {
            if (y > 0) y += between
            made += Card(y, y + part.height)
          }
        } else if (on) {
          y += between
        }
        on = card != null
      }
      Triple(part, inset, y).also { y += part.height }
    }
    if (on) y += between
    layout(wide, y) {
      if (cards.size != made.size || cards.zip(made).any { (a, b) -> a.top != b.top || a.bottom != b.bottom || a.lines != b.lines }) cards = made
      placed.forEach { (part, inset, at) -> part.placeRelative(inset, at) }
    }
  }
}

/** One thing on a card of its own, wherever it stands. */
@Composable
fun OnItsCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Grouped(modifier, content = content)

private val ROUND = Corner.control
