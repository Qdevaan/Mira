package com.mira.player.player

/** Tells from how loud it is when a video may go faster, because nothing is to be heard. */
class Quiet {
  private var since = 0L

  /** Whether it is quiet now, for long enough. [level] is in decibels, below zero. */
  fun hears(level: Double, nowMs: Long): Boolean {
    if (level > SILENCE) {
      since = 0
      return false
    }
    if (since == 0L) since = nowMs
    return nowMs - since >= ENOUGH_MS
  }

  companion object {
    private const val SILENCE = -42.0

    /** Someone who takes a breath isn't silent. */
    private const val ENOUGH_MS = 350L

    /** mpv writes "-inf" for no sound at all. */
    fun level(text: String?): Double? = when {
      text == null -> null
      text.contains("inf") || text.contains("nan") -> -120.0
      else -> text.toDoubleOrNull()
    }
  }
}
