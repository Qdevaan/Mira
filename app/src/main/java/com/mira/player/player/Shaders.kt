package com.mira.player.player

import android.content.Context
import com.mira.player.data.Comfort
import com.mira.player.data.Sharper

/** Small programs for the graphics chip, which change every picture before it is shown. */
object Shaders {
  /** In this order. The first ones make the picture larger, the last one colours what comes out. */
  fun names(sharper: Sharper, comfort: Comfort): List<String> = buildList {
    if (sharper == Sharper.DRAWN) {
      // Anime4K, mode A (https://github.com/bloc97/Anime4K, MIT License)
      add("Anime4K_Clamp_Highlights")
      add("Anime4K_Restore_CNN_M")
      add("Anime4K_Upscale_CNN_x2_M")
      add("Anime4K_AutoDownscalePre_x2")
      add("Anime4K_Upscale_CNN_x2_S")
    }
    when (comfort) {
      Comfort.OFF -> Unit
      Comfort.SOFT -> add("Comfort")
      Comfort.STRONG -> add("ComfortMore")
    }
  }

  /** mpv wants files, so they are laid out the first time. */
  fun paths(context: Context, names: List<String>): String {
    val folder = context.filesDir.resolve("shaders").apply { mkdirs() }
    return names.joinToString(":") { name ->
      val bytes = context.assets.open("shaders/$name.glsl").use { it.readBytes() }
      folder.resolve("$name.glsl").apply { if (!exists() || length() != bytes.size.toLong()) writeBytes(bytes) }.path
    }
  }
}
