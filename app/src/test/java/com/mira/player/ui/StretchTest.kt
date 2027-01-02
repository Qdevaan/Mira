package com.mira.player.ui

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchTest {
  /** As the one of Compose: it only lets go after the swipe has come to its end. */
  private class Pulled : OverscrollEffect, OverscrollFactory {
    val speeds = mutableListOf<Float>()
    var free = 0

    override fun createOverscrollEffect() = this

    override fun equals(other: Any?) = this === other

    override fun hashCode() = 1

    override val isInProgress get() = free == 0

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset) = performScroll(delta)

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
      speeds += velocity.y
      performFling(velocity)
      free++
    }
  }

  @Test
  fun letsGoWhenTheNextSwipeCutsItOff() = runBlocking {
    val pulled = Pulled()
    val list = Stretches(pulled).createOverscrollEffect()
    val swipe = launch(start = CoroutineStart.UNDISPATCHED) { list.applyToFling(Velocity(0f, 9f)) { awaitCancellation() } }
    assertTrue(list.isInProgress)
    swipe.cancelAndJoin()
    assertEquals(1, pulled.free)
    assertEquals(listOf(9f, 0f), pulled.speeds)

    // A page around the list can also cut it off, without the swipe itself being given up
    val said = runCatching { list.applyToFling(Velocity(0f, 5f)) { throw CancellationException("Mutation interrupted") } }
    assertEquals("Mutation interrupted", said.exceptionOrNull()?.message)
    assertEquals(2, pulled.free)
  }

  @Test
  fun leavesTheRestToAndroid() = runBlocking {
    val pulled = Pulled()
    val list = Stretches(pulled).createOverscrollEffect()
    list.applyToFling(Velocity(0f, 7f)) { it }
    assertEquals(listOf(7f), pulled.speeds)
    assertEquals(1, pulled.free)
    assertEquals(Offset(1f, 2f), list.applyToScroll(Offset(1f, 2f), NestedScrollSource.UserInput) { it })
    assertEquals(Stretches(pulled), Stretches(pulled))
  }
}
