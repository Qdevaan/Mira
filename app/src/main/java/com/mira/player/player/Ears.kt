package com.mira.player.player

import android.os.Build
import java.io.File

/** Writes down what is said, on the phone itself. What does that is whisper.cpp, with a model of OpenAI's Whisper. */
object Ears {
  private val there by lazy { runCatching { System.loadLibrary("ears") }.isSuccess }

  /** Phones from before about 2018 can't, and would take longer for it than the film is. */
  val possible: Boolean by lazy {
    if (Build.SUPPORTED_ABIS.first() != "arm64-v8a") return@lazy true
    val can = runCatching { File("/proc/cpuinfo").useLines { lines -> lines.first { it.startsWith("Features") } }.split(' ') }.getOrDefault(emptyList())
    "asimddp" in can && "asimdhp" in can
  }

  data class Line(val fromMs: Long, val toMs: Long, val text: String)

  /** All of what is in a piece of sound. */
  class Heard(val language: String?, val lines: List<Line>)

  /** With one model, for one listener at a time. */
  class Pair(model: File) : AutoCloseable {
    private var handle = if (there) open(model.path) else 0L
    val works: Boolean get() = handle != 0L

    /** Null if it was stopped. Without a [language] it finds that out by itself. [most] is how many letters a line may have. */
    fun hear(sound: ShortArray, language: String?, english: Boolean, most: Int): Heard? {
      val count = hear(handle, sound, sound.size, language, english, most, THREADS)
      if (count < 0) return null
      val lines = List(count) { Line(from(handle, it), to(handle, it), text(handle, it).decodeToString().trim()) }
      return Heard(language(handle), lines)
    }

    /** From another thread. It doesn't begin again after that. */
    @Synchronized
    fun stop() {
      if (handle != 0L) stop(handle)
    }

    @Synchronized
    override fun close() {
      if (handle != 0L) close(handle)
      handle = 0
    }
  }

  /** Some are left for the video. */
  private val THREADS = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)

  private external fun open(path: String): Long
  private external fun close(handle: Long)
  private external fun stop(handle: Long)
  private external fun hear(handle: Long, sound: ShortArray, count: Int, language: String?, english: Boolean, most: Int, threads: Int): Int
  private external fun language(handle: Long): String?
  private external fun text(handle: Long, line: Int): ByteArray
  private external fun from(handle: Long, line: Int): Long
  private external fun to(handle: Long, line: Int): Long
}
