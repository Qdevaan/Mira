package com.mira.player.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext

/** Whether the screen is read out to somebody, who finds things by touching them. What hides by itself would be gone before it was read. */
@Composable
fun rememberReadOut(): State<Boolean> {
  val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
  return produceState(manager.isTouchExplorationEnabled, manager) {
    val changed = AccessibilityManager.TouchExplorationStateChangeListener { value = it }
    manager.addTouchExplorationStateChangeListener(changed)
    awaitDispose { manager.removeTouchExplorationStateChangeListener(changed) }
  }
}
