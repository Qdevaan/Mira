package com.mira.player.player

import com.mira.player.tr
import com.mira.player.ui.Known
import java.util.Locale

/** What people call the kinds of files, pictures and sounds that the engine has its own names for. */
internal object Called {
  private val FILES = mapOf(
    "matroska" to "MKV", "mov" to "MP4", "mpegts" to "TS", "mpeg" to "MPG", "asf" to "WMV", "rm" to "RealMedia", "ogg" to "OGG", "hls" to "HLS stream", "dash" to "DASH stream",
    "lavfi" to "Test picture", "mxf" to "MXF", "avi" to "AVI", "flv" to "FLV",
  )

  /** Endings that are only another name for one of these. */
  private val ENDINGS = mapOf(
    "matroska" to setOf("mkv", "webm", "mk3d", "mka"), "mov" to setOf("mp4", "m4v", "mov", "3gp", "3g2", "m4a", "f4v"), "mpegts" to setOf("ts", "m2ts", "mts", "tp"),
    "mpeg" to setOf("mpg", "mpeg", "vob", "evo"), "asf" to setOf("wmv", "asf", "wma"), "rm" to setOf("rm", "rmvb", "ra"), "ogg" to setOf("ogg", "ogv", "ogm", "opus", "oga"),
  )

  /** [format] may be a whole list of names for the same. How the file ends is what people know it by, if that is true. */
  fun file(format: String?, name: String): String? {
    val names = format?.lowercase()?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    val first = names.firstOrNull() ?: return null
    val ending = name.substringAfterLast('.', "").lowercase()
    if (ending.isNotEmpty() && (ending in names || ending in ENDINGS[first].orEmpty())) return if (ending == "webm") "WebM" else ending.uppercase()
    return FILES[first] ?: first.uppercase()
  }

  private val CODECS = (Known.pictures + Known.sounds).associate { (name, codec) -> codec to name }

  fun codec(codec: String?): String? {
    val name = codec?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    return CODECS[name] ?: when {
      name.startsWith("pcm_") -> "PCM"
      name.startsWith("wma") -> "WMA"
      name.startsWith("wmv") -> "Windows Media"
      name.startsWith("rv") -> "RealVideo"
      name.startsWith("dsd_") -> "DSD"
      name.startsWith("amr") -> "AMR"
      name.startsWith("msmpeg4") -> "DivX 3"
      name.startsWith("vp6") -> "On2 VP6"
      name == "mp1" || name == "mp3float" -> name.take(3).uppercase()
      else -> name.replace('_', ' ').uppercase()
    }
  }

  fun channels(count: Int?): String? = when (count) {
    null, 0 -> null
    1 -> "mono"
    2 -> "stereo"
    6 -> "5.1"
    7 -> "6.1"
    8 -> "7.1"
    else -> tr("{0} channels", count)
  }

  fun rate(pictures: Double): String = String.format(Locale.ROOT, "%.3f", pictures).trimEnd('0').trimEnd('.') + " fps"

  fun pitch(rate: Int): String = String.format(Locale.ROOT, "%.1f", rate / 1000.0).removeSuffix(".0") + " kHz"
}

/** Sound and pictures without a file around them, which the engine doesn't always know by their beginning. */
internal object Bare {
  private val KINDS = mapOf(
    "dts" to "dts", "dtshd" to "dtshd", "dtsma" to "dts", "dtsx" to "dts", "thd" to "truehd", "truehd" to "truehd", "mlp" to "mlp", "ac3" to "ac3", "eac3" to "eac3", "ec3" to "eac3", "aac" to "aac",
    "h264" to "h264", "264" to "h264", "avc" to "h264", "h265" to "hevc", "265" to "hevc", "hevc" to "hevc", "h266" to "vvc", "266" to "vvc", "vvc" to "vvc", "obu" to "obu", "m2v" to "mpegvideo",
    "m1v" to "mpegvideo", "mp3" to "mp3", "vc1" to "vc1", "h263" to "h263",
  )

  fun kindOf(name: String): String? = KINDS[name.substringAfterLast('.', "").lowercase()]
}
