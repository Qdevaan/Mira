package com.mira.player.data

import java.net.InetAddress
import kotlin.math.abs
import kotlinx.serialization.Serializable

/** Where the phone is that leads. [path] is what it plays, ready for an address, and null if that can't be shared. */
@Serializable
data class Lead(val path: String? = null, val atMs: Long = 0, val paused: Boolean = true, val speed: Double = 1.0)

/** What the phone that follows has to do to be there too. */
data class Follow(val seekToMs: Long? = null, val speed: Double = 1.0, val paused: Boolean = true) {
  companion object {
    /** Nobody sees or hears that little. */
    private const val CLOSE_MS = 120L

    /** Up to here it catches up without anybody noticing. */
    private const val NEAR_MS = 2_500L

    /** How much faster or slower it goes for that. */
    private const val NUDGE = 0.05

    private val IN_NUMBERS = Regex("""http://(\d{1,3}(?:\.\d{1,3}){3}):\d+/.*""")

    /** Whether an address is in the same network. Somebody on the internet has no say in what this phone plays. */
    fun isNear(address: String): Boolean {
      val host = IN_NUMBERS.matchEntire(address)?.groupValues?.get(1) ?: return false
      // Numbers aren't looked up anywhere
      return runCatching { InetAddress.getByName(host).run { isSiteLocalAddress || isLinkLocalAddress } }.getOrDefault(false)
    }

    fun of(told: Lead, ownMs: Long, durationMs: Long): Follow {
      val lead = told.copy(speed = if (told.speed.isNaN()) 1.0 else told.speed.coerceIn(0.1, 8.0))
      val behind = lead.atMs - ownMs
      if (lead.paused) return Follow(lead.atMs.takeIf { abs(behind) > CLOSE_MS * 2 }, lead.speed, paused = true)
      // At the very end there is nothing left to be in time for
      if (durationMs > 0 && lead.atMs > durationMs - 1_000) return Follow(null, lead.speed, paused = false)
      return when {
        abs(behind) <= CLOSE_MS -> Follow(null, lead.speed, paused = false)
        abs(behind) <= NEAR_MS -> Follow(null, lead.speed * if (behind > 0) 1 + NUDGE else 1 - NUDGE, paused = false)
        else -> Follow(lead.atMs, lead.speed, paused = false)
      }
    }
  }
}
