package com.mira.player.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseTest {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val engine = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }
  private val silent = AtomicInteger()
  private val noticed = CountDownLatch(1)

  private fun pulse(simple: () -> Unit) = Pulse(scope, stepMs = 5, simple = simple) {
    silent.incrementAndGet()
    noticed.countDown()
  }

  private fun Pulse.ask(what: () -> Unit) {
    asked()
    engine.execute {
      what()
      answered()
    }
  }

  @After
  fun end() = scope.cancel()

  @Test
  fun saysNothingWhileEverythingIsAnswered() {
    val pulse = pulse { }
    repeat(200) {
      pulse.ask { }
      Thread.sleep(1)
    }
    assertEquals(0, silent.get())
  }

  @Test
  fun waitsForWhatOnlyTakesItsTime() {
    val pulse = pulse { }
    pulse.ask { Thread.sleep(400) }
    assertFalse(noticed.await(500, TimeUnit.MILLISECONDS))
  }

  @Test
  fun noticesOnceThatNothingIsAnsweredAnyMore() {
    val stuck = CountDownLatch(1)
    val pulse = pulse { stuck.await() }
    repeat(3) { pulse.ask { stuck.await() } }
    assertTrue(noticed.await(5, TimeUnit.SECONDS))
    pulse.ask { }
    Thread.sleep(300)
    assertEquals(1, silent.get())
    stuck.countDown()
  }

  @Test
  fun nothingRunsOnceEverythingIsAnswered() {
    val pulse = pulse { }
    repeat(20) { pulse.ask { } }
    Thread.sleep(300)
    assertEquals(0, scope.coroutineContext.job.children.count { it.isActive })
    // And it looks again with the next question
    val stuck = CountDownLatch(1)
    pulse.ask { stuck.await() }
    Thread.sleep(20)
    assertEquals(1, scope.coroutineContext.job.children.count { it.isActive })
    stuck.countDown()
  }
}
