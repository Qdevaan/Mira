package com.mira.player.player

import android.content.Context
import com.mira.player.data.Ink
import com.mira.player.data.Letters
import java.io.File

/** Other letters for the subtitles. Android brings them, and the engine wants them in a folder of its own. */
internal object LetterFiles {
  private class Kind(val name: String, vararg val files: String)

  private val KINDS = mapOf(
    Letters.SERIF to Kind("Noto Serif", "NotoSerif-Regular.ttf", "NotoSerif-Bold.ttf"),
    Letters.TYPEWRITER to Kind("Droid Sans Mono", "DroidSansMono.ttf"),
    Letters.HANDWRITING to Kind("Coming Soon", "ComingSoon.ttf"),
  )

  private fun there(file: String) = File("/system/fonts", file)

  /** Those that this phone has. */
  val offered: List<Letters> by lazy { Letters.entries.filter { it == Letters.PLAIN || there(KINDS.getValue(it).files.first()).canRead() } }

  /** "sans-serif" is what the engine falls back to: the letters that come with it. */
  fun nameOf(letters: Letters): String = KINDS[letters]?.name ?: "sans-serif"

  fun folder(context: Context): File {
    val folder = context.filesDir.resolve("letters").apply { mkdirs() }
    KINDS.values.flatMap { it.files.toList() }.forEach { name ->
      val from = there(name)
      val to = folder.resolve(name)
      if (from.canRead() && to.length() != from.length()) runCatching { from.copyTo(to, overwrite = true) }
    }
    return folder
  }
}

/** The colours for subtitles, as the engine wants them. */
internal object SubtitleInks {
  fun of(ink: Ink): String = when (ink) {
    Ink.WHITE -> "#FFFFFFFF"
    Ink.YELLOW -> "#FFFFE14D"
    Ink.CYAN -> "#FF7FE9FF"
    Ink.GREEN -> "#FF9BF08A"
    Ink.GREY -> "#FFBDBDBD"
  }
}
