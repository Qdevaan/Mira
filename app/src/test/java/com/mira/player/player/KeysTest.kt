package com.mira.player.player

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeysTest {
  @Test
  fun noKeyMeansTwoThings() {
    val all = Press.entries.flatMap { it.keys.toList() }
    assertEquals(all.size, all.toSet().size)
  }

  @Test
  fun digitsAreTenths() {
    assertEquals(Press.TENTH to 0, Press.of(KeyEvent.KEYCODE_0))
    assertEquals(Press.TENTH to 7, Press.of(KeyEvent.KEYCODE_NUMPAD_7))
    assertEquals(Press.TOGGLE to 0, Press.of(KeyEvent.KEYCODE_SPACE))
  }

  @Test
  fun otherKeysStayWithAndroid() {
    assertNull(Press.of(KeyEvent.KEYCODE_VOLUME_UP))
    assertNull(Press.of(KeyEvent.KEYCODE_BACK))
  }
}
