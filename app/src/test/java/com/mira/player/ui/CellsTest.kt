package com.mira.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How several answers share a line. */
class CellsTest {
  @Test
  fun allAlikeWhereTheyFit() {
    val cells = Cells.of(listOf(40f, 60f, 90f), 300f)
    assertEquals(listOf(1f, 1f, 1f), cells.shares)
    assertEquals(0f, cells.from(0f), 0.001f)
    assertEquals(1f / 3, cells.to(0f), 0.001f)
    assertEquals(1f, cells.to(2f), 0.001f)
  }

  /** "Same as phone" needs more than a third of the line, and the others less. */
  @Test
  fun eachWithItsOwnRoomBeforeThereIsASecondLine() {
    val cells = Cells.of(listOf(60f, 80f, 130f), 300f)
    assertEquals(3, cells.each)
    assertEquals(listOf(70f, 90f, 140f), cells.shares)
    assertEquals(70f / 300, cells.to(0f), 0.001f)
    assertEquals(70f / 300, cells.from(1f), 0.001f)
    // Between two of them
    assertEquals(35f / 300, cells.from(0.5f), 0.001f)
    assertEquals(115f / 300, cells.to(0.5f), 0.001f)
  }

  @Test
  fun onMoreLinesIfNothingElseHelps() {
    val cells = Cells.of(List(8) { 80f }, 380f)
    assertEquals(4, cells.each)
    assertTrue(cells.shares.all { it == 1f })
    assertEquals(0.25f, cells.to(0f), 0.001f)
  }
}
