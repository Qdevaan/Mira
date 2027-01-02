package com.mira.player.ui

import com.mira.player.data.Pages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TabPlacesTest {
  @Test
  fun namesKeepTheirSizeWhereThereIsRoom() = assertEquals(1f, fitting(listOf(50f, 40f, 70f), 220f, 20f))

  /** One long name makes all of them smaller, because they stand next to each other. */
  @Test
  fun allNamesShrinkByTheSame() {
    assertEquals(0.5f, fitting(listOf(100f, 60f, 140f), 210f, 20f), 0.001f)
    assertEquals(0.5f, fitting(listOf(60f, 100f, 140f), 210f, 20f), 0.001f)
  }

  @Test
  fun placesAreAlikeWhereTheNamesAllowIt() {
    assertEquals(listOf(75f, 75f, 75f, 75f), Cells.near(listOf(50f, 60f, 70f, 75f), 300f).shares)
    // "Downloads" gets what it needs, and the others stay alike
    assertEquals(listOf(70f, 70f, 70f, 90f), Cells.near(listOf(48f, 54f, 64f, 90f), 300f).shares)
    assertEquals(listOf(55f, 100f, 55f, 120f), Cells.near(listOf(50f, 100f, 48f, 120f), 330f).shares)
  }

  /** The lens goes from edge to edge, and grows on the way. */
  @Test
  fun theLensKnowsTheEdges() {
    val cells = Cells.near(listOf(48f, 54f, 64f, 90f), 300f)
    assertEquals(0f, cells.from(0f), 0.001f)
    assertEquals(210f / 300, cells.from(3f), 0.001f)
    assertEquals(1f, cells.to(3f), 0.001f)
    assertEquals((70f + 90f) / 2 / 300, cells.to(2.5f) - cells.from(2.5f), 0.001f)
  }

  /** So that none of them looks like another one, or like nothing. */
  @Test
  fun everyPageHasASignOfItsOwn() {
    assertEquals(Tab.entries.size * 2, Tab.entries.flatMap { listOf(it.icon, it.here) }.distinct().size)
    val logos = Pages.KNOWN.map { (name, _) -> Logos.of(name) }
    logos.forEach { assertNotNull(it) }
    assertEquals(logos.size, logos.distinct().size)
  }
}
