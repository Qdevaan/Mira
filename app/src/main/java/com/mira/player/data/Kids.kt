package com.mira.player.data

import kotlinx.serialization.Serializable

/** What children may do with the phone in their hands. The folders are named as in [Places.keyOf]. */
@Serializable
data class Kids(val on: Boolean = false, val folders: Set<String> = emptySet(), val minutes: Int = 60, val day: Long = 0, val usedMs: Long = 0) {
  /** Of today's time. Null without a limit. */
  fun leftMs(today: Long): Long? = if (minutes <= 0) null else (minutes * 60_000L - if (day == today) usedMs else 0L).coerceAtLeast(0)

  /** On a new day it begins at nothing. */
  fun watched(today: Long, ms: Long): Kids = copy(day = today, usedMs = (if (day == today) usedMs else 0L) + ms)

  fun may(video: Video): Boolean = !video.hidden && !video.streamed && Places.keyOf(video) in folders
}
