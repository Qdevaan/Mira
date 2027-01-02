package com.mira.player.ui

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The stretch of Android at the end of a list. When the next swipe cuts a pull off, Compose 1.12 forgets to let go of it: the list stays long
 * until somebody touches it again, and is drawn all that time. This one always lets go.
 */
internal class Stretches(private val own: OverscrollFactory) : OverscrollFactory {
  override fun createOverscrollEffect(): OverscrollEffect = Stretch(own.createOverscrollEffect())

  override fun equals(other: Any?) = other is Stretches && other.own == own

  override fun hashCode() = own.hashCode()
}

private class Stretch(private val own: OverscrollEffect) : OverscrollEffect {
  override val isInProgress get() = own.isInProgress
  override val node: DelegatableNode get() = own.node

  override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset) = own.applyToScroll(delta, source, performScroll)

  override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
    try {
      own.applyToFling(velocity, performFling)
    } catch (stopped: CancellationException) {
      // The next finger catches it again by itself
      withContext(NonCancellable) { own.applyToFling(Velocity.Zero) { it } }
      throw stopped
    }
  }
}
