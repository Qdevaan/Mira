package com.mira.player.player

import android.view.KeyEvent
import com.mira.player.tr

/** What a keyboard can do, as with a tablet, on a laptop or in DeX. The first key of each is the one that is named to people. */
enum class Press(val sign: String, vararg val keys: Int) {
  TOGGLE("Space", KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K),
  BACK("←", KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_J),
  ON("→", KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_L),
  LOUDER("↑", KeyEvent.KEYCODE_DPAD_UP),
  QUIETER("↓", KeyEvent.KEYCODE_DPAD_DOWN),
  FILL("F", KeyEvent.KEYCODE_F),
  SUBTITLES("C", KeyEvent.KEYCODE_C),
  NEXT("N", KeyEvent.KEYCODE_N),
  PREVIOUS("P", KeyEvent.KEYCODE_P),
  SLOWER("[", KeyEvent.KEYCODE_LEFT_BRACKET),
  FASTER("]", KeyEvent.KEYCODE_RIGHT_BRACKET),
  TENTH("0–9"),
  CLOSE("Esc", KeyEvent.KEYCODE_ESCAPE);

  fun title(skipSeconds: Int): String = when (this) {
    TOGGLE -> tr("Play or pause")
    BACK -> tr("Back {0} seconds", skipSeconds)
    ON -> tr("On {0} seconds", skipSeconds)
    LOUDER -> tr("Louder")
    QUIETER -> tr("Quieter")
    FILL -> tr("Fill the screen")
    SUBTITLES -> tr("Subtitles on or off")
    NEXT -> tr("Next video")
    PREVIOUS -> tr("Previous video")
    SLOWER -> tr("Slower")
    FASTER -> tr("Faster")
    TENTH -> tr("Go to a tenth of the video")
    CLOSE -> tr("Back")
  }

  companion object {
    /** With the tenth of the video, for the digits. Null for a key that means nothing here. */
    fun of(key: Int): Pair<Press, Int>? = when (key) {
      in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> TENTH to key - KeyEvent.KEYCODE_0
      in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> TENTH to key - KeyEvent.KEYCODE_NUMPAD_0
      else -> entries.firstOrNull { key in it.keys }?.let { it to 0 }
    }
  }
}
