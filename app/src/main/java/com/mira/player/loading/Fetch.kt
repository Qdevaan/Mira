package com.mira.player.loading

import android.net.ConnectivityManager
import com.mira.player.App
import com.mira.player.data.Refused
import com.mira.player.data.Trouble
import com.mira.player.data.Web
import com.mira.player.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/** What one connection gets at a time. [to] belongs to it, and is -1 for all of the file. */
internal data class Part(val index: Int, val address: String, val from: Long = 0, val to: Long = -1, val tag: String? = null)

/** So many bytes a second and no more, for all connections together. With a [limit] of 0 there is none. */
internal class Pace(private val now: () -> Long = System::nanoTime, private val limit: () -> Long) {
  /** Until when there is enough, in nanoseconds. */
  private var full = Long.MIN_VALUE

  /** How long to wait after so many more, in milliseconds. */
  @Synchronized
  fun after(bytes: Int): Long {
    val most = limit()
    val at = now()
    if (most <= 0) {
      full = at
      return 0
    }
    // What wasn't used a while ago can't be made up for
    full = maxOf(full, at - CATCH_UP) + bytes * 1_000_000_000L / most
    return ((full - at) / 1_000_000).coerceAtLeast(0)
  }

  private companion object {
    const val CATCH_UP = 200_000_000L
  }
}

/** Where a part is put. [held] is what was there already, so that it goes on after a break. */
internal interface Place : Closeable {
  val held: Long
  fun write(bytes: ByteArray, count: Int)

  /** All of it has arrived. */
  fun done()
}

/**
 * Gets many parts over several connections at once, which is faster where a server only gives so much to each.
 * If a server doesn't want that many, it does with fewer. If the network goes away for a moment, it waits.
 */
internal class Fetch(
  private val connections: Int, private val patience: Int = 9, private val wait: (Int) -> Long = { minOf(30_000L, 500L shl it) }, private val pace: Pace = Pace { 0 },
  /** Waits until there is a network again. False if it was never gone. */
  private val back: suspend () -> Boolean = { false },
) {
  private val lock = Any()
  private val left = ArrayDeque<Part>()
  private var working = 0

  /** How many it began with, and how many there are now. */
  @Volatile var most = 0
    private set
  val now: Int get() = synchronized(lock) { working }

  private val open: MutableSet<HttpURLConnection> = ConcurrentHashMap.newKeySet()

  suspend fun run(parts: List<Part>, place: (Part) -> Place) = coroutineScope {
    if (parts.isEmpty()) return@coroutineScope
    left += parts
    working = connections.coerceIn(1, parts.size)
    most = working
    // Reading can't be interrupted, but the connection can be cut
    val cut = launch(Dispatchers.IO) {
      try {
        awaitCancellation()
      } finally {
        open.forEach { runCatching { it.disconnect() } }
      }
    }
    List(working) { launch(Dispatchers.IO) { work(place) } }.joinAll()
    cut.cancel()
  }

  private fun take(): Part? = synchronized(lock) { left.removeFirstOrNull().also { if (it == null) working-- } }

  /** Leaves the part to the others, if there are any. */
  private fun giveUp(part: Part): Boolean = synchronized(lock) {
    if (working > 1) {
      working--
      left.addFirst(part)
      true
    } else {
      false
    }
  }

  private suspend fun work(place: (Part) -> Place) {
    while (true) {
      val part = take() ?: return
      var failed = 0
      var before = -1L
      while (true) {
        var held = 0L
        try {
          place(part).use { at ->
            try {
              get(part, at)
            } finally {
              held = at.held
            }
          }
          break
        } catch (stopped: CancellationException) {
          throw stopped
        } catch (told: Trouble) {
          throw told
        } catch (broken: IOException) {
          currentCoroutineContext().ensureActive()
          // In a tunnel it isn't the server's fault
          if (broken !is Refused && back()) {
            failed = 0
            before = held
            continue
          }
          val tooMany = broken is ConnectException || broken is Refused && broken.status in setOf(403, 408, 429, 503, 509)
          if (tooMany && giveUp(part)) return
          if (broken is Refused && broken.status in setOf(400, 404, 410)) throw Trouble(tr("A part of this video isn't there any more ({0}).", broken.status))
          if (held > before) failed = 0
          before = held
          if (++failed > if (broken is Refused) minOf(patience, 4) else patience) throw broken
          delay(wait(failed))
        }
      }
    }
  }

  private suspend fun get(part: Part, place: Place) {
    val start = part.from + place.held
    if (part.to >= 0 && start > part.to) return place.done()
    val context = currentCoroutineContext()
    // Also those that still wait for an answer, or else one that is stopped would wait with them
    val mine = ArrayList<HttpURLConnection>(1)
    try {
      val connection = Web.open(part.address, start, part.to, part.tag) { one ->
        mine += one
        open += one
        context.ensureActive()
      }
      val status = connection.responseCode
      // There is no more than what is here already
      if (status == 416 && part.to < 0 && start > part.from) return place.done()
      if (status !in 200..299) throw Refused(status)
      val asked = start > 0 || part.to >= 0
      // All of the file, though only a part was asked for
      var skip = if (asked && status != 206) start else 0L
      if (asked && status != 206 && part.tag != null) throw Trouble(tr("The file at this address has changed. Remove this download and begin anew."))
      var wanted = when {
        part.to >= 0 -> part.to - start + 1
        connection.contentLengthLong >= 0 -> connection.contentLengthLong - skip
        else -> -1
      }
      val buffer = ByteArray(64 * 1024)
      connection.inputStream.use { stream ->
        while (wanted != 0L) {
          currentCoroutineContext().ensureActive()
          val read = stream.read(buffer, 0, if (skip > 0) minOf(skip, buffer.size.toLong()).toInt() else if (wanted > 0) minOf(wanted, buffer.size.toLong()).toInt() else buffer.size)
          if (read < 0) {
            if (wanted > 0 || skip > 0) throw IOException(tr("It broke off."))
            break
          }
          if (skip > 0) {
            skip -= read
          } else {
            place.write(buffer, read)
            if (wanted > 0) wanted -= read
            val ms = pace.after(read)
            if (ms > 0) delay(ms)
          }
        }
      }
      place.done()
    } catch (broken: RuntimeException) {
      // Android's own connections throw these when they are cut
      currentCoroutineContext().ensureActive()
      if (broken is CancellationException) throw broken
      throw IOException(broken)
    } finally {
      open -= mine.toSet()
      mine.forEach { it.disconnect() }
    }
  }

  companion object {
    /** In words that help. */
    fun why(broken: Throwable, online: Boolean = isOnline()): String = when (broken) {
      is Trouble -> broken.message!!
      is Refused -> if (broken.status in setOf(401, 403)) tr("The server doesn't allow this. The link may have run out.") else tr("The server refuses ({0}). Try again later.", broken.status)
      is UnknownHostException -> tr("No connection. Try again when you are online.")
      is IOException -> if (online) tr("The connection breaks off again and again. Try again later.") else tr("No connection. Try again when you are online.")
      else -> tr("Something went wrong.")
    }

    /** What breaks off says different things on different phones, so Android is asked. If it can't be asked, the connection isn't to blame. */
    fun isOnline() = runCatching { App.app.getSystemService(ConnectivityManager::class.java).activeNetwork != null }.getOrDefault(true)
  }
}
