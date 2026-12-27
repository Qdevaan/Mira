package com.mira.player.data

/** How small a video can be made. [side] is the shorter one of the picture. */
data class Shrink(val side: Int, val bitrate: Int, val bytes: Long, val kind: Kind = Kind.HEVC) {
  /** The first one needs less room, the other one nearly every phone can make. */
  enum class Kind { HEVC, H264 }

  /** Some phones do less than they were asked for, and don't say so. */
  fun isMet(width: Int, height: Int): Boolean = minOf(width, height) >= side * 9 / 10

  companion object {
    private const val SOUND = 160_000

    /** What HEVC needs for a picture that still looks good. */
    private val RATES = listOf(2160 to 14_000_000, 1440 to 8_000_000, 1080 to 4_500_000, 720 to 2_200_000, 480 to 1_000_000)

    /**
     * Only what is worth it: at least a quarter smaller than now, and never larger than the picture is.
     * [maker] tells what the phone can make in that size, if anything.
     */
    fun of(video: Video, maker: (long: Int, short: Int) -> Kind? = { _, _ -> Kind.HEVC }): List<Shrink> {
      if (video.durationMs <= 0 || video.size <= 0) return emptyList()
      val short = minOf(video.width, video.height)
      val long = maxOf(video.width, video.height)
      return RATES.filter { (side, _) -> short <= 0 && side <= 1080 || side <= short }.mapNotNull { (side, best) ->
        val kind = maker(if (short > 0) side * long / short else side * 16 / 9, side) ?: return@mapNotNull null
        val rate = if (kind == Kind.HEVC) best else best * 3 / 2
        Shrink(side, rate, (rate + SOUND) / 8L * video.durationMs / 1000, kind)
      }.filter { it.bytes < video.size * 3 / 4 }.take(3)
    }
  }
}
