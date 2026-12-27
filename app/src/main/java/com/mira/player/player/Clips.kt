package com.mira.player.player

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.data.file
import com.mira.player.data.forAndroid
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** Takes a part out of a video as it is, without making the picture anew. So it is quick, and nothing gets worse. */
object Clips {
  /** Returns where the clip begins, which can be a little earlier: a video can only be cut where a whole picture is. */
  fun cut(context: Context, video: Video, fromMs: Long, toMs: Long, name: String): Long {
    val file = context.cacheDir.resolve("clip.mp4")
    try {
      val start = copy(context, video, fromMs * 1000, toMs * 1000, file)
      save(context, file, name)
      return start / 1000
    } finally {
      file.delete()
    }
  }

  private fun copy(context: Context, video: Video, from: Long, to: Long, into: File): Long {
    val source = MediaExtractor()
    var writer: MediaMuxer? = null
    var started = false
    try {
      App.app.pcs.file(video.uri)?.let { source.setDataSource(it.forAndroid()) } ?: source.setDataSource(context, video.uri, null)
      val formats = (0 until source.trackCount).map(source::getTrackFormat)
      val picture = formats.indexOfFirst { it.kind.startsWith("video/") }
      if (picture < 0) throw IOException("there is no picture")
      val sound = formats.indexOfFirst { it.kind.startsWith("audio/") }
      writer = MediaMuxer(into.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      val tracks = HashMap<Int, Int>()
      tracks[picture] = writer.addTrack(formats[picture])
      // A clip without its sound would be a surprise, so what can't be taken along ends it here
      if (sound >= 0) tracks[sound] = writer.addTrack(formats[sound])
      if (formats[picture].containsKey(MediaFormat.KEY_ROTATION)) writer.setOrientationHint(formats[picture].getInteger(MediaFormat.KEY_ROTATION))
      tracks.keys.forEach(source::selectTrack)
      source.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

      val most = tracks.keys.maxOf { formats[it].let { f -> if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0 } }
      val buffer = ByteBuffer.allocateDirect(maxOf(most, 8 * 1024 * 1024))
      val info = MediaCodec.BufferInfo()
      writer.start()
      started = true
      var start = -1L
      val over = HashSet<Int>()
      while (over.size < tracks.size) {
        val track = source.sampleTrackIndex
        if (track < 0) break
        val time = source.sampleTime
        if (track == picture && start < 0) start = time
        if (time > to) {
          over += track
        } else if (start in 0..time && track !in over) {
          info.set(0, source.readSampleData(buffer, 0), time - start, if (source.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
          writer.writeSampleData(tracks.getValue(track), buffer, info)
        }
        if (!source.advance()) break
      }
      if (start < 0) throw IOException("there was nothing in between")
      writer.stop()
      started = false
      return start
    } finally {
      if (started) runCatching { writer?.stop() }
      writer?.release()
      source.release()
    }
  }

  private val MediaFormat.kind: String get() = getString(MediaFormat.KEY_MIME).orEmpty()

  private fun save(context: Context, clip: File, name: String) {
    val values = ContentValues().apply {
      put(MediaStore.Video.Media.DISPLAY_NAME, name)
      put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
      if (Build.VERSION.SDK_INT >= 29) {
        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Mira")
      } else {
        @Suppress("DEPRECATION")
        val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).resolve("Mira").apply { mkdirs() }
        @Suppress("DEPRECATION")
        put(MediaStore.Video.Media.DATA, folder.resolve(name).path)
      }
    }
    val all = context.contentResolver
    val new = all.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no place for the clip")
    all.openOutputStream(new)?.use { to -> clip.inputStream().use { it.copyTo(to) } } ?: throw IOException("the clip can't be written")
  }
}
