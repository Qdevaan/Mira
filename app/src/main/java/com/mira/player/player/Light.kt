package com.mira.player.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.Surface
import kotlin.math.roundToInt

/**
 * HDR videos as bright as the screen can. The engine draws them in the colours of HDR10, and Android is told that they are.
 * The video chip still hands its pictures over directly, and subtitles, zoom and filters work as always.
 */
object Light {
  /** ADATASPACE_BT2020_PQ, the colours of HDR10. */
  private const val HDR10 = 163971072

  /** Android takes 1000 for the brightest there is if nobody says otherwise. The engine fits brighter scenes into that. */
  private const val MOST = 1000
  private const val LEAST = 400

  fun isHdr(gamma: String?): Boolean = gamma == "pq" || gamma == "hlg"

  /** As Android's list of videos calls it: [android.media.MediaFormat.COLOR_TRANSFER_ST2084] and HLG. */
  fun isHdr(transfer: Int): Boolean = transfer == 6 || transfer == 7

  /** What the screen says of itself may be nothing or nonsense. */
  fun fitting(nits: Float): Int = if (nits.isNaN() || nits <= 0) MOST else nits.roundToInt().coerceIn(LEAST, MOST)

  /** How bright this phone's screen gets, in nits. Null if it has no HDR. */
  fun peak(context: Context): Int? {
    // Only there on the phone of the tests, whose screen has no HDR
    if (context.filesDir.resolve("hdr-test").exists()) return MOST.takeIf { works }
    if (Build.VERSION.SDK_INT < 29) return null
    val screen = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return null
    @Suppress("DEPRECATION")
    val hdr = screen.hdrCapabilities ?: return null
    val kinds = if (Build.VERSION.SDK_INT >= 34) screen.mode.supportedHdrTypes else @Suppress("DEPRECATION") hdr.supportedHdrTypes
    val can = Display.HdrCapabilities.HDR_TYPE_HDR10 in kinds
    Log.i("Mira", "the screen: HDR ${kinds.joinToString()}, ${hdr.desiredMaxLuminance} nits, 10 bits $tenBits")
    return if (can && tenBits && works) fitting(hdr.desiredMaxLuminance) else null
  }

  private val works by lazy { runCatching { System.loadLibrary("light") }.onFailure { Log.w("Mira", "no HDR", it) }.isSuccess }

  /** With fewer, skies would show steps. Asked for in the same way as the engine does. */
  val tenBits by lazy {
    runCatching {
      val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
      EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
      val wanted = intArrayOf(
        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
        EGL14.EGL_RED_SIZE, 10, EGL14.EGL_GREEN_SIZE, 10, EGL14.EGL_BLUE_SIZE, 10, EGL14.EGL_ALPHA_SIZE, 2, EGL14.EGL_NONE,
      )
      val found = arrayOfNulls<EGLConfig>(64)
      val count = IntArray(1)
      EGL14.eglChooseConfig(display, wanted, 0, found, 0, found.size, count, 0)
      found.take(count[0]).any { config ->
        fun size(of: Int) = IntArray(1).also { EGL14.eglGetConfigAttrib(display, config, of, it, 0) }[0]
        size(EGL14.EGL_RED_SIZE) == 10 && size(EGL14.EGL_ALPHA_SIZE) == 2
      }
    }.getOrDefault(false)
  }

  /** Says that the pictures for this surface are HDR. True if that was news. */
  fun tell(surface: Surface): Boolean {
    if (!surface.isValid) return false
    val before = say(surface, HDR10)
    return before != HDR10 && before != -1
  }

  private external fun say(surface: Surface, space: Int): Int
}
