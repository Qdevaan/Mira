package com.mira.player.loading

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.mira.player.data.Codec
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale

/** A part of a stream with a clock of its own. */
internal class Stretch(val files: List<File>, val seconds: Double)

/** The pieces of a picture or of a sound. [picture] and [sound] say what of them is wanted. */
internal class Reel(val stretches: List<Stretch>, val picture: Boolean, val sound: Boolean, val language: String? = null)

/**
 * Counts the pieces of a sound, each [length] µs long, because several may claim to begin at the same time.
 * What was there before ended with a piece at [before].
 */
internal class Beat(private val length: Double, before: Long?) {
  private var next = before?.let { it + length }
  private var begun = false

  /** When a piece begins that claims [time]. Null if something else sounds then. */
  fun at(time: Long): Long? {
    val due = next
    val at = when {
      due == null -> time.toDouble()
      // A new part may begin a little before the last one ended
      !begun && time < due - length / 2 -> return null
      // Nothing was to be heard for a while
      time > due + length / 2 -> time.toDouble()
      else -> due
    }
    begun = true
    next = at + length
    return at.toLong()
  }
}

/** Pieces of AAC sound as they are in streams, each with a note about itself in front. */
internal object Adts {
  data class Piece(val at: Int, val size: Int)

  /** The pieces without their notes. None if this is something else. */
  fun pieces(size: Int, byte: (Int) -> Byte): List<Piece> {
    fun of(place: Int) = byte(place).toInt() and 0xFF
    val all = ArrayList<Piece>()
    var at = 0
    while (at + 7 <= size) {
      if (of(at) != 0xFF || of(at + 1) and 0xF6 != 0xF0) break
      val note = if (of(at + 1) and 1 != 0) 7 else 9
      val length = (of(at + 3) and 3 shl 11) or (of(at + 4) shl 3) or (of(at + 5) shr 5)
      if (length < note || at + length > size) break
      if (length > note) all += Piece(at + note, length - note)
      at += length
    }
    return all
  }
}

/** Puts the picture and the sounds of a stream into one file, as they are. Nothing gets worse. */
internal object Join {
  /** [beats] says how long a piece of a sound is, in µs, where Android only guesses when each begins. */
  private class Open(
    val reel: Reel, val source: MediaExtractor, val pieces: Joined, val clock: Long, val tracks: Map<Int, Int>, val sounds: Set<Int>, val beats: Map<Int, Double>,
  ) {
    /** When the clock begins for this one, in µs. */
    val first: Long get() = clock + source.sampleTime.coerceAtLeast(0)
  }

  /** Returns what the clock says where the first stretch begins, in seconds. Subtitles go by it. */
  fun run(reels: List<Reel>, into: FileDescriptor, container: Codec.Container, goOn: () -> Boolean, onPart: (Float) -> Unit): List<Double> {
    val whole = reels.maxOf { reel -> reel.stretches.sumOf { it.seconds } }.coerceAtLeast(1.0) * 1_000_000
    val writer = MediaMuxer(into, if (container == Codec.Container.WEBM) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    val buffer = ByteBuffer.allocateDirect(12 * 1024 * 1024)
    val info = MediaCodec.BufferInfo()
    // By the reel and the number of its track, so that every stretch finds them again
    val tracks = LinkedHashMap<String, Int>()
    val last = HashMap<Int, Long>()
    val steps = HashMap<Int, Long>()
    val clocks = ArrayList<Double>()
    var started = false
    try {
      for (section in 0 until reels.maxOf { it.stretches.size }) {
        val open = ArrayList<Open>()
        try {
          reels.forEachIndexed { n, reel -> reel.stretches.getOrNull(section)?.let { open += open(n, reel, it, writer, tracks, started) } }
          if (open.isEmpty() || open.all { it.tracks.isEmpty() }) {
            if (section == 0) throw IOException("there is neither picture nor sound")
            continue
          }
          if (!started) writer.start()
          started = true
          val counts = HashMap<Int, Beat>()
          val together = open.minOf { it.first }
          val starts = open.associateWith { one ->
            // Each has its own beginning only if they obviously don't go by the same clock
            val base = if (one.first - together < 10_000_000) together else one.first
            (one.reel.stretches.take(section).sumOf { it.seconds } * 1_000_000).toLong() + one.clock - base
          }
          clocks += together / 1_000_000.0
          while (true) {
            if (!goOn()) throw InterruptedException()
            // Always what comes first, so that the picture and its sound lie next to each other
            val one = open.filter { it.source.sampleTrackIndex >= 0 }.minByOrNull { it.source.sampleTime + starts.getValue(it) } ?: break
            val from = one.source.sampleTrackIndex
            val track = one.tracks[from]
            if (track != null) {
              val claimed = (one.source.sampleTime + starts.getValue(one)).coerceAtLeast(0)
              val beat = one.beats[from]
              val flags = if (one.source.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
              val size = one.source.readSampleData(buffer, 0)
              // Of a television stream, Android hands out several pieces of sound as one. In a file each has to stand for itself
              val pieces = (if (beat != null && size > 0) Adts.pieces(size) { buffer.get(it) } else emptyList()).ifEmpty { listOf(Adts.Piece(0, size)) }
              for ((n, piece) in pieces.withIndex()) {
                var time = claimed
                if (beat != null) time = counts.getOrPut(track) { Beat(beat, last[track]) }.at(claimed + (n * beat).toLong()) ?: continue
                // Sound that goes backwards isn't accepted, nor two pieces of it at the same time. Where Android mixes that up, it goes on as before
                if (beat == null && from in one.sounds) last[track]?.let { before ->
                  if (time < before + 1_000) time = before + (steps[track] ?: 1_000) else steps[track] = minOf(time - before, 100_000)
                }
                last[track] = time
                if (piece.size > 0) {
                  info.set(piece.at, piece.size, time, flags)
                  writer.writeSampleData(track, buffer, info)
                }
                onPart((time / whole).toFloat().coerceIn(0f, 1f))
              }
            }
            one.source.advance()
          }
        } finally {
          open.forEach {
            it.source.release()
            it.pieces.close()
          }
        }
      }
      writer.stop()
      started = false
      return clocks
    } finally {
      if (started) runCatching { writer.stop() }
      writer.release()
    }
  }

  private fun open(number: Int, reel: Reel, stretch: Stretch, writer: MediaMuxer, tracks: MutableMap<String, Int>, started: Boolean): Open {
    val pieces = Joined(stretch.files)
    val source = MediaExtractor()
    try {
      source.setDataSource(pieces.forAndroid())
      val head = ByteArray(minOf(pieces.size, 512L * 1024).toInt())
      var held = 0
      while (held < head.size) held += pieces.read(held.toLong(), head, held, head.size - held).also { if (it <= 0) throw IOException("it is cut off") }
      // Only pieces of television streams have one
      val clock = Clock.first(head)
      val mine = HashMap<Int, Int>()
      var pictures = 0
      val sounds = HashSet<Int>()
      val beats = HashMap<Int, Double>()
      for (i in 0 until source.trackCount) {
        val format = source.getTrackFormat(i)
        val picture = format.kind.startsWith("video/")
        if (!(picture && reel.picture || format.kind.startsWith("audio/") && reel.sound)) continue
        // One picture is enough
        if (picture && pictures > 0) continue
        val name = "$number " + if (picture) "picture ${pictures++}" else "sound ${sounds.size}"
        if (!started) {
          // Without one, Android calls everything English
          val language = reel.language?.let { runCatching { Locale.forLanguageTag(it).isO3Language }.getOrNull() }?.ifEmpty { null }
          if (language != null || !format.containsKey(MediaFormat.KEY_LANGUAGE)) format.setString(MediaFormat.KEY_LANGUAGE, language ?: "und")
          tracks[name] = writer.addTrack(format)
        }
        mine[i] = tracks[name] ?: continue
        if (!picture) {
          sounds += i
          if (clock != null) beat(format)?.let { beats[i] = it }
        }
        source.selectTrack(i)
      }
      return Open(reel, source, pieces, (clock ?: 0) * 100 / 9, mine, sounds, beats)
    } catch (failed: Exception) {
      source.release()
      pieces.close()
      throw failed
    }
  }

  private fun beat(format: MediaFormat): Double? {
    val samples = when (format.kind) {
      "audio/mp4a-latm" -> 1024
      "audio/ac3" -> 1536
      else -> return null
    }
    val rate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
    return if (rate > 0) samples * 1_000_000.0 / rate else null
  }

  private val MediaFormat.kind: String get() = getString(MediaFormat.KEY_MIME).orEmpty()
}
