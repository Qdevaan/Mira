package com.mira.player.player

import com.mira.player.said
import com.mira.player.data.Voices
import kotlin.math.cbrt
import kotlin.math.pow

/** Puts the sound filters together, in the way mpv's "af" wants them. */
object Sound {
  /** The name of the filter that tells how loud it is. */
  const val EAR = "ear"

  /** Twice as loud to the ear. */
  const val MOST = 2f

  /** mpv's volume for so many times the normal one. [fade] is what is left of it while it gets quieter. */
  fun volume(boost: Float, fade: Float = 1f): Double {
    // Ten decibels are heard as twice as loud. mpv takes the third power of what it is given
    val gain = 10.0.pow((boost - 1) * 10 / 20.0) * fade
    return 100 * cbrt(gain)
  }

  /** The middle of each band of the equalizer, in Hz. */
  val BANDS = listOf(60, 230, 910, 3_600, 12_000)

  /** Names for settings of it that many want, in dB. */
  val PRESETS = listOf(
    said("Flat") to listOf(0, 0, 0, 0, 0), said("Bass") to listOf(7, 4, 0, 0, 0), said("Crisp") to listOf(-2, -1, 1, 4, 5), said("Speech") to listOf(-6, -2, 4, 5, 0), said("Cinema") to listOf(5, 2, -1, 2, 4),
    said("Music") to listOf(4, 1, -1, 2, 4), said("Night") to listOf(-7, -3, 2, 2, -3),
    // Its own small speakers: no bass that only makes them rattle, and a little more of what sounds like one
    said("Phone") to listOf(-8, 5, 1, -1, 2),
  )

  /** What the ear hears besides [voices]. */
  data class Taste(val bands: List<Int> = emptyList(), val mono: Boolean = false, val balance: Int = 0, val headphones: Boolean = false)

  /** The highest tones need a fine sound, so it is made as fine first. What gets louder than there is room for is held back at the end. */
  fun equalizer(bands: List<Int>): String? {
    if (bands.all { it == 0 }) return null
    return "aformat=sample_rates=48000," + BANDS.zip(bands).filter { it.second != 0 }.joinToString(",") { (hz, db) -> "equalizer=f=$hz:t=o:w=1.8:g=$db" } + ",alimiter=limit=0.95:level=0"
  }

  /** Both sides the same, or one of them quieter. */
  fun sides(mono: Boolean, balance: Int): String? {
    if (!mono && balance == 0) return null
    val left = minOf(100, 100 - balance) / 100f
    val right = minOf(100, 100 + balance) / 100f
    val pan = if (mono) "FL=${left / 2}*FL+${left / 2}*FR|FR=${right / 2}*FL+${right / 2}*FR" else "FL=$left*FL|FR=$right*FR"
    return "aformat=channel_layouts=stereo,pan=stereo|$pan"
  }

  const val HEADPHONES = "aformat=channel_layouts=stereo,crossfeed=strength=0.3"

  fun filters(voices: Voices, evenVolume: Boolean, listen: Boolean = false, taste: Taste = Taste()): String = listOfNotNull(
    // First, so that it hears the sound as it is
    if (listen) "@$EAR:lavfi=[astats=metadata=1:reset=1:length=0.05:measure_perchannel=none:measure_overall=RMS_level]" else null,
    speech(voices)?.let { "lavfi=[$it]" },
    equalizer(taste.bands)?.let { "lavfi=[$it]" },
    if (taste.headphones) "lavfi=[$HEADPHONES]" else null,
    sides(taste.mono, taste.balance)?.let { "lavfi=[$it]" },
    if (evenVolume) "lavfi=[$EVEN]" else null,
  ).joinToString(",")

  /**
   * Speech is what both sides have in common. It is taken out into a middle channel of its own, and then
   * put back louder than the rest.
   */
  fun speech(voices: Voices): String? = when (voices) {
    Voices.OFF -> null
    Voices.CLEARER -> speech(original = "0.8", louder = "1.4", rest = "0.7", middle = "0.75")
    Voices.MUCH_CLEARER -> speech(original = "0.4", louder = "2", rest = "0.45", middle = "1")
  }

  private fun speech(original: String, louder: String, rest: String, middle: String) =
    "aformat=channel_layouts=stereo,dialoguenhance=original=$original:enhance=$louder:voice=4," +
      "pan=stereo|FL=$rest*FL+$middle*FC|FR=$rest*FR+$middle*FC,alimiter=limit=0.95"

  /** Raises what is quiet and lowers what is loud, slowly enough not to be heard at work. */
  const val EVEN = "dynaudnorm=f=250:g=17:p=0.9:m=8"
}
