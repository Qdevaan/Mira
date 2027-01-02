package com.mira.player.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.mira.player.player.Press
import com.mira.player.player.Sound
import com.mira.player.player.SubtitleInks
import com.mira.player.tr
import kotlin.math.roundToInt


/*
 * The settings in groups. Each one is the same in the app's settings and beside a video that plays, where one sees at once what it does.
 */

private fun change(how: (Settings) -> Settings) = App.app.settings.change(how)

private fun languages(none: String) = listOf<Pair<String?, String>>(null to none) + LANGUAGES.map { it.substringBefore('-') }.distinct().map { it to languageName(it) }.sortedBy { it.second }

// Subtitles

/** Two lines of them on the film one watched last, as they would be in the player. */
@Composable
internal fun SubtitleSample() {
  val look = now().subtitleLook
  val film by Film.shown.collectAsStateWithLifecycle()
  val ink = Color(android.graphics.Color.parseColor(SubtitleInks.of(look.colour)))
  val style = (if (look.bold) Type.body.strong else Type.body).times(look.scale.toFloat().coerceAtMost(1.8f)).like(look.letters).copy(textAlign = TextAlign.Center)
  val words = tr("This is how your subtitles\nwill look in a video.")
  Box(
    Modifier.padding(horizontal = Space.l).padding(bottom = Space.s).fillMaxWidth().aspectRatio(16f / 9f).clip(Radius.control).background(Over.ground).padding(Dp.Hairline),
    contentAlignment = if (look.atTop) Alignment.TopCenter else if (look.position <= SubtitleLook.MIDDLE) Alignment.Center else Alignment.BottomCenter,
  ) {
    film?.let { Still(it, Modifier.matchParentSize(), cut = Cut.TALL, corner = Corner.control) }
    Box(Modifier.fillMaxWidth(look.width / 100f).padding(Space.m), contentAlignment = Alignment.Center) {
      if (look.border == Edge.OUTLINE) Text(words, color = Over.ground, style = style.copy(drawStyle = Stroke(with(LocalDensity.current) { Size.cut.toPx() }, join = StrokeJoin.Round)))
      Text(
        words, if (look.border == Edge.BOX) Modifier.background(Over.bar, Radius.mark).padding(horizontal = Space.s) else Modifier, color = ink,
        style = if (look.border == Edge.SHADOW) style.copy(shadow = Shadow(Over.ground, Offset(0f, with(LocalDensity.current) { Size.ring.toPx() }), with(LocalDensity.current) { Space.xs.toPx() })) else style,
      )
    }
  }
}

@Composable
internal fun SubtitleLetters(onMove: (() -> Unit)?) {
  val look = now().subtitleLook
  fun set(how: (SubtitleLook) -> SubtitleLook) = change { it.copy(subtitleLook = how(it.subtitleLook)) }

  Slide(tr("Size"), (look.scale * 100).roundToInt(), 40..300, "${(look.scale * 100).roundToInt()}%", 100) { size -> set { it.copy(scale = size / 100.0) } }
  Among(
    tr("Position"), listOf(10 to tr("Top"), SubtitleLook.MIDDLE to tr("Middle"), 100 to tr("Bottom")),
    if (look.atTop) 10 else look.position,
  ) { place -> set { it.copy(position = place) } }
  if (onMove != null) Goes(tr("Move and resize with your fingers"), onClick = onMove)
  OnOff(tr("Wrap long lines"), tr("They go on below instead of beyond the screen"), look.wrap) { on -> set { it.copy(wrap = on) } }
  if (look.wrap) Slide(tr("Width"), look.width, 40..100, if (look.width == 100) tr("Whole screen") else "${look.width}%", 100) { width -> set { it.copy(width = width) } }
  OnOff(tr("In the black bar"), tr("Below the picture, where there is one"), look.inBars) { on -> set { it.copy(inBars = on) } }
  Apart()
  Inks(look.colour) { ink -> set { it.copy(ink = ink) } }
  Among(tr("Outline and background"), listOf(Edge.OUTLINE to tr("Outline"), Edge.SHADOW to tr("Shadow"), Edge.BOX to tr("Dark box"), Edge.NONE to tr("Nothing")), look.border) { edge -> set { it.copy(edge = edge) } }
  val names = mapOf(Letters.PLAIN to tr("Plain"), Letters.SERIF to tr("Serif"), Letters.TYPEWRITER to tr("Typewriter"), Letters.HANDWRITING to tr("Handwritten"))
  if (LetterFiles.offered.size > 1) Among(tr("Font"), LetterFiles.offered.map { it to names.getValue(it) }, look.letters) { letters -> set { it.copy(letters = letters) } }
  OnOff(tr("Bold"), on = look.bold) { on -> set { it.copy(bold = on) } }
  Apart()
  OnOff(tr("Override styled subtitles"), tr("For subtitles with a look of their own, as in anime"), look.everywhere) { on -> set { it.copy(everywhere = on) } }
  OnOff(tr("Hide sound descriptions"), tr("Removes notes such as [door creaks] and the speaker's name"), look.onlySpeech) { on -> set { it.copy(onlySpeech = on) } }
  if (look != SubtitleLook()) Soft(tr("Reset"), Modifier.alone()) { set { SubtitleLook() } }
}

@Composable
private fun Inks(chosen: Ink, onChoose: (Ink) -> Unit) = Row(
  Modifier.onCard().fillMaxWidth().padding(start = if (LocalOnCard.current) Space.l else LocalEdge.current, end = Space.s, top = Space.xs, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically,
) {
  Text(tr("Colour"), Modifier.weight(1f))
  listOf(Ink.WHITE to tr("White"), Ink.YELLOW to tr("Yellow"), Ink.CYAN to tr("Cyan"), Ink.GREEN to tr("Green"), Ink.GREY to tr("Grey")).forEach { (ink, name) ->
    Dot(name, SolidColor(Color(android.graphics.Color.parseColor(SubtitleInks.of(ink)))), ink == chosen) { onChoose(ink) }
  }
}

@Composable
internal fun SubtitleLanguages() {
  val settings = now()
  Among(
    tr("When to show"), listOf(Shown.ON to tr("Always"), Shown.FOREIGN to tr("Foreign only"), Shown.OFF to tr("Never")), settings.shown,
    when (settings.shown) {
      Shown.ON -> tr("Subtitles are on when a video starts, if it has any.")
      Shown.FOREIGN -> tr("Only when the sound isn't in your language.")
      Shown.OFF -> tr("Off until you turn them on. Each video remembers your choice.")
    },
  ) { shown -> change { it.copy(shown = shown) } }
  Pick(tr("Subtitle language"), languages(tr("Same as phone")), settings.textLanguage) { language -> change { it.copy(textLanguage = language) } }
}

// Sound

/** From the lowest tones to the highest, as [Sound] has them. */
internal fun bandsOf(settings: Settings): List<Int> = Sound.BANDS.indices.map { settings.equalizer.getOrElse(it) { 0 } }

/** What the equalizer is set to, by its name. */
internal fun presetOf(settings: Settings): String = bandsOf(settings).let { now -> Sound.PRESETS.firstOrNull { it.second == now }?.first?.let { tr(it) } ?: tr("Your own") }

@Composable
internal fun EqualizerSettings() {
  val bands = bandsOf(now())
  val side = if (LocalOnCard.current) Space.l else LocalEdge.current
  Column(Modifier.onCard().fillMaxWidth().padding(vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.l)) {
    CompositionLocalProvider(LocalEdge provides side) { OneOf(Sound.PRESETS.map { it.second to tr(it.first) }, bands, onCard = true) { preset -> change { it.copy(equalizer = preset) } } }
    val names = Sound.BANDS.zip(listOf(tr("Deep bass"), tr("Bass"), tr("Mids"), tr("Voices"), tr("Treble"))) { hz, name -> (if (hz < 1000) tr("{0} Hz", hz) else "${hz / 1000.0} kHz".replace(".0 ", " ")) to name }
    Faders(bands, -12..12, names, { if (it > 0) "+$it dB" else "$it dB" }) { n, db -> change { it.copy(equalizer = bandsOf(it).toMutableList().also { all -> all[n] = db }) } }
  }
}

@Composable
internal fun SoundTaste() {
  val settings = now()
  Among(tr("Clearer voices"), listOf(Voices.OFF to tr("Off"), Voices.CLEARER to tr("Clearer"), Voices.MUCH_CLEARER to tr("Stronger")), settings.voices, tr("Speech gets louder than music and noise.")) { voices -> change { it.copy(voices = voices) } }
  OnOff(tr("Even volume"), tr("Makes quiet scenes louder and loud ones quieter"), settings.evenVolume) { on -> change { it.copy(evenVolume = on) } }
  OnOff(tr("Skip silence"), tr("Plays silent parts at four times the speed"), settings.skipSilence) { on -> change { it.copy(skipSilence = on) } }
  OnOff(tr("Softer on headphones"), tr("Blends left and right a little, as in a room"), settings.headphones) { on -> change { it.copy(headphones = on) } }
  OnOff(tr("Mono"), tr("Both ears get the full sound"), settings.mono) { on -> change { it.copy(mono = on) } }
  Slide(tr("Balance"), settings.balance, -100..100, if (settings.balance == 0) tr("Centred") else if (settings.balance < 0) tr("Left {0}", -settings.balance) else tr("Right {0}", settings.balance)) { side -> change { it.copy(balance = side) } }
}

@Composable
internal fun SoundLanguage() {
  Pick(tr("Sound language"), languages(tr("Automatic")), now().soundLanguage) { language -> change { it.copy(soundLanguage = language) } }
}

// Picture

/** Not [named] where the panel around it is called that already. */
@Composable
internal fun PictureColours(named: Boolean = true) {
  val look = now().picture
  fun set(how: (PictureLook) -> PictureLook) = change { it.copy(picture = how(it.picture)) }
  val looks = listOf(
    PictureLook() to tr("Normal"), PictureLook(contrast = 12, colour = 25) to tr("Vivid"), PictureLook(contrast = 15, colour = -15, gamma = -8) to tr("Film"), PictureLook(brightness = 8, gamma = 35) to tr("Night"),
  )
  if (named) Among(tr("Colours"), looks, look) { preset -> set { preset } } else OneOf(looks, look) { preset -> set { preset } }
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
  Among(
    tr("Sharpen"), listOf(Sharper.OFF to tr("Off"), Sharper.ON to tr("On"), Sharper.DRAWN to tr("Anime")), settings.sharper,
    when (settings.sharper) {
      Sharper.OFF -> tr("For small or old videos on a large screen. Uses more battery.")
      Sharper.ON -> tr("Finer edges and smoother skies. Uses more battery.")
      Sharper.DRAWN -> tr("Made for anime and cartoons, with Anime4K. Uses a lot of battery. If the video stutters, take “On”.")
    },
  ) { how -> change { it.copy(sharper = how) } }
  Among(tr("Eye comfort"), listOf(Comfort.OFF to tr("Off"), Comfort.SOFT to tr("Soft"), Comfort.STRONG to tr("Strong")), settings.comfort, tr("Warmer colours and less glare, for watching in the dark.")) { how -> change { it.copy(comfort = how) } }
  OnOff(tr("Crop black bars"), tr("Only bars that are part of the video itself"), settings.cutBars) { on -> change { it.copy(cutBars = on) } }
  OnOff(tr("Ambient light"), tr("The video's colours glow in the black bars"), on = settings.glow) { on -> change { it.copy(glow = on) } }
  OnOff(tr("Smoother motion"), tr("Fills in frames for fast screens. Uses more battery"), settings.smooth) { on -> change { it.copy(smooth = on) } }
  OnOff(tr("Deinterlace"), tr("For old TV recordings with combed edges on moving things"), settings.deinterlace) { on -> change { it.copy(deinterlace = on) } }
}

@Composable
internal fun DecodingSettings() {
  val settings = now()
  Among(
    tr("Decoding"), listOf(Decoding.AUTO to tr("Auto"), Decoding.HARDWARE to tr("Hardware"), Decoding.SOFTWARE to tr("Software")), settings.decoding,
    when (settings.decoding) {
      Decoding.AUTO -> tr("The phone's video chip where it does well, software for everything else.")
      Decoding.HARDWARE -> tr("The video chip for everything it accepts. Software only if it can't.")
      Decoding.SOFTWARE -> tr("Never the video chip. For videos that look wrong otherwise. Uses more battery.")
    },
  ) { how -> change { it.copy(decoding = how) } }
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

/** What one can choose from. Turning the picture and the small window are always at the top of the player, so they needn't be at hand once more. */
internal val SHORTCUTS = Shortcut.entries - Shortcut.ROTATE - Shortcut.FLOAT

@Composable
internal fun PlayerHabits() {
  val settings = now()
  // The picture first: a tap on it does the same as the switches below
  GestureSketch(settings, Modifier.padding(horizontal = LocalEdge.current), ::change)
  Note(tr("Tap a gesture to turn it on or off."))
  OnOff(tr("Double tap to skip"), tr("A double tap in the middle pauses"), settings.doubleTap) { on -> change { it.copy(doubleTap = on) } }
  Among(tr("Double tap skips by"), listOf(5, 10, 15, 30).map { it to tr("{0} s", it) }, settings.skipSeconds) { seconds -> change { it.copy(skipSeconds = seconds) } }
  Among(tr("Press and hold to speed up"), listOf(0.0 to tr("Off"), 1.5 to "1.5×", 2.0 to "2×", 3.0 to "3×", 4.0 to "4×"), settings.holdSpeed) { speed -> change { it.copy(holdSpeed = speed) } }
  Apart()
  OnOff(tr("Swipe up and down"), tr("Brightness on one side, volume on the other"), settings.swipeLevels) { on -> change { it.copy(swipeLevels = on) } }
  if (settings.swipeLevels) Among(tr("Left side"), listOf(false to tr("Brightness"), true to tr("Volume")), settings.swapSides) { swap -> change { it.copy(swapSides = swap) } }
  OnOff(tr("Swipe sideways to seek"), on = settings.swipeSeek) { on -> change { it.copy(swipeSeek = on) } }
  OnOff(tr("Pinch to zoom"), on = settings.pinch) { on -> change { it.copy(pinch = on) } }

  Heading(tr("Quick buttons"))
  Column(Modifier.onCard().fillMaxWidth().padding(Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
    SHORTCUTS.chunked(4).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        row.forEach { one ->
          val on = one in settings.shortcuts
          Tile(iconOf(one), nameOf(one), Modifier.weight(1f), on, toggles = true) {
            change { it.copy(shortcuts = if (on) it.shortcuts - one else (it.shortcuts.filter(SHORTCUTS::contains) + one).takeLast(MOST_SHORTCUTS)) }
          }
        }
        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
  Note(tr("Up to {0}, to have them at hand. Everything is under “More” too.", MOST_SHORTCUTS))
  Among(tr("Hide buttons after"), listOf(2, 4, 6, 10).map { it to tr("{0} s", it) }, settings.hideAfter, tr("After this time the buttons disappear.")) { seconds -> change { it.copy(hideAfter = seconds) } }
  OnOff(tr("Show remaining time"), tr("At the end of the timeline. You can also tap the time to switch"), settings.remaining) { on -> change { it.copy(remaining = on) } }
  OnOff(tr("Clock and battery"), tr("At the top, with the buttons"), settings.clock) { on -> change { it.copy(clock = on) } }

  // Only where there is one
  if (LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY) {
    Heading(tr("With a keyboard"))
    Press.entries.forEach { press ->
      Row(Modifier.onCard().fillMaxWidth().heightIn(min = Size.row).padding(horizontal = Space.l, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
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
  Among(tr("Speed of new videos"), listOf(1.0, 1.25, 1.5, 1.75, 2.0).map { it to times(it) }, settings.startSpeed) { speed -> change { it.copy(startSpeed = speed) } }
  Among(tr("Rotation"), listOf(Turning.VIDEO to tr("Fit the video"), Turning.SIDEWAYS to tr("Landscape"), Turning.PHONE to tr("Same as phone")), settings.turning) { how -> change { it.copy(turning = how) } }
  Heading(tr("While you watch"))
  OnOff(tr("Autoplay the next episode"), on = settings.playNext) { on -> change { it.copy(playNext = on) } }
  OnOff(tr("Small window when you leave"), tr("The video keeps playing over your other apps"), settings.floatWhenLeaving) { on -> change { it.copy(floatWhenLeaving = on) } }
  OnOff(tr("What did they say?"), tr("Skipping back shows subtitles for the part you missed"), settings.helpWhenSkippingBack) { on -> change { it.copy(helpWhenSkippingBack = on) } }
  OnOff(tr("Skip intros automatically"), tr("When the video has chapters, or you marked the intro"), settings.skipIntros) { on -> change { it.copy(skipIntros = on) } }
}
