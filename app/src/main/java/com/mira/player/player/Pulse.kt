package com.mira.player.player

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Notices when an engine doesn't answer any more. The video chip of a phone can get stuck with a damaged file, so that it neither takes nor
 * gives anything. The engine then asks it round and round for ever. It can't be stopped, can't be given another video, and keeps the phone busy.
 *
 * It only looks while an answer is owed, so nothing runs while nothing is asked. And it counts its steps instead of reading a clock, because
 * Android may let an app stand still for hours in the middle of anything.
 *
 * [simple] is a question that an engine always answers at once. [busyMs] is how long the thread that would answer has worked so far. With a
 * chip that got stuck it works without an end, so that is sure soon. While it sleeps it waits for something itself, such as a slow screen,
 * and gets more time.
 */
internal class Pulse(
  private val scope: CoroutineScope, private val stepMs: Long = 500, private val simple: () -> Unit, private val busyMs: () -> Long? = { null },
  private val onSilence: suspend () -> Unit,
) {
  private val owed = AtomicInteger()
  private val answers = AtomicInteger()
  private val looking = AtomicBoolean()

  /** Each of these has to be followed by [answered]. */
  fun asked() {
    owed.incrementAndGet()
    if (looking.compareAndSet(false, true)) scope.launch(Dispatchers.Default) { look() }
  }

  fun answered() {
    answers.incrementAndGet()
    owed.decrementAndGet()
  }

  private suspend fun look() {
    do {
      var before = answers.get()
      var still = 0
      while (owed.get() > 0) {
        delay(stepMs)
        val now = answers.get()
        if (now != before) still = 0 else still++
        before = now
        if (still < PATIENCE) continue
        // It may only be busy with something that takes its time, such as subtitles from far away. Else there is nothing left to look for
        if (!alive()) return onSilence()
        still = 0
      }
      looking.set(false)
      // Something may have been asked at this very moment
    } while (owed.get() > 0 && looking.compareAndSet(false, true))
  }

  /** From a thread of its own, which is lost if there is no answer. */
  private suspend fun alive(): Boolean {
    val there = AtomicBoolean()
    thread(name = "pulse", isDaemon = true) {
      runCatching(simple)
      there.set(true)
    }
    repeat(AGAIN) {
      val before = busyMs()
      val at = System.nanoTime()
      repeat(PATIENCE) {
        delay(stepMs)
        if (there.get()) return true
      }
      val busy = (busyMs() ?: return@repeat) - (before ?: return@repeat)
      if (busy * 1_000_000 > (System.nanoTime() - at) / 2) return false
    }
    return false
  }

  private companion object {
    /** In steps. So long it waits before it asks, and then once more if the engine is busy. */
    const val PATIENCE = 10

    /** So often it waits if the engine isn't. */
    const val AGAIN = 5
  }
}
