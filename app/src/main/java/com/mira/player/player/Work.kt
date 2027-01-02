package com.mira.player.player

import android.system.Os
import android.system.OsConstants
import java.io.File

/** A thread of the app that something else began, as the system sees it. */
internal class Work private constructor(private val told: File) {
  /** How long it has been busy since it began, or null if it is gone. */
  fun ms(): Long? = runCatching {
    // Its name comes before that, and may have anything in it
    val all = told.readText().substringAfterLast(')').trim().split(' ')
    (all[11].toLong() + all[12].toLong()) * 1000 / Os.sysconf(OsConstants._SC_CLK_TCK)
  }.getOrNull()

  companion object {
    private val all = File("/proc/self/task")

    /** What [begin] makes, and the thread that does the work for it. It goes by that [name] until it first speaks to Android. */
    fun <T> of(name: String, begin: () -> T): Pair<T, Work?> {
      val before = all.list().orEmpty().toSet()
      val made = begin()
      val thread = all.list().orEmpty().firstOrNull { it !in before && runCatching { File(all, "$it/comm").readText().trim() }.getOrNull() == name }
      return made to thread?.let { Work(File(all, "$it/stat")) }
    }
  }
}
