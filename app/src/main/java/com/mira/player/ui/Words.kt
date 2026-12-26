package com.mira.player.ui

import java.util.Locale

/** 83000 is 1:23. */
fun clock(ms: Long): String {
  val seconds = ms.coerceAtLeast(0) / 1000
  val hours = seconds / 3600
  return if (hours > 0) {
    String.format(Locale.ROOT, "%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60)
  } else {
    String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
  }
}

/** How long is left, as one would say it. */
fun left(ms: Long): String {
  val minutes = (ms + 59_999) / 60_000
  return if (minutes < 60) "$minutes min left" else "${minutes / 60} h ${minutes % 60} min left"
}

fun size(bytes: Long): String = when {
  bytes >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)
  bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
  else -> "${(bytes / 1_000).coerceAtLeast(1)} KB"
}

fun videos(count: Int): String = if (count == 1) "1 video" else "$count videos"

fun episodes(count: Int): String = if (count == 1) "1 episode" else "$count episodes"

/** 1.0 is "1×", 1.25 is "1.25×". */
fun times(speed: Double): String = String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.') + "×"
