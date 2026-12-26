package com.mira.player.data

import java.io.InputStream
import java.security.MessageDigest

/** What could go. Nothing is picked beforehand, and nothing goes by itself. */
object CleanUp {
  private const val LARGE = 1_000_000_000L
  private const val PIECE = 256 * 1024

  fun watched(videos: List<Video>, seen: Map<String, Seen>): List<Video> =
    videos.filter { seen[it.key]?.done == true }.sortedByDescending { it.size }

  fun large(videos: List<Video>): List<Video> = videos.filter { it.size >= LARGE }.sortedByDescending { it.size }

  /** The same size and length may still be two different videos, so their content is compared too. */
  fun copies(videos: List<Video>, fingerprint: (Video) -> String?): List<List<Video>> = videos
    .filter { it.size > 0 }.distinctBy { it.address }
    .groupBy { it.size to it.durationMs }.values.filter { it.size > 1 }
    .flatMap { alike -> alike.groupBy(fingerprint).filterKeys { it != null }.values }
    .filter { it.size > 1 }
    // The oldest is most likely the one that is where it should be
    .map { same -> same.sortedBy { it.added } }
    .sortedByDescending { it.first().size * (it.size - 1) }

  /** Of the beginning, the middle and the end, because reading a whole film takes minutes. */
  fun fingerprint(size: Long, open: () -> InputStream?): String? = runCatching {
    val digest = MessageDigest.getInstance("SHA-256")
    open()?.use { input ->
      var at = 0L
      for (from in listOf(0L, size / 2, size - PIECE).map { it.coerceAtLeast(0) }.distinct()) {
        if (from < at) continue
        while (at < from) {
          val skipped = input.skip(from - at)
          if (skipped <= 0) return null
          at += skipped
        }
        val piece = ByteArray(PIECE)
        var held = 0
        while (held < PIECE) {
          val read = input.read(piece, held, PIECE - held)
          if (read < 0) break
          held += read
        }
        digest.update(piece, 0, held)
        at += held
      }
    } ?: return null
    digest.digest().joinToString("") { "%02x".format(it) }
  }.getOrNull()
}
