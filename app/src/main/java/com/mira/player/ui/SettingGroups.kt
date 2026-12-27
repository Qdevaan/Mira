package com.mira.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.mira.player.App
import com.mira.player.data.Comfort
import com.mira.player.data.Decoding
import com.mira.player.data.Edge
import com.mira.player.data.Ink
import com.mira.player.data.Letters
import com.mira.player.data.PictureLook
import com.mira.player.data.Settings
import com.mira.player.data.Sharper
import com.mira.player.data.Shortcut
import com.mira.player.data.Shown
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Turning
import com.mira.player.data.Voices
import com.mira.player.player.LetterFiles
import com.mira.player.player.Sound
import com.mira.player.player.SubtitleInks
import kotlin.math.roundToInt

/*
 * The settings in groups. Each one is the same in the app's settings and beside a video that plays, where one sees at once what it does.
 */

@Composable
private fun now(): Settings {
  val settings by App.app.settings.flow.collectAsState()
  return settings
}

private fun change(how: (Settings) -> Settings) = App.app.settings.change(how)

private fun languages(none: String) = listOf<Pair<String?, String>>(null to none) + LANGUAGES.map { it.substringBefore('-') }.distinct().map { it to languageName(it) }.sortedBy { it.second }

// Subtitles

/** Two lines of them, where no video shows what they look like. */
@Composable
internal fun SubtitleSample() {
  val look = now().subtitleLook
  Box(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s).clip(Radius.art).background(Over.ground).heightIn(min = Size.preview).padding(Space.m), contentAlignment = Alignment.BottomCenter) {
    Text(
      "This is how your subtitles\nwill look in a video.", color = Color(android.graphics.Color.parseColor(SubtitleInks.of(look.colour))), textAlign = TextAlign.Center,
      style = (if (look.bold) Type.body.strong else Type.body).times(look.scale.toFloat().coerceAtMost(1.6f)),
    )
  }
}

@Composable
internal fun SubtitleLetters(onMove: (() -> Unit)?) {
  val look = now().subtitleLook
  fun set(how: (SubtitleLook) -> SubtitleLook) = change { it.copy(subtitleLook = how(it.subtitleLook)) }

  Heading("Size and position")
  Slide("Size", (look.scale * 100).roundToInt(), 40..300, "${(look.scale * 100).roundToInt()}%", 100) { size -> set { it.copy(scale = size / 100.0) } }
  OneOf(
    listOf(10 to "Top", SubtitleLook.MIDDLE to "Middle", 100 to "Bottom"),
    if (look.atTop) 10 else look.position,
  ) { place -> set { it.copy(position = place) } }
  if (onMove != null) Goes("Move and resize with your fingers", onClick = onMove)
  OnOff("Wrap long lines", "They go on below instead of beyond the screen", look.wrap) { on -> set { it.copy(wrap = on) } }
  if (look.wrap) Slide("Width", look.width, 40..100, if (look.width == 100) "Whole screen" else "${look.width}%", 100) { width -> set { it.copy(width = width) } }
  OnOff("In the black bar", "Below the picture, where there is one", look.inBars) { on -> set { it.copy(inBars = on) } }

  Heading("Colour")
  OneOf(listOf(Ink.WHITE to "White", Ink.YELLOW to "Yellow", Ink.CYAN to "Cyan", Ink.GREEN to "Green", Ink.GREY to "Grey"), look.colour) { ink -> set { it.copy(ink = ink) } }
  Heading("Outline and background")
  OneOf(listOf(Edge.OUTLINE to "Outline", Edge.SHADOW to "Shadow", Edge.BOX to "Dark box", Edge.NONE to "Nothing"), look.border) { edge -> set { it.copy(edge = edge) } }
  Heading("Font")
  val names = mapOf(Letters.PLAIN to "Plain", Letters.SERIF to "Serif", Letters.TYPEWRITER to "Typewriter", Letters.HANDWRITING to "Handwritten")
  if (LetterFiles.offered.size > 1) OneOf(LetterFiles.offered.map { it to names.getValue(it) }, look.letters) { letters -> set { it.copy(letters = letters) } }
  OnOff("Bold", on = look.bold) { on -> set { it.copy(bold = on) } }
  OnOff("Override styled subtitles", "For subtitles with a look of their own, as in anime", look.everywhere) { on -> set { it.copy(everywhere = on) } }
  OnOff("Hide sound descriptions", "Removes notes such as [door creaks] and the speaker's name", look.onlySpeech) { on -> set { it.copy(onlySpeech = on) } }
  if (look != SubtitleLook()) Quiet("Reset") { set { SubtitleLook() } }
}

@Composable
internal fun SubtitleLanguages() {
  val settings = now()
  Heading("When to show")
  OneOf(listOf(Shown.ON to "Always", Shown.FOREIGN to "Foreign only", Shown.OFF to "Never"), settings.shown) { shown -> change { it.copy(shown = shown) } }
  Note(
    when (settings.shown) {
      Shown.ON -> "Subtitles are on when a video starts, if it has any."
      Shown.FOREIGN -> "Only when the sound isn't in your language."
      Shown.OFF -> "Off until you turn them on. Each video remembers your choice."
    },
  )
  Pick("Subtitle language", languages("Your phone's language"), settings.textLanguage) { language -> change { it.copy(textLanguage = language) } }
}

// Sound

@Composable
internal fun EqualizerSettings() {
  val settings = now()
  val bands = Sound.BANDS.indices.map { settings.equalizer.getOrElse(it) { 0 } }
  Presets(Sound.PRESETS.map { it.second to it.first }, bands) { preset -> change { it.copy(equalizer = preset) } }
  Sound.BANDS.zip(listOf("Deep bass", "Bass", "Middle", "Voices", "Treble")).forEachIndexed { n, (hz, name) ->
    Slide("$name, ${if (hz < 1000) "$hz Hz" else "${hz / 1000.0} kHz".replace(".0 ", " ")}", bands[n], -12..12, "${if (bands[n] > 0) "+" else ""}${bands[n]} dB") { db ->
      change { it.copy(equalizer = bands.toMutableList().also { all -> all[n] = db }) }
    }
  }
}

/** Names that set several things at once. In rows of four. */
@Composable
private fun <T> Presets(answers: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) = answers.chunked(4).forEach { row -> OneOf(row, chosen, onChoose = onChoose) }

@Composable
internal fun SoundTaste() {
  val settings = now()
  Heading("Clearer voices")
  OneOf(listOf(Voices.OFF to "Off", Voices.CLEARER to "Clearer", Voices.MUCH_CLEARER to "Stronger"), settings.voices) { voices -> change { it.copy(voices = voices) } }
  Note("Speech gets louder than music and noise.")
  OnOff("Even volume", "Makes quiet scenes louder and loud ones quieter", settings.evenVolume) { on -> change { it.copy(evenVolume = on) } }
  OnOff("Skip silence", "Plays silent parts at four times the speed", settings.skipSilence) { on -> change { it.copy(skipSilence = on) } }
  OnOff("Softer on headphones", "Blends left and right a little, as in a room", settings.headphones) { on -> change { it.copy(headphones = on) } }
  OnOff("Mono", "Both ears get the full sound", settings.mono) { on -> change { it.copy(mono = on) } }
  Slide("Balance", settings.balance, -100..100, if (settings.balance == 0) "Middle" else if (settings.balance < 0) "Left ${-settings.balance}" else "Right ${settings.balance}") { side -> change { it.copy(balance = side) } }
}

@Composable
internal fun SoundLanguage() {
  Pick("Sound language", languages("The video's own choice"), now().soundLanguage) { language -> change { it.copy(soundLanguage = language) } }
}

// Picture

@Composable
internal fun PictureColours() {
  val look = now().picture
  fun set(how: (PictureLook) -> PictureLook) = change { it.copy(picture = how(it.picture)) }
  Presets(
    listOf(
      PictureLook() to "Normal", PictureLook(contrast = 12, colour = 25) to "Vivid", PictureLook(contrast = 15, colour = -15, gamma = -8) to "Film", PictureLook(brightness = 8, gamma = 35) to "Night",
    ), look,
  ) { preset -> set { preset } }
  fun signed(value: Int) = if (value > 0) "+$value" else "$value"
  Slide("Brightness", look.brightness, -100..100, signed(look.brightness)) { value -> set { it.copy(brightness = value) } }
  Slide("Contrast", look.contrast, -100..100, signed(look.contrast)) { value -> set { it.copy(contrast = value) } }
  Slide("Saturation", look.colour, -100..100, if (look.colour == -100) "Black and white" else signed(look.colour)) { value -> set { it.copy(colour = value) } }
  Slide("Shadows", look.gamma, -100..100, signed(look.gamma)) { value -> set { it.copy(gamma = value) } }
  Slide("Tint", look.hue, -100..100, signed(look.hue)) { value -> set { it.copy(hue = value) } }
}

@Composable
internal fun PictureTaste() {
  val settings = now()
  Heading("Sharpen")
  OneOf(listOf(Sharper.OFF to "Off", Sharper.ON to "On", Sharper.DRAWN to "Anime"), settings.sharper) { how -> change { it.copy(sharper = how) } }
  Note(
    when (settings.sharper) {
      Sharper.OFF -> "For small or old videos on a large screen. Uses more battery."
      Sharper.ON -> "Finer edges and smoother skies. Uses more battery."
      Sharper.DRAWN -> "Made for anime and cartoons, with Anime4K. Uses a lot of battery. If the video stutters, take “On”."
    },
  )
  Heading("Eye comfort")
  OneOf(listOf(Comfort.OFF to "Off", Comfort.SOFT to "Soft", Comfort.STRONG to "Strong"), settings.comfort) { how -> change { it.copy(comfort = how) } }
  Note("Warmer colours and less glare, for watching in the dark.")
  OnOff("Crop black bars", "Only bars that are part of the video itself", settings.cutBars) { on -> change { it.copy(cutBars = on) } }
  OnOff("Ambient light", "The video's colours glow in the black bars", on = settings.glow) { on -> change { it.copy(glow = on) } }
  OnOff("Smoother motion", "Fills in frames for fast screens. Uses more battery", settings.smooth) { on -> change { it.copy(smooth = on) } }
  OnOff("Deinterlace", "For old TV recordings with combed edges on moving things", settings.deinterlace) { on -> change { it.copy(deinterlace = on) } }
}

@Composable
internal fun DecodingSettings() {
  val settings = now()
  Heading("Decoding")
  OneOf(listOf(Decoding.AUTO to "Auto", Decoding.HARDWARE to "Hardware", Decoding.SOFTWARE to "Software"), settings.decoding) { how -> change { it.copy(decoding = how) } }
  Note(
    when (settings.decoding) {
      Decoding.AUTO -> "The phone's video chip where it does well, software for everything else."
      Decoding.HARDWARE -> "The video chip for everything it accepts. Software only if it can't."
      Decoding.SOFTWARE -> "Never the video chip. For videos that look wrong otherwise. Uses more battery."
    },
  )
}

// The player

internal fun nameOf(shortcut: Shortcut): String = when (shortcut) {
  Shortcut.SPEED -> "Speed"
  Shortcut.FILL -> "Fill"
  Shortcut.LOCK -> "Lock"
  Shortcut.ROTATE -> "Rotate"
  Shortcut.FLOAT -> "Float"
  Shortcut.SNAPSHOT -> "Snapshot"
  Shortcut.SOUND_ONLY -> "Sound only"
  Shortcut.SLEEP -> "Sleep"
  Shortcut.REPEAT -> "Repeat"
  Shortcut.BOOKMARKS -> "Bookmarks"
  Shortcut.PICTURE -> "Colours"
  Shortcut.EQUALIZER -> "Equalizer"
}

internal fun iconOf(shortcut: Shortcut) = when (shortcut) {
  Shortcut.SPEED -> Glyphs.Speed
  Shortcut.FILL -> Glyphs.Fill
  Shortcut.LOCK -> Glyphs.Lock
  Shortcut.ROTATE -> Glyphs.Rotate
  Shortcut.FLOAT -> Glyphs.Float
  Shortcut.SNAPSHOT -> Glyphs.Camera
  Shortcut.SOUND_ONLY -> Glyphs.Headphones
  Shortcut.SLEEP -> Glyphs.Sleep
  Shortcut.REPEAT -> Glyphs.Repeat
  Shortcut.BOOKMARKS -> Glyphs.Bookmark
  Shortcut.PICTURE -> Glyphs.Contrast
  Shortcut.EQUALIZER -> Glyphs.Equalizer
}

internal const val MOST_SHORTCUTS = 4

@Composable
internal fun PlayerHabits() {
  val settings = now()
  Heading("Gestures")
  OnOff("Swipe up and down", "Brightness on one side, volume on the other", settings.swipeLevels) { on -> change { it.copy(swipeLevels = on) } }
  if (settings.swipeLevels) OneOf(listOf(false to "Brightness left", true to "Volume left"), settings.swapSides) { swap -> change { it.copy(swapSides = swap) } }
  OnOff("Swipe sideways to seek", on = settings.swipeSeek) { on -> change { it.copy(swipeSeek = on) } }
  OnOff("Pinch to zoom", on = settings.pinch) { on -> change { it.copy(pinch = on) } }
  OnOff("Double tap to skip", "A double tap in the middle pauses", settings.doubleTap) { on -> change { it.copy(doubleTap = on) } }
  Heading("Double tap skips by")
  OneOf(listOf(5, 10, 15, 30).map { it to "$it s" }, settings.skipSeconds) { seconds -> change { it.copy(skipSeconds = seconds) } }
  Heading("Press and hold to speed up")
  OneOf(listOf(0.0 to "Off", 1.5 to "1.5×", 2.0 to "2×", 3.0 to "3×", 4.0 to "4×"), settings.holdSpeed) { speed -> change { it.copy(holdSpeed = speed) } }

  Heading("Quick buttons")
  Note("Up to $MOST_SHORTCUTS, to have them at hand. Everything is under “More” too.")
  Shortcut.entries.chunked(4).forEach { row ->
    Row(Modifier.padding(horizontal = Space.s)) {
      row.forEach { one ->
        val on = one in settings.shortcuts
        Tile(iconOf(one), nameOf(one), Modifier.weight(1f), on, toggles = true) {
          change { it.copy(shortcuts = if (on) it.shortcuts - one else (it.shortcuts + one).takeLast(MOST_SHORTCUTS)) }
        }
      }
    }
  }

  Heading("Hide buttons after")
  OneOf(listOf(2, 4, 6, 10).map { it to "$it s" }, settings.hideAfter) { seconds -> change { it.copy(hideAfter = seconds) } }
  Note("After this time the buttons disappear.")
  OnOff("Show remaining time", "At the end of the timeline. You can also tap the time to switch", settings.remaining) { on -> change { it.copy(remaining = on) } }
  OnOff("Clock and battery", "At the top, with the buttons", settings.clock) { on -> change { it.copy(clock = on) } }
}

@Composable
internal fun Beginnings() {
  val settings = now()
  Heading("When a video starts")
  OnOff("Resume where I stopped", on = settings.goOn) { on -> change { it.copy(goOn = on) } }
  Heading("Speed of new videos")
  OneOf(listOf(1.0, 1.25, 1.5, 1.75, 2.0).map { it to times(it) }, settings.startSpeed) { speed -> change { it.copy(startSpeed = speed) } }
  Heading("Rotation")
  OneOf(listOf(Turning.VIDEO to "Fit the video", Turning.SIDEWAYS to "Landscape", Turning.PHONE to "Same as phone"), settings.turning) { how -> change { it.copy(turning = how) } }

  Heading("While you watch")
  OnOff("Autoplay the next episode", on = settings.playNext) { on -> change { it.copy(playNext = on) } }
  OnOff("Small window when you leave", "The video keeps playing over your other apps", settings.floatWhenLeaving) { on -> change { it.copy(floatWhenLeaving = on) } }
  OnOff("What did they say?", "Skipping back shows subtitles for the part you missed", settings.helpWhenSkippingBack) { on -> change { it.copy(helpWhenSkippingBack = on) } }
  OnOff("Skip intros automatically", "When the video has chapters, or you marked the intro", settings.skipIntros) { on -> change { it.copy(skipIntros = on) } }
}
