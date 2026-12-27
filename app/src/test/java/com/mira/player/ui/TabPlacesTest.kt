package com.mira.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabPlacesTest {
  @Test
  fun eachTabGetsWhatItsNameNeeds() {
    val names = listOf(50f, 48f, 52f, 74f, 62f)
    val places = TabPlaces.of(names, 380f, 16f)
    assertEquals(1f, places.small)
    assertEquals(380f, places.widths.sum(), 0.1f)
    names.zip(places.widths) { name, wide -> assertTrue(wide >= name + 16f - 0.01f) }
    assertEquals(places.widths[0], places.starts[1], 0.01f)
  }

  @Test
  fun longNamesShrinkTogether() {
    val places = TabPlaces.of(listOf(60f, 45f, 60f, 115f, 70f), 328f, 16f)
    assertTrue(places.small < 1f && places.small > 0.7f)
    assertEquals(328f, places.widths.sum(), 0.1f)
  }

  @Test
  fun thePillIsBetweenTwoTabsWhileAFingerMovesThem() {
    val places = TabPlaces.of(listOf(40f, 80f), 200f, 16f)
    val (start, wide) = places.at(0.5f)
    assertEquals(places.widths[0] / 2, start, 0.01f)
    assertEquals(100f, wide, 0.01f)
    assertEquals(places.starts[1], places.at(1f).first, 0.01f)
    assertEquals(places.widths[1], places.at(1.2f).second, 0.01f)
  }
}
