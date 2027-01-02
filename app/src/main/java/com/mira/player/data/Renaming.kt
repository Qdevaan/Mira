package com.mira.player.data

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.mira.player.App
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Gives a video another name. Its subtitles go along, and so does all that is remembered of it. */
class Renaming(private val app: App) {
  sealed interface Outcome {
    data object Done : Outcome

    /** Android wants to ask first. */
    data class Ask(val question: IntentSender) : Outcome
    data object Taken : Outcome
    data object Refused : Outcome
  }

  /** [name] is without its ending. */
  suspend fun rename(video: Video, name: String): Outcome = withContext(Dispatchers.IO) {
    val new = whole(name, video.name) ?: return@withContext Outcome.Refused
    if (new == video.name) return@withContext Outcome.Done
    val outcome = runCatching { change(video, new) }.onFailure { Log.w("Mira", "the name stays", it) }.getOrDefault(Outcome.Refused)
    if (outcome == Outcome.Done) {
      goAlong(video.key, video.copy(name = new).key)
      app.library.refresh()
    }
    outcome
  }

  private fun change(video: Video, new: String): Outcome {
    val file = video.path?.let(::File)
    val to = file?.resolveSibling(new)
    // The same name in other letters is the same file
    if (to != null && to.exists() && !new.equals(video.name, ignoreCase = true)) return Outcome.Taken
    if (file != null && to != null && (Library.mayReadAllFiles() || Build.VERSION.SDK_INT < 30)) {
      val beside = file.parentFile?.listFiles { one -> isBeside(one.name, video.name) }.orEmpty()
      if (!file.renameTo(to)) return Outcome.Refused
      beside.forEach { one -> one.renameTo(one.resolveSibling(new.substringBeforeLast('.') + one.name.removePrefix(video.name.substringBeforeLast('.')))) }
      // Newer versions notice by themselves
      if (Build.VERSION.SDK_INT < 30 || video.loose) MediaScannerConnection.scanFile(app, arrayOf(file.path, to.path), null) { _, _ -> app.library.refresh() }
      return Outcome.Done
    }
    return try {
      val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, new) }
      if (app.contentResolver.update(video.uri, values, null, null) > 0) Outcome.Done else Outcome.Refused
    } catch (refused: SecurityException) {
      when {
        Build.VERSION.SDK_INT >= 30 -> Outcome.Ask(MediaStore.createWriteRequest(app.contentResolver, listOf(video.uri)).intentSender)
        Build.VERSION.SDK_INT >= 29 && refused is RecoverableSecurityException -> Outcome.Ask(refused.userAction.actionIntent.intentSender)
        else -> throw refused
      }
    }
  }

  private fun goAlong(old: String, new: String) {
    if (old == new) return
    app.seen.change { it.moved(old, new) }
    app.marks.change { it.moved(old, new) }
    app.later.change { it.moved(old, new) }
    app.hearts.change { it.moved(old, new) }
    app.collections.change { all -> all.mapValues { (_, inside) -> inside.moved(old, new) } }
  }

  companion object {
    /** The name as the file is called then, or null if nothing is left of it. */
    internal fun whole(name: String, before: String): String? {
      val ending = before.substringAfterLast('.', "")
      val clean = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]+"""), " ").replace(Regex("""\s+"""), " ").trim().trimStart('.').trimEnd('.', ' ').short().trim()
      return when {
        clean.isEmpty() -> null
        ending.isEmpty() -> clean
        else -> "$clean.$ending"
      }
    }

    /** The same without all that is only about the file: "Dune.Part.Two.2024.2160p.WEB-DL.mkv" as "Dune Part Two (2024)". Null where that would say something else. */
    fun tidied(name: String): String? {
      val stem = name.substringBeforeLast('.')
      val ending = name.substringAfterLast('.', "mkv")
      val tidy = Names.of(name)
      val episode = tidy.episode
      val new = when {
        tidy.title.isEmpty() -> return null
        episode != null -> "%s S%02dE%02d".format(Locale.ROOT, tidy.title, tidy.season ?: 1, episode)
        tidy.year != null -> "${tidy.title} (${tidy.year})"
        else -> tidy.title
      }
      val again = Names.of("$new.$ending")
      return new.takeIf { it != stem && again.title == tidy.title && again.episode == episode && again.year == tidy.year && (again.season ?: 1) == (tidy.season ?: 1) && whole(it, name) == "$it.$ending" }
    }

    /** Whether a file lies there only for this video, as its subtitles do: "Film.en.srt" beside "Film.mkv". */
    internal fun isBeside(one: String, video: String): Boolean {
      val stem = video.substringBeforeLast('.')
      return one != video && one.startsWith("$stem.") && one.substringAfterLast('.').lowercase() in SUBTITLES && one.removePrefix("$stem.").count { it == '.' } <= 2
    }

    private val SUBTITLES = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "sup", "smi", "ttml", "lrc")

    /** So many bytes a name may have, without its ending. Most file systems take 255 in all, and some letters need four of them. */
    private const val MOST = 240

    private fun String.short(): String {
      var short = this
      while (short.toByteArray().size > MOST) short = short.dropLast(1)
      return short
    }
  }
}

/** What was known of the old one, now under the new one. What the new one had is overwritten: it is another file now. */
internal fun <T> Map<String, T>.moved(old: String, new: String): Map<String, T> = this[old]?.let { this - old + (new to it) } ?: this

internal fun List<String>.moved(old: String, new: String): List<String> = if (old in this) map { if (it == old) new else it }.distinct() else this
