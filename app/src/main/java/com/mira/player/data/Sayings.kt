package com.mira.player.data

import android.net.Uri
import com.mira.player.App
import com.mira.player.player.Hearing
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Finds words that are said in the videos on the phone: in the subtitles that lie next to them, in those one has added, and in what Mira wrote
 * down itself. Everything stays on the phone. What was read once is kept as long as one searches.
 */
class Sayings(private val app: App) {
  class Hit(val video: Video, val line: Line)

  private val known = HashMap<String, List<Line>>()
  private val one = Mutex()
  private var heard: Map<String, List<Spoken.Said>>? = null

  /** At most [EACH] of every video, so that one talkative film doesn't push out the others. */
  suspend fun search(videos: List<Video>, asked: String): List<Hit> = withContext(Dispatchers.IO) {
    if (asked.count { it.isLetterOrDigit() } < FEWEST) return@withContext emptyList()
    val all = one.withLock { heard ?: Hearing.all(app).also { heard = it } }
    val seen = app.seen.now
    val found = ArrayList<Hit>()
    for (video in videos) {
      ensureActive()
      if (video.hidden || video.far) continue
      val lines = one.withLock { known.getOrPut(video.key) { read(video, seen[video.key], all[video.key]) } }
      if (lines.isEmpty()) continue
      Lines.search(lines, asked).take(EACH).forEach { found += Hit(video, it) }
      if (found.size >= MOST) break
    }
    found
  }

  private fun read(video: Video, seen: Seen?, heard: List<Spoken.Said>?): List<Line> {
    if (heard != null) return heard.map { Line(it.fromMs, it.toMs, it.text) }
    val file = beside(video) ?: seen?.subtitleFile?.let(Uri::parse)?.takeIf { it.scheme == "file" }?.path?.let(::File)?.takeIf { it.canRead() } ?: return emptyList()
    return runCatching { Lines.read(file.readBytes()) }.getOrDefault(emptyList())
  }

  /** With the name of the video, in the same folder. Android only tells of them when Mira may see all files. */
  private fun beside(video: Video): File? {
    val path = video.path ?: return null
    val name = path.substringBeforeLast('.')
    return ENDINGS.firstNotNullOfOrNull { ending -> File("$name.$ending").takeIf { it.canRead() && it.length() < LARGEST } }
  }

  private companion object {
    const val FEWEST = 3
    const val EACH = 3
    const val MOST = 24
    const val LARGEST = 4_000_000L
    val ENDINGS = listOf("srt", "vtt", "ass", "ssa", "en.srt")
  }
}
