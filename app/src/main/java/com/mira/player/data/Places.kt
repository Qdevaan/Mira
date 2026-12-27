package com.mira.player.data

/** Where the videos of a folder show up: with everything else, on a page of their own, or not at all. */
enum class Place { MAIN, PERSONAL, NOWHERE }

/** Films belong on the first page. What the camera and the messengers leave on a phone mostly doesn't. */
object Places {
  /** Where the folder is, without the part that differs between phones. */
  fun keyOf(video: Video): String {
    val folder = video.path?.substringBeforeLast('/', "").orEmpty()
    return folder.replace(Regex("""^/storage/(emulated/\d+|[^/]+)/?"""), "").ifEmpty { video.folder }
  }

  private val PERSONAL = listOf(
    "whatsapp", "telegram", "instagram", "snapchat", "messenger", "facebook", "signal", "viber", "wechat", "weixin", "imo", "threema", "skype", "line",
    "screenrecord", "screen record", "screenrecorder", "screen recorder", "bluetooth", "quick share",
  )

  /** What a folder is for, as far as its name tells. */
  fun guess(key: String): Place {
    val parts = key.lowercase().split('/')
    val personal = parts.first() == "dcim" || parts.any { part -> PERSONAL.any { part == it || part.startsWith("$it video") || part.startsWith("com.$it") || (it.length > 6 && part.startsWith(it)) } }
    return if (personal) Place.PERSONAL else Place.MAIN
  }

  fun of(key: String, picked: Map<String, Place>): Place = picked[key] ?: guess(key)

  /** Each video with its place. Many share a folder, so each folder is only looked at once. */
  fun sort(videos: List<Video>, picked: Map<String, Place>): Map<Place, List<Video>> {
    val known = HashMap<String, Place>()
    return videos.groupBy { video -> keyOf(video).let { key -> known.getOrPut(key) { of(key, picked) } } }
  }
}
