package com.mira.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.semantics.Role
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch


/** How everything answers that can be pressed: a calm shade under a finger or a mouse, and a line around what a keyboard has reached. */
object Touched : IndicationNodeFactory {
  override fun create(interactionSource: InteractionSource): DelegatableNode = TouchedNode(interactionSource, Way.SHADE)

  override fun equals(other: Any?) = other === this

  override fun hashCode() = 1
}

/** How pictures and large buttons answer: they give way, as something soft does. It is only drawn, so a list of them costs nothing more. */
object Gives : IndicationNodeFactory {
  override fun create(interactionSource: InteractionSource): DelegatableNode = TouchedNode(interactionSource, Way.GIVES)

  override fun equals(other: Any?) = other === this

  override fun hashCode() = 2
}

/** How a row answers: its shade is round and a little smaller than the row, so that it fits on a card as well as on the page. */
object InRow : IndicationNodeFactory {
  override fun create(interactionSource: InteractionSource): DelegatableNode = TouchedNode(interactionSource, Way.ROW)

  override fun equals(other: Any?) = other === this

  override fun hashCode() = 3
}

private enum class Way { SHADE, GIVES, ROW }

/** For what gives way under a finger. Stands before the shape and the ground of the thing, so that those give way too. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.gives(enabled: Boolean = true, label: String? = null, role: Role? = Role.Button, holdLabel: String? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit): Modifier =
  combinedClickable(interactionSource = null, indication = Gives, enabled = enabled, onClickLabel = label, role = role, onLongClickLabel = holdLabel, onLongClick = onHold, onClick = onClick)

/** For rows. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.inRow(enabled: Boolean = true, label: String? = null, role: Role? = Role.Button, holdLabel: String? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit): Modifier =
  combinedClickable(interactionSource = null, indication = InRow, enabled = enabled, onClickLabel = label, role = role, onLongClickLabel = holdLabel, onLongClick = onHold, onClick = onClick)

private class TouchedNode(private val from: InteractionSource, private val way: Way) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private val press = Animatable(0f)
  private var over by mutableStateOf(false)
  private var reached by mutableStateOf(false)

  override fun onAttach() {
    coroutineScope.launch {
      var rising: Job? = null
      from.interactions.collect { now ->
        when (now) {
          is PressInteraction.Press -> rising = launch { press.animateTo(1f, Motion.firm()) }
          is PressInteraction.Release, is PressInteraction.Cancel -> {
            // In a list, a tap is over before it began. It is shown all the same
            val up = rising
            launch {
              up?.join()
              press.animateTo(0f, if (way == Way.GIVES) Motion.loose() else Motion.settle())
            }
          }
          is HoverInteraction.Enter -> over = true
          is HoverInteraction.Exit -> over = false
          is FocusInteraction.Focus -> reached = true
          is FocusInteraction.Unfocus -> reached = false
        }
      }
    }
  }

  override fun ContentDrawScope.draw() {
    val deep = press.value
    if (way == Way.GIVES) {
      if (deep == 0f) drawContent() else scale(1f - GIVES * deep) { this@draw.drawContent() }
    } else {
      val shade = deep.coerceIn(0f, 1f) * PRESSED + if (over) HOVERED else 0f
      if (shade > 0f) {
        if (way == Way.SHADE) {
          drawRect(Over.touched, alpha = shade)
        } else {
          val inset = Space.xs.toPx()
          drawRoundRect(Over.touched, Offset(inset, inset), Area(size.width - inset * 2, size.height - inset * 2), CornerRadius((Corner.control - Space.xs).toPx()), alpha = shade)
        }
      }
      drawContent()
    }
    if (!reached) return
    val palette = currentValueOf(LocalPalette)
    // One of the two can be seen on any ground, such as on the light button of a dark page
    line(palette.text, Size.ring.toPx() * 1.5f)
    line(palette.background, Size.ring.toPx() * 2.5f)
  }

  private fun ContentDrawScope.line(ink: Color, inset: Float) {
    val wide = size.width - inset * 2
    val high = size.height - inset * 2
    if (wide <= 0f || high <= 0f) return
    val round = abs(wide - high) < 1f && size.width <= Size.orbLarge.toPx() * 1.2f
    val corner = if (round) wide / 2 else minOf(minOf(wide, high) / 2, if (way == Way.ROW) Corner.control.toPx() else Space.l.toPx())
    drawRoundRect(ink, Offset(inset, inset), Area(wide, high), CornerRadius(corner), Stroke(Size.ring.toPx()))
  }
}

private const val PRESSED = 0.16f
private const val HOVERED = 0.1f

/** So much smaller it gets. */
private const val GIVES = 0.035f
