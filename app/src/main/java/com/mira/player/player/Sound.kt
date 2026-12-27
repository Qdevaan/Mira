package com.mira.player.player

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

  fun filters(voices: Voices, evenVolume: Boolean, listen: Boolean = false): String = listOfNotNull(
    // First, so that it hears the sound as it is
    if (listen) "@$EAR:lavfi=[astats=metadata=1:reset=1:length=0.05:measure_perchannel=none:measure_overall=RMS_level]" else null,
    speech(voices)?.let { "lavfi=[$it]" },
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
