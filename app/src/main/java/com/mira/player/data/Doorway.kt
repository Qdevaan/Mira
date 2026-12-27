package com.mira.player.data

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Hands files from far away to the engine, which can read from an address but not from the app itself.
 *
 * It can only be reached on the phone, and only by who knows the secret in the address, so not by other apps. When one sends a video to
 * somebody, there is another one for just that video, which the other phone can reach too.
 *
 * Android could also make them look like files (openProxyFileDescriptor). But an app that is ended while it reads such a file
 * can stay stuck for good, and then it doesn't open again until the phone is restarted.
 */
class Doorway(
  private val patienceMs: Long = 40_000,
  /** Only then can other devices in the same network come in, and also only with the secret. */
  private val everyone: Boolean = false,
  secretBytes: Int = 16,
  /** What comes before the file, such as its kind. */
  private val heads: (path: String) -> List<String> = { listOf("Content-Type: application/octet-stream") },
  /** Something to read instead of a file. */
  private val answers: (path: String) -> Answer? = { null },
  private val open: (path: String) -> Bits,
) {
  class Answer(val kind: String, val text: String)

  private val secret = ByteArray(secretBytes).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
  private val workers = Executors.newCachedThreadPool { work -> Thread(work, "a file from far away").apply { isDaemon = true } }
  private val later = Executors.newSingleThreadScheduledExecutor { work -> Thread(work, "closes files from far away").apply { isDaemon = true } }
  private var door: ServerSocket? = null
  private val callers = HashSet<Socket>()

  @Volatile private var closed = false

  /** The [path] begins with a slash and is already fit for an address. */
  fun address(path: String, host: String = "127.0.0.1"): String = "http://$host:${door().localPort}/$secret$path"

  /** Nobody gets in any more, and who is still inside has to go. It is not opened again after that. */
  @Synchronized
  fun shut() {
    closed = true
    door?.close()
    door = null
    synchronized(callers) { callers.toList() }.forEach { runCatching { it.close() } }
    workers.shutdownNow()
    later.shutdownNow()
    clear(0, 0)
  }

  @Synchronized
  private fun door(): ServerSocket {
    door?.takeIf { !it.isClosed }?.let { return it }
    val new = if (everyone) ServerSocket(0, 50) else ServerSocket(0, 50, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    door = new
    thread(isDaemon = true, name = "the doorway") {
      // If it breaks, the next one who asks gets a new one
      new.use { while (true) answer(runCatching { it.accept() }.getOrNull() ?: break) }
    }
    return new
  }

  private fun answer(caller: Socket) {
    val room = synchronized(callers) { callers += caller; callers.size <= CALLERS }
    val taken = !closed && room && near(caller) && runCatching {
      workers.execute {
        runCatching { caller.use(::serve) }
        synchronized(callers) { callers -= caller }
      }
    }.isSuccess
    if (taken) return
    synchronized(callers) { callers -= caller }
    runCatching { caller.close() }
  }

  /** Somebody from the internet has no business here, even with the secret. */
  private fun near(caller: Socket): Boolean = caller.inetAddress.run { isLoopbackAddress || isSiteLocalAddress || isLinkLocalAddress }

  private fun serve(caller: Socket) {
    caller.soTimeout = 10_000
    val from = BufferedInputStream(caller.getInputStream())
    val question = lines(from)
    val asked = question.firstOrNull()?.split(' ')?.takeIf { it.size == 3 && it[0] in setOf("GET", "HEAD") }
    val path = asked?.get(1)
    // Some devices first ask how large it is, and what
    val onlyAbout = asked?.get(0) == "HEAD"
    if (path == null || !path.startsWith("/$secret/")) return caller.say("404 Not Found")
    val range = question.firstNotNullOfOrNull { RANGE.matchEntire(it) }
    val name = path.removePrefix("/$secret")
    answers(name)?.let {
      val text = it.text.toByteArray()
      caller.say("200 OK", "Content-Type: ${it.kind}", "Cache-Control: no-store", length = text.size.toLong())
      if (!onlyAbout) caller.getOutputStream().write(text)
      return
    }
    val file = try {
      take(name)
    } catch (_: Exception) {
      return caller.say("502 Bad Gateway")
    }
    var fine = false
    try {
      val start = range?.groupValues?.get(1)?.toLongOrNull() ?: 0
      val end = (range?.groupValues?.get(2)?.toLongOrNull()?.plus(1) ?: file.size).coerceAtMost(file.size)
      if (range != null && start >= end) {
        caller.say("416 Range Not Satisfiable", "Content-Range: bytes */${file.size}")
      } else {
        val part = if (range == null) emptyArray() else arrayOf("Content-Range: bytes $start-${end - 1}/${file.size}")
        caller.say(if (range == null) "200 OK" else "206 Partial Content", "Accept-Ranges: bytes", *heads(name).toTypedArray(), *part, length = end - start)
        if (!onlyAbout && !send(file, start, end, caller, from)) return
      }
      fine = true
    } catch (_: IOException) {
      // The engine went away. That is how it skips: it asks anew for another place
      fine = true
    } finally {
      if (fine) giveBack(name, file) else runCatching { file.close() }
    }
  }

  /** False if the file can't be read any more. */
  private fun send(file: Bits, start: Long, end: Long, caller: Socket, from: InputStream): Boolean {
    val to = caller.getOutputStream()
    val part = ByteBuffer.allocate(PART)
    var at = start
    var lost = 0L
    while (at < end) {
      part.clear().limit(minOf(PART.toLong(), end - at).toInt())
      val got = try {
        file.read(part, at)
      } catch (_: Exception) {
        // The Wi-Fi may be gone for a moment. There is still something left to play until then
        val now = System.nanoTime()
        if (lost == 0L) lost = now
        if (now - lost > patienceMs * 1_000_000 || gone(caller, from)) return false
        continue
      }
      if (got <= 0) return false
      lost = 0
      to.write(part.array(), 0, got)
      at += got
    }
    to.flush()
    return true
  }

  /** Waits a little, and tells whether the engine still wants to know. */
  private fun gone(caller: Socket, from: InputStream): Boolean {
    caller.soTimeout = 1_000
    return try {
      from.read() < 0
    } catch (_: SocketTimeoutException) {
      false
    } catch (_: IOException) {
      true
    }
  }

  private fun lines(from: InputStream): List<String> {
    val all = ArrayList<String>()
    val line = StringBuilder()
    repeat(MOST) {
      val next = from.read()
      if (next < 0) return emptyList()
      if (next == '\n'.code) {
        if (line.isEmpty()) return all
        all += line.toString()
        line.clear()
      } else if (next != '\r'.code) {
        line.append(next.toChar())
      }
    }
    return emptyList()
  }

  private fun Socket.say(status: String, vararg more: String, length: Long = 0) {
    val head = listOf("HTTP/1.1 $status", *more, "Content-Length: $length", "Connection: close", "", "").joinToString("\r\n")
    getOutputStream().write(head.toByteArray(Charsets.ISO_8859_1))
  }

  // Opening a file on a PC takes a moment, and skipping asks for the same one again and again

  private class Resting(val name: String, val file: Bits, val since: Long)

  private val resting = ArrayList<Resting>()

  private fun take(name: String): Bits {
    synchronized(resting) { resting.indexOfLast { it.name == name }.takeIf { it >= 0 }?.let(resting::removeAt) }?.let { return it.file }
    return open(name)
  }

  private fun giveBack(name: String, file: Bits) {
    synchronized(resting) { resting += Resting(name, file, System.nanoTime()) }
    if (closed) return clear(0, 0)
    clear(MANY, Long.MAX_VALUE)
    later.schedule({ clear(MANY, REST_MS * 1_000_000) }, REST_MS + 100, TimeUnit.MILLISECONDS)
  }

  private fun clear(most: Int, oldest: Long) {
    val now = System.nanoTime()
    val over = synchronized(resting) {
      resting.filterIndexed { i, it -> i < resting.size - most || now - it.since > oldest }.also(resting::removeAll)
    }
    over.forEach { runCatching { it.file.close() } }
  }

  private companion object {
    val RANGE = Regex("""range:\s*bytes=(\d+)-(\d*)\s*""", RegexOption.IGNORE_CASE)
    const val PART = 128 * 1024
    const val MOST = 16 * 1024
    const val MANY = 3

    /** More than that at once is nobody who wants to watch. */
    const val CALLERS = 64
    const val REST_MS = 20_000L
  }
}
