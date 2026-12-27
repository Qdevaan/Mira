package com.mira.player.ui

import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import com.mira.player.player.Press
import androidx.compose.foundation.layout.Spacer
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
import com.mira.player.tr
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
      tr("This is how your subtitles\nwill look in a video."), color = Color(android.graphics.Color.parseColor(SubtitleInks.of(look.colour))), textAlign = TextAlign.Center,
      style = (if (look.bold) Type.body.strong else Type.body).times(look.scale.toFloat().coerceAtMost(1.6f)),
    )
  }
}

@Composable
internal fun SubtitleLetters(onMove: (() -> Unit)?) {
  val look = now().subtitleLook
  fun set(how: (SubtitleLook) -> SubtitleLook) = change { it.copy(subtitleLook = how(it.subtitleLook)) }

  Heading(tr("Size and position"))
  Slide(tr("Size"), (look.scale * 100).roundToInt(), 40..300, "${(look.scale * 100).roundToInt()}%", 100) { size -> set { it.copy(scale = size / 100.0) } }
  OneOf(
    listOf(10 to tr("Top"), SubtitleLook.MIDDLE to tr("Middle"), 100 to tr("Bottom")),
    if (look.atTop) 10 else look.position,
  ) { place -> set { it.copy(position = place) } }
  if (onMove != null) Goes(tr("Move and resize with your fingers"), onClick = onMove)
  OnOff(tr("Wrap long lines"), tr("They go on below instead of beyond the screen"), look.wrap) { on -> set { it.copy(wrap = on) } }
  if (look.wrap) Slide(tr("Width"), look.width, 40..100, if (look.width == 100) tr("Whole screen") else "${look.width}%", 100) { width -> set { it.copy(width = width) } }
  OnOff(tr("In the black bar"), tr("Below the picture, where there is one"), look.inBars) { on -> set { it.copy(inBars = on) } }

  Heading(tr("Colour"))
  OneOf(listOf(Ink.WHITE to tr("White"), Ink.YELLOW to tr("Yellow"), Ink.CYAN to tr("Cyan"), Ink.GREEN to tr("Green"), Ink.GREY to tr("Grey")), look.colour) { ink -> set { it.copy(ink = ink) } }
  Heading(tr("Outline and background"))
  OneOf(listOf(Edge.OUTLINE to tr("Outline"), Edge.SHADOW to tr("Shadow"), Edge.BOX to tr("Dark box"), Edge.NONE to tr("Nothing")), look.border) { edge -> set { it.copy(edge = edge) } }
  Heading(tr("Font"))
  val names = mapOf(Letters.PLAIN to tr("Plain"), Letters.SERIF to tr("Serif"), Letters.TYPEWRITER to tr("Typewriter"), Letters.HANDWRITING to tr("Handwritten"))
  if (LetterFiles.offered.size > 1) OneOf(LetterFiles.offered.map { it to names.getValue(it) }, look.letters) { letters -> set { it.copy(letters = letters) } }
  OnOff(tr("Bold"), on = look.bold) { on -> set { it.copy(bold = on) } }
  OnOff(tr("Override styled subtitles"), tr("For subtitles with a look of their own, as in anime"), look.everywhere) { on -> set { it.copy(everywhere = on) } }
  OnOff(tr("Hide sound descriptions"), tr("Removes notes such as [door creaks] and the speaker's name"), look.onlySpeech) { on -> set { it.copy(onlySpeech = on) } }
  if (look != SubtitleLook()) Quiet(tr("Reset")) { set { SubtitleLook() } }
}

@Composable
internal fun SubtitleLanguages() {
  val settings = now()
  Heading(tr("When to show"))
  OneOf(listOf(Shown.ON to tr("Always"), Shown.FOREIGN to tr("Foreign only"), Shown.OFF to tr("Never")), settings.shown) { shown -> change { it.copy(shown = shown) } }
  Note(
    when (settings.shown) {
      Shown.ON -> tr("Subtitles are on when a video starts, if it has any.")
      Shown.FOREIGN -> tr("Only when the sound isn't in your language.")
      Shown.OFF -> tr("Off until you turn them on. Each video remembers your choice.")
    },
  )
  Pick(tr("Subtitle language"), languages(tr("Your phone's language")), settings.textLanguage) { language -> change { it.copy(textLanguage = language) } }
}

// Sound

@Composable
internal fun EqualizerSettings() {
  val settings = now()
  val bands = Sound.BANDS.indices.map { settings.equalizer.getOrElse(it) { 0 } }
  Presets(Sound.PRESETS.map { it.second to tr(it.first) }, bands) { preset -> change { it.copy(equalizer = preset) } }
  Sound.BANDS.zip(listOf(tr("Deep bass"), tr("Bass"), tr("Mids"), tr("Voices"), tr("Treble"))).forEachIndexed { n, (hz, name) ->
    Slide("$name, " + if (hz < 1000) tr("{0} Hz", hz) else "${hz / 1000.0} kHz".replace(".0 ", " "), bands[n], -12..12, "${if (bands[n] > 0) "+" else ""}${bands[n]} dB") { db ->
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
  Heading(tr("Clearer voices"))
  OneOf(listOf(Voices.OFF to tr("Off"), Voices.CLEARER to tr("Clearer"), Voices.MUCH_CLEARER to tr("Stronger")), settings.voices) { voices -> change { it.copy(voices = voices) } }
  Note(tr("Speech gets louder than music and noise."))
  OnOff(tr("Even volume"), tr("Makes quiet scenes louder and loud ones quieter"), settings.evenVolume) { on -> change { it.copy(evenVolume = on) } }
  OnOff(tr("Skip silence"), tr("Plays silent parts at four times the speed"), settings.skipSilence) { on -> change { it.copy(skipSilence = on) } }
  OnOff(tr("Softer on headphones"), tr("Blends left and right a little, as in a room"), settings.headphones) { on -> change { it.copy(headphones = on) } }
  OnOff(tr("Mono"), tr("Both ears get the full sound"), settings.mono) { on -> change { it.copy(mono = on) } }
  Slide(tr("Balance"), settings.balance, -100..100, if (settings.balance == 0) tr("Centred") else if (settings.balance < 0) tr("Left {0}", -settings.balance) else tr("Right {0}", settings.balance)) { side -> change { it.copy(balance = side) } }
}

@Composable
internal fun SoundLanguage() {
  Pick(tr("Sound language"), languages(tr("The video's own choice")), now().soundLanguage) { language -> change { it.copy(soundLanguage = language) } }
}

// Picture

@Composable
internal fun PictureColours() {
  val look = now().picture
  fun set(how: (PictureLook) -> PictureLook) = change { it.copy(picture = how(it.picture)) }
  Presets(
    listOf(
      PictureLook() to tr("Normal"), PictureLook(contrast = 12, colour = 25) to tr("Vivid"), PictureLook(contrast = 15, colour = -15, gamma = -8) to tr("Film"), PictureLook(brightness = 8, gamma = 35) to tr("Night"),
    ), look,
  ) { preset -> set { preset } }
  fun signed(value: Int) = if (value > 0) "+$value" else "$value"
  Slide(tr("Brightness"), look.brightness, -100..100, signed(look.brightness)) { value -> set { it.copy(brightness = value) } }
  Slide(tr("Contrast"), look.contrast, -100..100, signed(look.contrast)) { value -> set { it.copy(contrast = value) } }
  Slide(tr("Saturation"), look.colour, -100..100, if (look.colour == -100) tr("Black and white") else signed(look.colour)) { value -> set { it.copy(colour = value) } }
  Slide(tr("Shadows"), look.gamma, -100..100, signed(look.gamma)) { value -> set { it.copy(gamma = value) } }
  Slide(tr("Tint"), look.hue, -100..100, signed(look.hue)) { value -> set { it.copy(hue = value) } }
}

@Composable
internal fun PictureTaste() {
  val settings = now()
  Heading(tr("Sharpen"))
  OneOf(listOf(Sharper.OFF to tr("Off"), Sharper.ON to tr("On"), Sharper.DRAWN to tr("Anime")), settings.sharper) { how -> change { it.copy(sharper = how) } }
  Note(
    when (settings.sharper) {
      Sharper.OFF -> tr("For small or old videos on a large screen. Uses more battery.")
      Sharper.ON -> tr("Finer edges and smoother skies. Uses more battery.")
      Sharper.DRAWN -> tr("Made for anime and cartoons, with Anime4K. Uses a lot of battery. If the video stutters, take “On”.")
    },
  )
  Heading(tr("Eye comfort"))
  OneOf(listOf(Comfort.OFF to tr("Off"), Comfort.SOFT to tr("Soft"), Comfort.STRONG to tr("Strong")), settings.comfort) { how -> change { it.copy(comfort = how) } }
  Note(tr("Warmer colours and less glare, for watching in the dark."))
  OnOff(tr("Crop black bars"), tr("Only bars that are part of the video itself"), settings.cutBars) { on -> change { it.copy(cutBars = on) } }
  OnOff(tr("Ambient light"), tr("The video's colours glow in the black bars"), on = settings.glow) { on -> change { it.copy(glow = on) } }
  OnOff(tr("Smoother motion"), tr("Fills in frames for fast screens. Uses more battery"), settings.smooth) { on -> change { it.copy(smooth = on) } }
  OnOff(tr("Deinterlace"), tr("For old TV recordings with combed edges on moving things"), settings.deinterlace) { on -> change { it.copy(deinterlace = on) } }
}

@Composable
internal fun DecodingSettings() {
  val settings = now()
  Heading(tr("Decoding"))
  OneOf(listOf(Decoding.AUTO to tr("Auto"), Decoding.HARDWARE to tr("Hardware"), Decoding.SOFTWARE to tr("Software")), settings.decoding) { how -> change { it.copy(decoding = how) } }
  Note(
    when (settings.decoding) {
      Decoding.AUTO -> tr("The phone's video chip where it does well, software for everything else.")
      Decoding.HARDWARE -> tr("The video chip for everything it accepts. Software only if it can't.")
      Decoding.SOFTWARE -> tr("Never the video chip. For videos that look wrong otherwise. Uses more battery.")
    },
  )
}

// The player

internal fun nameOf(shortcut: Shortcut): String = when (shortcut) {
  Shortcut.SPEED -> tr("Speed")
  Shortcut.FILL -> tr("Fill")
  Shortcut.LOCK -> tr("Lock")
  Shortcut.ROTATE -> tr("Rotate")
  Shortcut.FLOAT -> tr("Float")
  Shortcut.SNAPSHOT -> tr("Snapshot")
  Shortcut.SOUND_ONLY -> tr("Sound only")
  Shortcut.SLEEP -> tr("Sleep")
  Shortcut.REPEAT -> tr("Repeat")
  Shortcut.BOOKMARKS -> tr("Bookmarks")
  Shortcut.PICTURE -> tr("Colours")
  Shortcut.EQUALIZER -> tr("Equalizer")
  Shortcut.FAVOURITE -> tr("Favourite")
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
  Shortcut.FAVOURITE -> Glyphs.Heart
}

internal const val MOST_SHORTCUTS = 4

@Composable
internal fun PlayerHabits() {
  val settings = now()
  // The picture first: a tap on it does the same as the switches below
  GestureSketch(settings, Modifier.padding(horizontal = Space.l, vertical = Space.s), ::change)
  Note(tr("Tap a gesture to turn it on or off."))
  OnOff(tr("Swipe up and down"), tr("Brightness on one side, volume on the other"), settings.swipeLevels) { on -> change { it.copy(swipeLevels = on) } }
  if (settings.swipeLevels) OneOf(listOf(false to tr("Brightness left"), true to tr("Volume left")), settings.swapSides) { swap -> change { it.copy(swapSides = swap) } }
  OnOff(tr("Swipe sideways to seek"), on = settings.swipeSeek) { on -> change { it.copy(swipeSeek = on) } }
  OnOff(tr("Pinch to zoom"), on = settings.pinch) { on -> change { it.copy(pinch = on) } }
  OnOff(tr("Double tap to skip"), tr("A double tap in the middle pauses"), settings.doubleTap) { on -> change { it.copy(doubleTap = on) } }
  Heading(tr("Double tap skips by"))
  OneOf(listOf(5, 10, 15, 30).map { it to "$it s" }, settings.skipSeconds) { seconds -> change { it.copy(skipSeconds = seconds) } }
  Heading(tr("Press and hold to speed up"))
  OneOf(listOf(0.0 to tr("Off"), 1.5 to "1.5×", 2.0 to "2×", 3.0 to "3×", 4.0 to "4×"), settings.holdSpeed) { speed -> change { it.copy(holdSpeed = speed) } }

  Heading(tr("Quick buttons"))
  Note(tr("Up to {0}, to have them at hand. Everything is under “More” too.", MOST_SHORTCUTS))
  Shortcut.entries.chunked(4).forEach { row ->
    Row(Modifier.padding(horizontal = Space.s)) {
      row.forEach { one ->
        val on = one in settings.shortcuts
        Tile(iconOf(one), nameOf(one), Modifier.weight(1f), on, toggles = true) {
          change { it.copy(shortcuts = if (on) it.shortcuts - one else (it.shortcuts + one).takeLast(MOST_SHORTCUTS)) }
        }
      }
      repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
    }
  }

  Heading(tr("Hide buttons after"))
  OneOf(listOf(2, 4, 6, 10).map { it to "$it s" }, settings.hideAfter) { seconds -> change { it.copy(hideAfter = seconds) } }
  Note(tr("After this time the buttons disappear."))
  OnOff(tr("Show remaining time"), tr("At the end of the timeline. You can also tap the time to switch"), settings.remaining) { on -> change { it.copy(remaining = on) } }
  OnOff(tr("Clock and battery"), tr("At the top, with the buttons"), settings.clock) { on -> change { it.copy(clock = on) } }

  // Only where there is one
  if (LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY) {
    Heading(tr("With a keyboard"))
    Press.entries.forEach { press ->
      Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(press.title(settings.skipSeconds), Modifier.weight(1f))
        Text(press.sign, Modifier.clip(Radius.mark).background(colours.high).padding(horizontal = Space.s, vertical = Space.xs), style = Type.label.strong)
      }
    }
  }
}

@Composable
internal fun Beginnings() {
  val settings = now()
  Heading(tr("When a video starts"))
  OnOff(tr("Resume where I stopped"), on = settings.goOn) { on -> change { it.copy(goOn = on) } }
  Heading(tr("Speed of new videos"))
  OneOf(listOf(1.0, 1.25, 1.5, 1.75, 2.0).map { it to times(it) }, settings.startSpeed) { speed -> change { it.copy(startSpeed = speed) } }
  Heading(tr("Rotation"))
  OneOf(listOf(Turning.VIDEO to tr("Fit the video"), Turning.SIDEWAYS to tr("Landscape"), Turning.PHONE to tr("Same as phone")), settings.turning) { how -> change { it.copy(turning = how) } }

  Heading(tr("While you watch"))
  OnOff(tr("Autoplay the next episode"), on = settings.playNext) { on -> change { it.copy(playNext = on) } }
  OnOff(tr("Small window when you leave"), tr("The video keeps playing over your other apps"), settings.floatWhenLeaving) { on -> change { it.copy(floatWhenLeaving = on) } }
  OnOff(tr("What did they say?"), tr("Skipping back shows subtitles for the part you missed"), settings.helpWhenSkippingBack) { on -> change { it.copy(helpWhenSkippingBack = on) } }
  OnOff(tr("Skip intros automatically"), tr("When the video has chapters, or you marked the intro"), settings.skipIntros) { on -> change { it.copy(skipIntros = on) } }
}
