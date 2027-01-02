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
  /** For subtitles made for another version of the film. */
  val subtitleSpeed: Double = 1.0,
  /** The encoding that was picked for them. */
  val letters: String? = null,
  val soundFile: String? = null,
  /** Shown above, in another language. */
  val secondSubtitles: String? = null,
  /** So that the next time it is shown as such from the first picture on. */
  val hdr: Boolean = false,
  /** The phone's video chip got so stuck with it that nothing went on any more. Since then it is left out. */
  val soft: Boolean = false,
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

/** The colours of the app. [FILM] takes them from the picture of the film, [PLAIN] is white, or black on light. */
enum class Tint { FILM, PLAIN, PINK, RED, ORANGE, YELLOW, LIME, GREEN, TEAL, BLUE, PURPLE, PHONE }

enum class Ink { WHITE, YELLOW, CYAN, GREEN, GREY }

/** What sets the letters apart from the picture. */
enum class Edge { OUTLINE, SHADOW, BOX, NONE }

enum class Letters { PLAIN, SERIF, TYPEWRITER, HANDWRITING }

@Serializable
data class SubtitleLook(
  val scale: Double = 1.0,
  /** 100 is at the bottom of the picture, 0 at the top. */
  val position: Int = 100,
  val yellow: Boolean = false,
  val box: Boolean = false,
  val bold: Boolean = false,
  /** Null takes what older versions remembered in [yellow] and [box]. */
  val ink: Ink? = null,
  val edge: Edge? = null,
  val letters: Letters = Letters.PLAIN,
  /** Long lines go on below instead of beyond the screen. */
  val wrap: Boolean = true,
  /** How much of the screen a line may take, in percent. */
  val width: Int = 100,
  /** In the black bar below the picture, if there is one. */
  val inBars: Boolean = true,
  /** Also for subtitles that bring a look of their own. */
  val everywhere: Boolean = false,
  /** Without "[door creaks]" and who speaks. */
  val onlySpeech: Boolean = false,
) {
  val colour: Ink get() = ink ?: if (yellow) Ink.YELLOW else Ink.WHITE
  val border: Edge get() = edge ?: if (box) Edge.BOX else Edge.OUTLINE

  /** So far up that they stand at the top, and grow downwards. */
  val atTop: Boolean get() = position < TOP

  companion object {
    const val TOP = 15
    const val MIDDLE = 55
  }
}

/** Each from -100 to 100. Zero is as the video has it. */
@Serializable
data class PictureLook(val brightness: Int = 0, val contrast: Int = 0, val colour: Int = 0, val gamma: Int = 0, val hue: Int = 0)

/** How the player turns with the phone. */
enum class Turning { VIDEO, SIDEWAYS, PHONE }

/** When subtitles are there from the start. [FOREIGN] is only if the sound isn't in a language one asked for. */
enum class Shown { ON, FOREIGN, OFF }

/** What can stand at the top of the player, to have it at hand. */
enum class Shortcut { SPEED, FILL, LOCK, ROTATE, FLOAT, SNAPSHOT, SOUND_ONLY, SLEEP, REPEAT, BOOKMARKS, PICTURE, EQUALIZER, FAVOURITE }

@Serializable
data class Settings(
  /** The language of the app, such as "ur". Empty is the phone's. */
  val language: String = "",
  val look: Look = Look.DARK,
  val tint: Tint = Tint.FILM,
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
  /** How subtitles are written from the speech, and whether all of them at once. */
  val hear: Spoken.How = Spoken.How(),
  val hearAll: Boolean = false,
  /** For OpenSubtitles.com, if the app was built without one. */
  val subtitleKey: String = "",
  /** How many a download uses at once. */
  val connections: Int = 8,
  /** How many downloads go on at the same time. */
  val downloads: Int = 2,
  /** Downloads also where each byte costs something. */
  val loadAnywhere: Boolean = false,
  /** For all downloads together, in KB a second. 0 is as fast as it goes. */
  val speedLimit: Int = 0,
  /** How high the picture is that one took the last time. */
  val quality: Int = Offerings.USUAL,
  /** Folders that one picked oneself, by the [FileKind]s that go there. */
  val folders: Map<String, String> = emptyMap(),
  /** Tells on the first page that Android hides some files. */
  val tipFiles: Boolean = true,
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
  val picture: PictureLook = PictureLook(),
  /** Two half pictures into a whole one, for old recordings of television. */
  val deinterlace: Boolean = false,
  /** Between the pictures of the video, for screens that show more than it has. */
  val smooth: Boolean = false,
  /** In dB, from the lowest tones to the highest. See Sound.BANDS. */
  val equalizer: List<Int> = emptyList(),
  val mono: Boolean = false,
  /** -100 is only the left side, 100 only the right one. */
  val balance: Int = 0,
  /** A little of each side in the other ear, as in a room. */
  val headphones: Boolean = false,
  /** Languages to begin with, such as "en". Null is what the video says, or the phone's for subtitles. */
  val soundLanguage: String? = null,
  val textLanguage: String? = null,
  val shown: Shown = Shown.ON,
  /** For videos that weren't watched before. */
  val startSpeed: Double = 1.0,
  val goOn: Boolean = true,
  val turning: Turning = Turning.VIDEO,
  val swipeLevels: Boolean = true,
  /** Volume at the left and brightness at the right. */
  val swapSides: Boolean = false,
  val swipeSeek: Boolean = true,
  val pinch: Boolean = true,
  val doubleTap: Boolean = true,
  /** While a finger rests on the video. 0 is not at all. */
  val holdSpeed: Double = 2.0,
  /** In seconds. */
  val hideAfter: Int = 4,
  /** At the right of the timeline what is left, and not how long it is. */
  val remaining: Boolean = false,
  /** The time of day and the battery at the top of the player. */
  val clock: Boolean = false,
  val shortcuts: List<Shortcut> = listOf(Shortcut.SPEED, Shortcut.FILL),
  /** Where the videos of a folder show up, by [Places.keyOf]. Only what was picked by hand. */
  val places: Map<String, Spot> = emptyMap(),
  /** The tab with the personal videos opens with a fingerprint only. */
  val lockPersonal: Boolean = false,
  /** Says once why the camera's videos are on a page of their own. */
  val tipPersonal: Boolean = true,
  /** Folders of lectures, by [Places.keyOf], each with the speed that one watches all of them at. */
  val lectures: Map<String, Double> = emptyMap(),
  val kids: Kids = Kids(),
  /** The gestures were shown once. */
  val guided: Boolean = false,
)

/** A value kept in a small file. Reading never waits; writing happens in the background, whole or not at all. */
class Kept<T>(private val file: File, private val serializer: KSerializer<T>, private val empty: T, scope: CoroutineScope) {
  private val value = MutableStateFlow(read())
  val flow: StateFlow<T> = value.asStateFlow()
  val now: T get() = value.value

  private val changed = Channel<Unit>(Channel.CONFLATED)

  init {
    scope.launch { for (now in changed) write() }
  }

  fun change(how: (T) -> T) {
    value.update(how)
    changed.trySend(Unit)
  }

  /** It is written down once this is done. Only for the last moment before the app ends, and not on the main thread otherwise. */
  fun keep(how: (T) -> T) {
    value.update(how)
    write()
  }

  private fun read(): T {
    if (!file.exists()) return empty
    return runCatching { JSON.decodeFromString(serializer, file.readText()) }.getOrElse {
      // Put aside rather than written over
      file.copyTo(File(file.path + ".damaged"), overwrite = true)
      empty
    }
  }

  /** Always what it is now, so that nothing older can end up over it. */
  @Synchronized
  private fun write() {
    runCatching {
      val new = File(file.path + ".new")
      new.writeText(JSON.encodeToString(serializer, value.value))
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
