package com.mira.player.data

/** Where the videos of a folder show up: with everything else, on a page of their own, or not at all. */
enum class Spot { MAIN, PERSONAL, NOWHERE }

/** Films belong on the first page. What the camera and the messengers leave on a phone mostly doesn't. */
object Places {
  /** Stands for all folders that were put out of sight, among those that were picked by hand. No folder can be called like this. */
  const val TUCKED = "."

  /** Where the folder is, without the part that differs between phones. */
  fun keyOf(video: Video): String {
    val folder = video.path?.substringBeforeLast('/', "").orEmpty()
    return folder.replace(Regex("""^/storage/(emulated/\d+|[^/]+)/?"""), "").ifEmpty { video.folder }
  }

  private val MESSENGERS = listOf(
    "whatsapp", "telegram", "instagram", "snapchat", "messenger", "facebook", "signal", "viber", "wechat", "weixin", "imo", "threema", "skype", "line",
    "screenrecord", "screen record", "screenrecorder", "screen recorder", "bluetooth", "quick share",
  )

  /** What a folder is for, as far as its name tells. One that was put out of sight stays there until somebody says otherwise. */
  fun guess(key: String, tucked: Boolean = false): Spot {
    val parts = key.lowercase().split('/')
    return when {
      parts.any { part -> MESSENGERS.any { part == it || part.startsWith("$it video") || part.startsWith("com.$it") || (it.length > 6 && part.startsWith(it)) } } -> Spot.PERSONAL
      tucked -> Spot.NOWHERE
      parts.first() == "dcim" -> Spot.PERSONAL
      else -> Spot.MAIN
    }
  }

  fun of(video: Video, picked: Map<String, Spot>): Spot = keyOf(video).let { key -> picked[key] ?: guess(key, video.tucked && picked[TUCKED] != Spot.MAIN) }

  /** Each video with its place. Many share a folder, so each folder is only looked at once. */
  fun sort(videos: List<Video>, picked: Map<String, Spot>): Map<Spot, List<Video>> {
    val known = HashMap<String, Spot>()
    return videos.groupBy { video -> known.getOrPut(keyOf(video)) { of(video, picked) } }
  }
}
