package com.mira.player.data

/** The episodes of one show, in their order. */
data class Show(val title: String, val episodes: List<Video>) {
  val key: String get() = keyOf(title)

  companion object {
    fun keyOf(title: String) = title.lowercase().filter { it.belongsToWord }
  }
}

/** Also the signs of Hindi, Arabic and others, which belong to the letter before them. */
internal val Char.belongsToWord: Boolean get() = isLetterOrDigit() || category.code.startsWith("M")

object Shows {
  /** Two episodes make a show. */
  private const val FEWEST = 2

  fun of(videos: List<Video>): List<Show> = videos
    .filter { it.tidy.isEpisode && Show.keyOf(it.tidy.title).isNotEmpty() }
    .groupBy { Show.keyOf(it.tidy.title) }
    .values
    .map { group ->
      Show(
        title = group.groupingBy { it.tidy.title }.eachCount().maxBy { it.value }.key,
        episodes = group.sortedWith(compareBy({ it.tidy.season ?: 1 }, { it.tidy.episode }, { it.name }))
          // The same episode twice, say in two sizes, is one episode
          .groupBy { (it.tidy.season ?: 1) to it.tidy.episode }.values.map(::whole),
      )
    }
    .filter { it.episodes.size >= FEWEST }
    .sortedBy { it.title.lowercase() }

  /** Of several files of one episode the first that has all of it. A sample or a piece is not the one to play. */
  private fun whole(same: List<Video>): Video {
    val longest = same.maxOf { it.durationMs }
    return same.first { longest <= 0 || it.durationMs >= longest * 0.9 }
  }

  /** The one to go on with: begun and not finished, else the one after the last that was watched, else the first. */
  fun upNext(show: Show, seen: Map<String, Seen>): Video {
    val latest = show.episodes.filter { it.key in seen }.maxByOrNull { seen.getValue(it.key).at } ?: return show.episodes.first()
    if (!seen.getValue(latest.key).done) return latest
    return show.episodes.getOrNull(show.episodes.indexOf(latest) + 1) ?: show.episodes.first()
  }

  /** Whether [next] simply goes on where [now] ends. */
  fun follows(now: Video, next: Video): Boolean =
    now.tidy.isEpisode && next.tidy.isEpisode && Show.keyOf(now.tidy.title) == Show.keyOf(next.tidy.title)
}
