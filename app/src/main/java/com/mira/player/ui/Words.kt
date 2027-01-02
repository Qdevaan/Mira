package com.mira.player.ui

import com.mira.player.held
import com.mira.player.tr
import com.mira.player.trn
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

/** To the nearest minute, and never none. */
private fun minutes(ms: Long): Int = ((ms + 30_000) / 60_000).coerceAtLeast(1).toInt()

/** How long is left, as one would say it. */
fun left(ms: Long): String {
  val minutes = minutes(ms)
  return if (minutes < 60) minutesLeft(minutes) else if (minutes % 60 == 0) hoursLeft(minutes / 60) else tr("{0} h {1} min left", minutes / 60, minutes % 60)
}

/** The same where there is room for a few letters only. */
fun brief(ms: Long): String {
  val minutes = minutes(ms)
  return if (minutes < 60) tr("{0} min", minutes) else if (minutes % 60 == 0) hours(minutes / 60) else tr("{0} h {1} min", minutes / 60, minutes % 60)
}

fun hours(count: Int): String = trn(count, "1 h", "{0} h")

fun hoursLeft(count: Int): String = trn(count, "1 h left", "{0} h left")

fun minutesLeft(count: Int): String = trn(count, "1 min left", "{0} min left")

fun size(bytes: Long): String = held(
  when {
    bytes >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    else -> "${(bytes / 1_000).coerceAtLeast(1)} KB"
  },
)

fun videos(count: Int): String = trn(count, "1 video", "{0} videos")

fun episodes(count: Int): String = trn(count, "1 episode", "{0} episodes")

/** 1.0 is "1×", 1.25 is "1.25×". */
fun times(speed: Double): String = held(String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.') + "×")
