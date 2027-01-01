package com.mira.player.loading

/** What comes next. */
internal object Queue {
  /** Of those that are [waiting], as many as there is [room] for, and those that don't wait for others. */
  fun next(waiting: List<Download>, room: Int): List<Download> {
    val (now, later) = waiting.sortedBy { it.order }.partition { it.now }
    return now + later.take((room - now.size).coerceAtLeast(0))
  }

  /** Whether [new] is the file that [old] has begun with. Many addresses only work for a while. */
  fun isSame(old: Download, new: Download): Boolean =
    old.single && !old.blind && (old.stage == Stage.FAILED || old.stage == Stage.PAUSED) && old.held > 0 && old.size > 0 && old.size == new.size && old.label == new.label && (old.name == new.name || old.size > LARGE)

  /** Two files of this size are never equally long by chance. */
  private const val LARGE = 1024L * 1024
}
