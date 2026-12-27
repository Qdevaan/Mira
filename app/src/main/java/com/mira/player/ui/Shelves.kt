package com.mira.player.ui

import com.mira.player.data.Folder
import com.mira.player.data.Library
import com.mira.player.data.Link
import com.mira.player.data.Spot
import com.mira.player.data.Places
import com.mira.player.data.Posters
import com.mira.player.data.Seen
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.Video

/** The videos of one place, and what of them one has picked or begun. */
class Side(val all: List<Video>, val goOn: List<Video>, val wanted: List<Video>, val hearts: List<Video>, val gathered: List<Folder>, val folders: List<Folder>) {
  val empty: Boolean get() = folders.isEmpty() && goOn.isEmpty()
}

/** What the first pages show. With thousands of videos this takes a moment, so it is never made while the page is drawn. */
class Shelves(
  val main: Side,
  /** From the camera, the messengers, and whatever else was put here. Never on the first page. */
  val personal: Side,
  val shows: List<Show>,
  val films: List<Video>,
  /** Came in the last weeks, and wasn't watched yet. */
  val fresh: List<Video>,
  /** All folders, wherever they show up, and also those that don't. */
  val folders: List<Folder>,
) {
  val goOn: List<Video> get() = main.goOn
  val wanted: List<Video> get() = main.wanted

  /** What comes after a video: the rest of its show, or nothing. */
  fun queueOf(video: Video): List<Video> = shows.firstOrNull { show -> show.episodes.any { it.address == video.address } }?.episodes ?: listOf(video)

  companion object {
    private const val FEW = 5
    private const val FRESH_S = 21L * 24 * 60 * 60
    private const val MOST_FRESH = 12

    fun of(
      videos: List<Video>, seen: Map<String, Seen>, links: List<Link>, later: List<String>, collections: Map<String, List<String>>, posters: Boolean, now: Long = System.currentTimeMillis(),
      hearts: List<String> = emptyList(), places: Map<String, Spot> = emptyMap(),
    ): Shelves {
      val sorted = Places.sort(videos, places)
      val main = sorted[Spot.MAIN].orEmpty()

      fun side(all: List<Video>, more: List<Video>) = Side(
        all,
        goOn = (all + more).distinctBy { it.key }.filter { seen[it.key]?.begun == true }.sortedByDescending { seen.getValue(it.key).at }.take(12),
        // Once begun, a video moves up to the ones to continue
        wanted = inOrder(later, all).filter { seen[it.key]?.begun != true && seen[it.key]?.done != true },
        hearts = inOrder(hearts, all),
        gathered = collections.map { (name, keys) -> Folder(0, name, inOrder(keys, all)) }.filter { it.videos.isNotEmpty() },
        folders = Library.folders(all),
      )

      return Shelves(
        main = side(main, links.map { it.video(seen[it.address]?.durationMs ?: 0) }),
        personal = side(sorted[Spot.PERSONAL].orEmpty(), emptyList()),
        shows = Shows.of(main),
        films = if (posters) main.filter(Posters::isFilm).distinctBy(Posters::keyOf) else emptyList(),
        // With only a few on the phone, all of them are fresh enough
        fresh = main.filter { (main.size < FEW || now / 1000 - it.added < FRESH_S) && seen[it.key].let { known -> known == null || !known.begun && !known.done } }
          .sortedByDescending { it.added }.take(MOST_FRESH),
        folders = Library.folders(videos),
      )
    }
  }
}

/** The videos with these keys, as far as they are still on the phone. */
internal fun inOrder(keys: List<String>, videos: List<Video>): List<Video> {
  if (keys.isEmpty()) return emptyList()
  val byKey = videos.associateBy { it.key }
  return keys.mapNotNull(byKey::get)
}

/** How wide a video is for its height. Neither a thread nor a ribbon, whatever the file says. */
fun shapeOf(video: Video): Float = if (video.width > 0 && video.height > 0) (video.width.toFloat() / video.height).coerceIn(0.62f, 1.9f) else 16f / 9f

/** How wide the row at [n] is for its height. The last one goes by the one above it, so that its pictures aren't larger than those. */
fun widthOf(rows: List<List<Video>>, n: Int, target: Float): Float = if (n > 0 && n == rows.lastIndex) rows[n - 1].sumOf { shapeOf(it).toDouble() }.toFloat() else target

/** Fills rows with pictures as they are, wide or tall. [target] is how many times wider than high a row should be. */
fun mosaic(videos: List<Video>, target: Float): List<List<Video>> {
  val rows = ArrayList<List<Video>>()
  var row = ArrayList<Video>()
  var sum = 0f
  for (video in videos) {
    val shape = shapeOf(video)
    // Whichever comes nearer: with this one, or without it
    if (row.isNotEmpty() && sum + shape > target && sum + shape - target > target - sum) {
      rows += row
      row = ArrayList()
      sum = 0f
    }
    row += video
    sum += shape
  }
  if (row.isNotEmpty()) rows += row
  return rows
}
