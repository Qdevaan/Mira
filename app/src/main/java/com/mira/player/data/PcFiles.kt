package com.mira.player.data

import android.net.Uri
import android.util.Log
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import javax.net.SocketFactory

/** A file on a PC, for one reader at a time. */
class PcFile(private val pcs: Pcs, private val place: Place) : Bits {
  private var file = pcs.open(place)
  override val size = file.length
  private val ahead = Ahead(size) { from, into, length ->
    try {
      fetch(from, into, length)
    } catch (e: Exception) {
      Log.i("Mira", "the file on the PC is opened once more: $e")
      runCatching { file.close() }
      file = pcs.open(place)
      fetch(from, into, length)
    }
  }

  private fun fetch(from: Long, into: ByteArray, length: Int) {
    var done = 0
    while (done < length) {
      val got = file.read(into, from + done, done, length - done)
      if (got <= 0) throw IOException("the file ends too early")
      done += got
    }
  }

  @Synchronized
  fun read(from: Long, length: Int, into: ByteArray, at: Int): Int = ahead.read(from, length, into, at)

  override fun read(into: ByteBuffer, from: Long): Int {
    val got = read(from, into.remaining(), into.array(), into.arrayOffset() + into.position())
    into.position(into.position() + got)
    return got
  }

  @Synchronized
  override fun close() {
    runCatching { file.close() }
  }
}

/** Null for what isn't on a PC. */
fun Pcs.file(uri: Uri): PcFile? = Place.of(uri)?.let { PcFile(this, it) }

/** Doesn't wait for minutes for a PC that is off. */
internal object Quick : SocketFactory() {
  private const val WAIT_MS = 5_000

  override fun createSocket() = Socket()
  override fun createSocket(host: String, port: Int) = Socket().apply { connect(InetSocketAddress(host, port), WAIT_MS) }
  override fun createSocket(host: InetAddress, port: Int) = Socket().apply { connect(InetSocketAddress(host, port), WAIT_MS) }
  override fun createSocket(host: String, port: Int, here: InetAddress?, herePort: Int) = createSocket(host, port)
  override fun createSocket(host: InetAddress, port: Int, here: InetAddress?, herePort: Int) = createSocket(host, port)
}
