package com.mira.player.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** What is remembered of a video. */
@Serializable
data class Seen(
  val positionMs: Long = 0,
  val durationMs: Long = 0,
  /** When it was last watched, in ms since 1970. */
  val at: Long = 0,
  val done: Boolean = false,
  /** The number of the track, "no", or null for whatever fits best. */
  val audio: String? = null,
  val subtitles: String? = null,
  val subtitleFile: String? = null,
  val speed: Double = 1.0,
  val subtitleDelay: Double = 0.0,
  /** Shown above, in another language. */
  val secondSubtitles: String? = null,
  /** So that the next time it is shown as such from the first picture on. */
  val hdr: Boolean = false,
) {
  val part: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

  /** Neither just looked into nor finished. */
  val begun: Boolean get() = !done && positionMs >= 10_000

  companion object {
    /** The credits don't have to be sat through. */
    fun isDone(positionMs: Long, durationMs: Long): Boolean =
      durationMs > 0 && (positionMs >= durationMs * 0.95 || (durationMs > 300_000 && durationMs - positionMs < 30_000))
  }
}

enum class Decoding { AUTO, HARDWARE, SOFTWARE }

enum class Voices { OFF, CLEARER, MUCH_CLEARER }

/** For small videos on a large screen. [DRAWN] is for anime and cartoons. */
enum class Sharper { OFF, ON, DRAWN }

/** Easier on the eyes in the dark. */
enum class Comfort { OFF, SOFT, STRONG }

enum class SortBy { NEWEST, NAME, LONGEST, LARGEST }

enum class Look { DARK, BLACK, LIGHT, PHONE }

/** The one colour of the app. [PLAIN] is white, or black on light. */
enum class Tint { PLAIN, YELLOW, RED, GREEN, BLUE, PHONE }

@Serializable
data class SubtitleLook(
  val scale: Double = 1.0,
  /** 100 is at the bottom of the picture, 0 at the top. */
  val position: Int = 100,
  val yellow: Boolean = false,
  val box: Boolean = false,
  val bold: Boolean = false,
)

@Serializable
data class Settings(
  val look: Look = Look.DARK,
  val tint: Tint = Tint.PLAIN,
  val decoding: Decoding = Decoding.AUTO,
  val skipSeconds: Int = 10,
  val playNext: Boolean = true,
  val floatWhenLeaving: Boolean = true,
  val helpWhenSkippingBack: Boolean = true,
  val voices: Voices = Voices.OFF,
  val evenVolume: Boolean = false,
  val subtitleLook: SubtitleLook = SubtitleLook(),
  val sortBy: SortBy = SortBy.NEWEST,
  /** The colours of the picture, softly, where there would be black bars. */
  val glow: Boolean = false,
  val skipIntros: Boolean = false,
  /** The language to look for subtitles in, such as "en". The phone's if none was picked. */
  val subtitleLanguage: String? = null,
  /** For OpenSubtitles.com, if the app was built without one. */
  val subtitleKey: String = "",
  /** How many a download uses at once. */
  val connections: Int = 8,
  val sharper: Sharper = Sharper.OFF,
  val comfort: Comfort = Comfort.OFF,
  /** Cuts off the black bars that are part of the video itself. */
  val cutBars: Boolean = false,
  val skipSilence: Boolean = false,
  /** Goes from line to line, and lets words be looked up. */
  val learn: Boolean = false,
  /** Below zero the sound comes earlier. */
  val soundDelayMs: Int = 0,
  /** The same for Bluetooth, where sound arrives late. */
  val bluetoothDelayMs: Int = 0,
  /** HDR videos as bright as the screen can. */
  val hdr: Boolean = true,
  /** Asks for posters by the names of films and shows. Off until it is wanted, because names leave the phone. */
  val posters: Boolean = false,
  /** The whole app opens with a fingerprint only. */
  val lock: Boolean = false,
)

/** A value kept in a small file. Reading never waits; writing happens in the background, whole or not at all. */
class Kept<T>(private val file: File, private val serializer: KSerializer<T>, private val empty: T, scope: CoroutineScope) {
  private val value = MutableStateFlow(read())
  val flow: StateFlow<T> = value.asStateFlow()
  val now: T get() = value.value

  private val toWrite = Channel<T>(Channel.CONFLATED)

  init {
    scope.launch { for (latest in toWrite) write(latest) }
  }

  fun change(how: (T) -> T) {
    value.update(how)
    toWrite.trySend(value.value)
  }

  private fun read(): T {
    if (!file.exists()) return empty
    return runCatching { JSON.decodeFromString(serializer, file.readText()) }.getOrElse {
      // Put aside rather than written over
      file.copyTo(File(file.path + ".damaged"), overwrite = true)
      empty
    }
  }

  private fun write(latest: T) {
    runCatching {
      val new = File(file.path + ".new")
      new.writeText(JSON.encodeToString(serializer, latest))
      if (!new.renameTo(file)) {
        file.delete()
        new.renameTo(file)
      }
    }
  }

  companion object {
    val JSON = Json {
      ignoreUnknownKeys = true
      coerceInputValues = true
    }
  }
}

/** The fixed limit keeps the file small. What was watched longest ago goes first. */
fun Map<String, Seen>.with(key: String, seen: Seen, most: Int = 5000): Map<String, Seen> {
  val all = this + (key to seen)
  return if (all.size <= most) all else all.entries.sortedByDescending { it.value.at }.take(most).associate { it.key to it.value }
}
