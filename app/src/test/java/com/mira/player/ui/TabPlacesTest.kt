package com.mira.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.mira.player.data.Pages

class TabPlacesTest {
  @Test
  fun namesThatFitStayAsTheyAre() = assertEquals(1f, namesFit(listOf(50f, 48f, 52f, 74f, 62f), 76f))

  @Test
  fun allNamesShrinkWithTheLongestOne() {
    val small = namesFit(listOf(60f, 45f, 60f, 95f, 70f), 76f)
    assertEquals(0.8f, small, 0.001f)
    assertTrue(95f * small <= 76.01f)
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
