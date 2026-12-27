package com.mira.player.ui

import androidx.compose.runtime.getValue
import com.mira.player.data.Folder
import com.mira.player.data.Library
import com.mira.player.data.Link
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.Video

/** What the first page shows. With thousands of videos this takes a moment, so it is never made while the page is drawn. */
class Shelves(
  val goOn: List<Video>,
  val wanted: List<Video>,
  val shows: List<Show>,
  val films: List<Video>,
  val gathered: List<Folder>,
  val folders: List<Folder>,
  /** Came in the last weeks, and wasn't watched yet. */
  val fresh: List<Video> = emptyList(),
) {
  /** What comes after a video: the rest of its show, or nothing. */
  fun queueOf(video: Video): List<Video> = shows.firstOrNull { show -> show.episodes.any { it.address == video.address } }?.episodes ?: listOf(video)

  val empty: Boolean get() = folders.isEmpty() && goOn.isEmpty()

  companion object {
    private const val FEW = 5
    private const val FRESH_S = 21L * 24 * 60 * 60

    fun of(videos: List<Video>, seen: Map<String, Seen>, links: List<Link>, later: List<String>, collections: Map<String, List<String>>, posters: Boolean, now: Long = System.currentTimeMillis()) = Shelves(
      goOn = (videos + links.map { it.video(seen[it.address]?.durationMs ?: 0) }).distinctBy { it.key }
        .filter { seen[it.key]?.begun == true }.sortedByDescending { seen.getValue(it.key).at }.take(12),
      // Once begun, a video moves up to the ones to continue
      wanted = inOrder(later, videos).filter { seen[it.key]?.begun != true && seen[it.key]?.done != true },
      shows = Shows.of(videos),
      films = if (posters) videos.filter(Posters::isFilm).distinctBy(Posters::keyOf) else emptyList(),
      gathered = collections.map { (name, keys) -> Folder(0, name, inOrder(keys, videos)) }.filter { it.videos.isNotEmpty() },
      folders = Library.folders(videos),
      // With only a few on the phone, the folders below show them just as well
      fresh = if (videos.size < FEW) emptyList() else videos.filter { now / 1000 - it.added < FRESH_S && seen[it.key].let { known -> known == null || !known.begun && !known.done } }
        .sortedByDescending { it.added }.take(12),
    )
  }
}

/** The videos with these keys, as far as they are still on the phone. */
internal fun inOrder(keys: List<String>, videos: List<Video>): List<Video> {
  if (keys.isEmpty()) return emptyList()
  val byKey = videos.associateBy { it.key }
  return keys.mapNotNull(byKey::get)
}
