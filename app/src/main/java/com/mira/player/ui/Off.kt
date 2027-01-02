package com.mira.player.ui

import com.mira.player.App
import java.io.File

/** Only on the branch that looks for what breaks the emulated phone. */
object Off {
  private val all by lazy { runCatching { File(App.app.filesDir, "off.txt").readText() }.getOrDefault("") }

  fun has(what: String) = what in all
}
