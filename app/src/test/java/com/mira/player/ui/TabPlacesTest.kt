package com.mira.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import com.mira.player.data.Pages

class TabPlacesTest {
  @Test
  fun namesKeepTheirSizeWhereThereIsRoom() = assertEquals(1f, fitting(listOf(50f, 40f, 70f), 80f))

  @Test
  fun allNamesShrinkTogetherWhereThereIsNoRoom() {
    assertEquals(0.5f, fitting(listOf(100f, 60f, 140f), 70f), 0.001f)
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
