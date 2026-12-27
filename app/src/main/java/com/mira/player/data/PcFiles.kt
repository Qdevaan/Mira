package com.mira.player.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import com.mira.player.App
import java.io.FileNotFoundException
import java.io.IOException
import javax.net.SocketFactory
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** Hands out files on a PC as if they were on the phone, so that everything that plays, shows or reads a video works with them. Only for the app itself. */
class PcFiles : ContentProvider() {
  override fun onCreate() = true

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val place = Place.of(uri)
    if (place == null || mode != "r") throw FileNotFoundException(uri.toString())
    val thread = HandlerThread("a file on the PC").apply { start() }
    try {
      val reading = Reading(place) { thread.quitSafely() }
      return requireContext().getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, reading, Handler(thread.looper))
    } catch (e: Exception) {
      thread.quitSafely()
      Log.w("Mira", "can't open a file on the PC", e)
      throw FileNotFoundException(uri.toString()).apply { initCause(e) }
    }
  }

  private class Reading(private val place: Place, private val onEnd: () -> Unit) : ProxyFileDescriptorCallback() {
    private var file = App.app.pcs.open(place)
    private val size = file.length
    private val ahead = Ahead(size) { from, into, length ->
      try {
        fetch(from, into, length)
      } catch (e: Exception) {
        Log.i("Mira", "the file on the PC is opened once more", e)
        runCatching { file.close() }
        file = App.app.pcs.open(place)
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

    override fun onGetSize() = size

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int = try {
      ahead.read(offset, size, data)
    } catch (e: Exception) {
      Log.w("Mira", "can't read from the PC", e)
      throw ErrnoException("read", OsConstants.EIO)
    }

    override fun onRelease() {
      runCatching { file.close() }
      onEnd()
    }
  }

  override fun getType(uri: Uri) = if (Place.of(uri) != null) "video/*" else null

  override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor =
    MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(uri.lastPathSegment)) }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
}

/** Doesn't wait for minutes for a PC that is off. */
internal object Quick : SocketFactory() {
  private const val WAIT_MS = 5_000

  override fun createSocket() = Socket()
  override fun createSocket(host: String, port: Int) = Socket().apply { connect(InetSocketAddress(host, port), WAIT_MS) }
  override fun createSocket(host: InetAddress, port: Int) = Socket().apply { connect(InetSocketAddress(host, port), WAIT_MS) }
  override fun createSocket(host: String, port: Int, here: InetAddress?, herePort: Int) = createSocket(host, port)
  override fun createSocket(host: InetAddress, port: Int, here: InetAddress?, herePort: Int) = createSocket(host, port)
}
