package com.mira.player.player

import android.content.Context
import com.mira.player.data.Comfort
import com.mira.player.data.PictureLook
import com.mira.player.data.Sharper
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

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

  /** Written anew for each look, because the engine takes no numbers for it. Null if there is nothing to change. */
  fun look(look: PictureLook, mirrored: Boolean): String? {
    if (look == PictureLook() && !mirrored) return null
    fun number(value: Double) = String.format(Locale.ROOT, "%.4f", value)
    val turn = Math.toRadians(look.hue * 1.8)
    return """
      //!HOOK OUTPUT
      //!BIND HOOKED
      //!DESC The picture as one likes it

      vec4 hook() {
          vec2 at = HOOKED_pos;
          ${if (mirrored) "at.x = 1.0 - at.x;" else ""}
          vec4 color = HOOKED_tex(at);
          vec3 c = pow(clamp(color.rgb, 0.0, 1.0), vec3(${number(1 / 2.0.pow(look.gamma / 100.0))}));
          c = (c - 0.5) * ${number(2.0.pow(look.contrast / 100.0))} + 0.5 + ${number(look.brightness / 250.0)};
          // Its light, and its colour in two directions
          vec3 yiq = vec3(dot(c, vec3(0.299, 0.587, 0.114)), dot(c, vec3(0.5959, -0.2746, -0.3213)), dot(c, vec3(0.2115, -0.5227, 0.3112)));
          float s = ${number(if (look.colour < 0) 1 + look.colour / 100.0 else 1 + look.colour / 50.0)};
          vec2 iq = s * vec2(yiq.y * ${number(cos(turn))} - yiq.z * ${number(sin(turn))}, yiq.y * ${number(sin(turn))} + yiq.z * ${number(cos(turn))});
          c = vec3(yiq.x + 0.9563 * iq.x + 0.6210 * iq.y, yiq.x - 0.2721 * iq.x - 0.6474 * iq.y, yiq.x - 1.1070 * iq.x + 1.7046 * iq.y);
          return vec4(clamp(c, 0.0, 1.0), color.a);
      }
    """.trimIndent() + "\n"
  }

  /** The file with it. The engine keeps what it has read, so each look has a name of its own. */
  fun file(context: Context, text: String): String {
    val folder = context.cacheDir.resolve("looks").apply { mkdirs() }
    val file = folder.resolve("look-${text.hashCode().toUInt()}.glsl")
    if (!file.exists()) {
      folder.listFiles().orEmpty().sortedBy { it.lastModified() }.dropLast(20).forEach { it.delete() }
      file.writeText(text)
    }
    return file.path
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
