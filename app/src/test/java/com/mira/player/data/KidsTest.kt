package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KidsTest {
  private val minute = 60_000L

  @Test
  fun `the time is over once, and new the next day`() {
    var kids = Kids(minutes = 30)
    assertEquals(30 * minute, kids.leftMs(1))
    kids = kids.watched(1, 20 * minute)
    assertEquals(10 * minute, kids.leftMs(1))
    kids = kids.watched(1, 20 * minute)
    assertEquals(0L, kids.leftMs(1))
    assertEquals(30 * minute, kids.leftMs(2))
    assertEquals(25 * minute, kids.watched(2, 5 * minute).leftMs(2))
    assertNull(kids.copy(minutes = 0).leftMs(1))
  }

  @Test
  fun `only what was chosen may be seen`() {
    val kids = Kids(folders = setOf("Movies/Cartoons"))
    val cartoon = Video("content://media/1", "a.mp4", path = "/storage/emulated/0/Movies/Cartoons/a.mp4")
    assertTrue(kids.may(cartoon))
    assertFalse(kids.may(cartoon.copy(path = "/storage/emulated/0/Movies/a.mp4")))
    assertFalse(kids.may(cartoon.copy(path = "/storage/emulated/0/Movies/Cartoons/Late/a.mp4")))
    assertFalse(kids.may(cartoon.copy(hidden = true)))
    assertFalse(kids.may(cartoon.copy(address = "https://example.org/a.mp4")))
  }
}
