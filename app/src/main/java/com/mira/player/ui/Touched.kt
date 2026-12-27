package com.mira.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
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
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How everything answers that can be pressed: a calm shade under a finger or a mouse, and a line around what a keyboard has reached. */
object Touched : IndicationNodeFactory {
  override fun create(interactionSource: InteractionSource): DelegatableNode = TouchedNode(interactionSource)

  override fun equals(other: Any?) = other === this

  override fun hashCode() = 1
}

private class TouchedNode(private val from: InteractionSource) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private val press = Animatable(0f)
  private var over by mutableStateOf(false)
  private var reached by mutableStateOf(false)

  override fun onAttach() {
    coroutineScope.launch {
      var rising: Job? = null
      from.interactions.collect { now ->
        when (now) {
          is PressInteraction.Press -> rising = launch { press.animateTo(1f, tween(Motion.QUICK / 2)) }
          is PressInteraction.Release, is PressInteraction.Cancel -> {
            // In a list, a tap is over before it began. It is shown all the same
            val up = rising
            launch {
              up?.join()
              press.animateTo(0f, tween(Motion.NORMAL))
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
    drawContent()
    val shade = press.value * PRESSED + if (over) HOVERED else 0f
    if (shade > 0f) drawRect(Over.touched, alpha = shade)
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
    val round = abs(wide - high) < 1f && size.width <= Size.playLarge.toPx() * 1.2f
    val corner = if (round) wide / 2 else minOf(minOf(wide, high) / 2, Space.l.toPx())
    drawRoundRect(ink, Offset(inset, inset), Area(wide, high), CornerRadius(corner), Stroke(Size.ring.toPx()))
  }
}

private const val PRESSED = 0.24f
private const val HOVERED = 0.12f
