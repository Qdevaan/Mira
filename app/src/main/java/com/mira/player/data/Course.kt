package com.mira.player.data

/** How far one has come in a folder of lectures. */
data class Course(val watched: Int, val all: Int, val leftMs: Long, val part: Float) {
  companion object {
    fun of(videos: List<Video>, seen: Map<String, Seen>): Course {
      var left = 0L
      var whole = 0L
      var watched = 0
      for (video in videos) {
        val own = seen[video.key]
        whole += video.durationMs
        if (own?.done == true) watched++ else left += (video.durationMs - (own?.positionMs ?: 0)).coerceAtLeast(0)
      }
      return Course(watched, videos.size, left, if (whole > 0) (whole - left).toFloat() / whole else 0f)
    }
  }
}
