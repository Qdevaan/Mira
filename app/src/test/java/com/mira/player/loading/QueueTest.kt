package com.mira.player.loading

import com.mira.player.data.FileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueTest {
  private fun one(id: String, at: Long, turn: Long = 0, now: Boolean = false, due: Long = 0, anywhere: Boolean = false) =
    Download(id, "https://example.org/$id", id, at, turn = turn, now = now, due = due, anywhere = anywhere)

  private fun next(all: List<Download>, room: Int) = Queue.next(all, room).map { it.id }

  @Test
  fun theFirstOneIsTheFirst() {
    val all = listOf(one("c", 3), one("b", 2), one("a", 1))
    assertEquals(listOf("a", "b"), next(all, 2))
    assertEquals(emptyList<String>(), next(all, 0))
    // Moved to the top
    assertEquals(listOf("c", "a"), next(all.map { if (it.id == "c") it.copy(turn = -1) else it }, 2))
  }

  @Test
  fun someDontWaitForOthers() {
    val all = listOf(one("a", 1), one("b", 2), one("c", 3, now = true))
    assertEquals(listOf("c"), next(all, 0))
    assertEquals(listOf("c"), next(all, 1))
    assertEquals(listOf("c", "a"), next(all, 2))
  }

  @Test
  fun aNewAddressGoesOnWithTheSameFile() {
    val old = Download("a", "https://example.org/a?old", "Film", 1, single = true, stage = Stage.FAILED, size = 50_000_000, held = 20_000_000, label = "MP4", kind = FileKind.VIDEO)
    val new = Download("b", "https://example.org/a?new", "Film", 2, single = true, size = 50_000_000, label = "MP4")
    assertTrue(Queue.isSame(old, new))
    assertTrue(Queue.isSame(old, new.copy(name = "Called differently")))
    assertFalse(Queue.isSame(old, new.copy(size = 50_000_001)))
    assertFalse(Queue.isSame(old, new.copy(label = "MKV")))
    // What is going on isn't disturbed, and where nothing is there yet nothing is won
    assertFalse(Queue.isSame(old.copy(stage = Stage.LOADING), new))
    assertFalse(Queue.isSame(old.copy(held = 0), new))
    // Small ones may be equally long by chance
    assertFalse(Queue.isSame(old.copy(size = 900, held = 10), new.copy(size = 900, name = "Other")))
  }

  @Test
  fun androidOnlyWaitsForWhatIsNeeded() {
    assertNull(Later.planOf(listOf(one("a", 1).copy(stage = Stage.DONE), one("b", 1).copy(stage = Stage.PAUSED)), 100, false))
    assertEquals(Later.Companion.Plan(wifi = true, ms = 0), Later.planOf(listOf(one("a", 1)), 100, false))
    assertEquals(Later.Companion.Plan(wifi = false, ms = 0), Later.planOf(listOf(one("a", 1)), 100, true))
    assertEquals(Later.Companion.Plan(wifi = false, ms = 0), Later.planOf(listOf(one("a", 1), one("b", 1, anywhere = true)), 100, false))
    // At night. The one that may go over mobile data comes later than the other
    assertEquals(Later.Companion.Plan(wifi = true, ms = 900), Later.planOf(listOf(one("a", 1, due = 1_000), one("b", 1, due = 5_000, anywhere = true)), 100, false))
  }

  @Test
  fun theLimitIsForAllTogether() {
    var time = 0L
    var limit = 1_000_000L
    val pace = Pace({ time * 1_000_000 }) { limit }
    var sum = 0L
    // Three connections, each waits for as long as it is told
    val free = LongArray(3)
    while (time < 10_000) {
      for (n in free.indices) if (free[n] <= time) {
        sum += 64 * 1024
        free[n] = time + pace.after(64 * 1024)
      }
      time++
    }
    assertEquals(10_000_000.0, sum.toDouble(), 500_000.0)
    limit = 0
    assertEquals(0L, pace.after(64 * 1024))
    // A break doesn't count as saved up
    limit = 1_000_000
    time += 60_000
    repeat(4) { pace.after(64 * 1024) }
    assertTrue(pace.after(64 * 1024) > 100)
  }
}
