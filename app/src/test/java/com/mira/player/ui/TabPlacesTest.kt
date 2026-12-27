package com.mira.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import com.mira.player.data.Pages

class TabPlacesTest {
  @Test
  fun eachNameHasTheSameEdge() {
    val all = shares(listOf(50f, 40f, 70f), 220f, 8f)
    assertEquals(1f, all.small)
    assertEquals(listOf(70f, 60f, 90f), all.widths)
  }

  @Test
  fun allNamesShrinkTogetherWhereThereIsNoRoom() {
    val all = shares(listOf(100f, 60f, 140f), 198f, 8f)
    assertEquals(0.5f, all.small, 0.001f)
    assertEquals(198f, all.widths.sum(), 0.01f)
    assertEquals(66f, all.widths[0], 0.01f)
  }

  @Test
  fun thePillGoesFromOnePlaceToTheNext() {
    val all = shares(listOf(50f, 40f, 70f), 220f, 8f)
    assertEquals(0f to 70f, all.pill(0f))
    assertEquals(35f to 65f, all.pill(0.5f))
    assertEquals(130f to 90f, all.pill(2f))
  }

  /** So that none of them looks like another one, or like nothing. */
  @Test
  fun everyPageHasASignOfItsOwn() {
    assertEquals(Tab.entries.size, Tab.entries.map { it.icon }.distinct().size)
    val logos = Pages.KNOWN.map { (name, _) -> Logos.of(name) }
    logos.forEach { assertNotNull(it) }
    assertEquals(logos.size, logos.distinct().size)
  }
}
