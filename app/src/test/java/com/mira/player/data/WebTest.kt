package com.mira.player.data

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is asked of a server while the phone changes its network. */
class WebTest {
  /** Says nothing to the first [silent] that ask. */
  private fun server(silent: Int, asked: CountDownLatch, count: AtomicInteger = AtomicInteger()): ServerSocket {
    val door = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    thread(isDaemon = true) {
      runCatching {
        while (true) {
          val one = door.accept()
          thread(isDaemon = true) {
            runCatching {
              val lines = one.getInputStream().bufferedReader()
              while (lines.readLine().isNotEmpty()) Unit
              if (count.incrementAndGet() <= silent) {
                asked.countDown()
              } else {
                one.getOutputStream().apply {
                  write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nhi".toByteArray())
                  flush()
                }
                one.close()
              }
            }
          }
        }
      }
    }
    return door
  }

  @Test
  fun asksAgainOverTheNewNetwork() {
    val asked = CountDownLatch(1)
    server(1, asked).use { door ->
      thread(isDaemon = true) {
        asked.await()
        Thread.sleep(100)
        Web.anew()
      }
      val began = System.nanoTime()
      assertEquals("hi", Web.text("http://127.0.0.1:${door.localPort}/a").second)
      assertTrue((System.nanoTime() - began) / 1_000_000 < 5_000)
    }
  }

  @Test
  fun doesNotGoOnForEver() {
    val asked = CountDownLatch(3)
    val count = AtomicInteger()
    server(99, asked, count).use { door ->
      thread(isDaemon = true) {
        repeat(40) {
          Thread.sleep(100)
          Web.anew()
        }
      }
      assertThrows(IOException::class.java) { Web.text("http://127.0.0.1:${door.localPort}/a") }
      assertEquals(3, count.get())
    }
  }
}
