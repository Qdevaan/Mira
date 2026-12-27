package com.mira.player.player

import android.content.Context
import android.widget.Toast
import androidx.compose.ui.graphics.vector.ImageVector
import com.mira.player.data.Comfort
import com.mira.player.data.PictureLook
import com.mira.player.data.Sharper
import com.mira.player.ui.Slide
import com.mira.player.ui.SoundTaste
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import com.mira.player.App
import com.mira.player.data.Web
import com.mira.player.MainActivity
import androidx.compose.ui.platform.LocalContext
import com.mira.player.ui.Choice
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Goes
import com.mira.player.ui.Heading
import com.mira.player.ui.MoreOrLess
import com.mira.player.ui.Motion
import com.mira.player.ui.Note
import com.mira.player.ui.OneOf
import com.mira.player.ui.RowBones
import com.mira.player.ui.Size as Sizes
import com.mira.player.ui.Space
import com.mira.player.ui.Tap
import com.mira.player.ui.Tile
import com.mira.player.ui.Type
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.times
import java.util.Locale
import kotlin.math.roundToInt

enum class Panel(val title: String) {
  SUBTITLES("Subtitles and sound"), MORE("More"), CHAPTERS("Chapters"), DETAILS("About this video"),
  SAID("What was said"), ONLINE("Subtitles online"), INTRO("Skip the intro"),
  LOOKS("Picture"), SLEEP("Sleep timer"), REPEAT("Repeat"), SECOND("Learn a language"), MARKS("Bookmarks"),
  LETTERS("Look of the subtitles"), TIMING("Timing of the subtitles"), EQUALIZER("Equalizer"), COLOURS("Colours"), SHAPE("Shape"), SPEED("Speed"), HABITS("Player settings");

  /** Where the arrow leads back to. */
  val behind: Panel?
    get() = when (this) {
      SUBTITLES, MORE -> null
      SAID, ONLINE, SECOND, LETTERS, TIMING -> SUBTITLES
      else -> MORE
    }
}

/**
 * Comes in from the side when the screen lies, from below when it stands. [onRoom] learns how much it takes there, so that the video can keep
 * clear of it: whoever changes the colours or the subtitles has to see them.
 */
@Composable
fun PanelHost(open: Panel?, onClose: () -> Unit, onBack: (() -> Unit)?, onRoom: (IntSize) -> Unit, content: @Composable ColumnScope.(Panel) -> Unit) {
  // Kept while it slides out
  var shown by remember { mutableStateOf(open) }
  if (open != null) shown = open
  BackHandler(open != null) { onBack?.invoke() ?: onClose() }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val lying = maxWidth > maxHeight
    if (open != null) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
    AnimatedVisibility(
      open != null,
      Modifier.align(if (lying) Alignment.CenterEnd else Alignment.BottomCenter),
      enter = if (lying) slideInHorizontally(tween(Motion.NORMAL)) { it } else slideInVertically(tween(Motion.NORMAL)) { it },
      exit = if (lying) slideOutHorizontally(tween(Motion.NORMAL)) { it } else slideOutVertically(tween(Motion.NORMAL)) { it },
    ) {
      val form = if (lying) Modifier.fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.7f)
      Column(
        form.onSizeChanged { onRoom(if (lying) IntSize(it.width, 0) else IntSize(0, it.height)) }.background(colours.raised)
          // Not through to the video
          .pointerInput(Unit) { detectTapGestures { } }
          .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End)).then(if (lying) Modifier.width(Sizes.panel) else Modifier),
      ) {
        Row(Modifier.fillMaxWidth().padding(Space.xs), verticalAlignment = Alignment.CenterVertically) {
          if (onBack != null) Tap(Glyphs.Back, "Back", onClick = onBack) else Spacer(Modifier.width(Space.m))
          Text(shown?.title.orEmpty(), Modifier.weight(1f).semantics { heading() }, style = Type.title)
          Tap(Glyphs.Close, "Close", onClick = onClose)
        }
        if (shown == Panel.SAID) {
          // A long list, which scrolls by itself
          Column(Modifier.imePadding()) { content(Panel.SAID) }
        } else {
          // Each begins at its beginning, wherever the one before was
          key(shown) {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(bottom = Space.l).navigationBarsPadding()) {
              shown?.let { content(it) }
            }
          }
        }
      }
    }
  }
}

@Composable
fun SubtitlesAndSound(player: Player, onOpen: (Panel) -> Unit) {
  val tracks by player.tracks.collectAsState()
  val settings by App.app.settings.flow.collectAsState()
  val help by player.helpUntilMs.collectAsState()
  val delay by player.subtitleDelay.collectAsState()
  val bluetooth by player.bluetooth.collectAsState()
  var sound by remember { mutableStateOf(false) }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
    if (file != null) {
      // So that it is still there the next time
      runCatching { App.app.contentResolver.takePersistableUriPermission(file, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      player.addSubtitles(file)
    }
  }

  val pickSound = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
    if (file != null) {
      runCatching { App.app.contentResolver.takePersistableUriPermission(file, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      player.addSound(file)
    }
  }

  OneOf(listOf(false to "Subtitles", true to "Sound"), sound) { sound = it }
  if (!sound) {
    val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLES }
    val chosen = subtitles.firstOrNull { it.selected && help == null }
    Choice("Off", chosen = chosen == null) { player.chooseSubtitles(null) }
    subtitles.forEach { track -> Choice(track.label, track.detail, track.id == chosen?.id) { player.chooseSubtitles(track.id) } }
    if (subtitles.isEmpty()) Note("This video has no subtitles of its own.")
    Goes("Find subtitles online", "At OpenSubtitles.com") { onOpen(Panel.ONLINE) }
    Goes("Add a subtitle file", "From your phone") { pick.launch(arrayOf("*/*")) }
    if (subtitles.any { it.isText }) {
      Goes("Learn a language", listOfNotNull("On".takeIf { settings.learn }, subtitles.firstOrNull { it.second }?.label).joinToString(", ")) { onOpen(Panel.SECOND) }
    }
    if (subtitles.any { it.isText }) Goes("Search what was said") { onOpen(Panel.SAID) }

    if (subtitles.isNotEmpty()) {
      Heading("Your way")
      Goes("Look of the subtitles", "Size, place, width, colours and letters", Glyphs.Letters) { onOpen(Panel.LETTERS) }
      Goes("Timing of the subtitles", if (delay == 0.0) "Too early or too late, strange letters" else String.format(Locale.ROOT, "%+.1f s", delay), Glyphs.Sleep) { onOpen(Panel.TIMING) }
    }
  } else {
    val audio = tracks.filter { it.kind == TrackKind.AUDIO }
    if (audio.size > 1) {
      Heading("Language")
      audio.forEach { track -> Choice(track.label, track.detail, track.selected) { player.chooseAudio(track.id) } }
    }
    Goes("Add a sound file", "Another language from your phone") { pickSound.launch(arrayOf("audio/*", "video/*", "application/octet-stream")) }
    Goes("Equalizer", Sound.PRESETS.firstOrNull { (_, bands) -> bands == Sound.BANDS.indices.map { settings.equalizer.getOrElse(it) { 0 } } }?.first ?: "Your own", Glyphs.Equalizer) { onOpen(Panel.EQUALIZER) }
    SoundTaste()
    Heading(if (bluetooth) "Timing with Bluetooth" else "Timing")
    val late = if (bluetooth) settings.bluetoothDelayMs else settings.soundDelayMs
    fun shift(by: Int) = player.settings {
      val new = (late + by).coerceIn(-2_000, 2_000)
      if (bluetooth) it.copy(bluetoothDelayMs = new) else it.copy(soundDelayMs = new)
    }
    MoreOrLess(
      if (late == 0) "In time" else if (late > 0) "Sound comes later" else "Sound comes earlier",
      if (late == 0) "0 s" else String.format(Locale.ROOT, "%+.2f s", late / 1000.0), { shift(-50) }, { shift(50) },
    )
    Note("Lips and voices don't fit? Tap − if the sound is late. It is remembered${if (bluetooth) " for Bluetooth" else ""}.")
  }
}

private val SPEEDS = listOf(0.75, 1.0, 1.25, 1.5, 2.0)

@Composable
fun SpeedSettings(player: Player) {
  val speed by player.speed.collectAsState()
  OneOf(SPEEDS.map { it to times(it) }, speed) { player.setSpeed(it) }
  Slide("Exactly", (speed * 20).roundToInt(), 5..80, times(speed), 20) { player.setSpeed(it / 20.0) }
}

/** What the tiles do that belong to the screen, and not to the video. */
class Doings(val filled: Boolean, val lock: () -> Unit, val rotate: () -> Unit, val float: (() -> Unit)?, val fill: () -> Unit)

/** Everything there is, in groups, as tiles with a name each. */
@Composable
fun More(player: Player, doings: Doings, onOpen: (Panel) -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsState()
  val chapters by player.chapters.collectAsState()
  val video by player.video.collectAsState()
  val shape by player.shape.collectAsState()
  val soundOnly by player.soundOnly.collectAsState()
  val sleep by player.sleep.collectAsState()
  val loop by player.loop.collectAsState()

  Tiles(
    listOfNotNull(
      TileOf(Glyphs.Lock, "Lock", onClick = doings.lock),
      TileOf(Glyphs.Rotate, "Rotate", onClick = doings.rotate),
      doings.float?.let { TileOf(Glyphs.Float, "Float", onClick = it) },
      TileOf(Glyphs.Fill, "Fill", doings.filled, doings.fill),
      TileOf(Glyphs.Headphones, "Sound only", soundOnly) { player.setSoundOnly(!soundOnly) },
      // What is private doesn't belong in the gallery
      if (video?.hidden != true && !soundOnly) TileOf(Glyphs.Camera, "Snapshot") { snapshot(context, player) } else null,
      TileOf(Glyphs.Sleep, "Sleep", sleep != null) { onOpen(Panel.SLEEP) },
      TileOf(Glyphs.Repeat, "Repeat", loop != Player.Loop()) { onOpen(Panel.REPEAT) },
    ),
  )
  Heading("Speed")
  SpeedSettings(player)
  Heading("Picture and sound")
  Tiles(
    listOf(
      TileOf(Glyphs.Contrast, "Colours", settings.picture != PictureLook()) { onOpen(Panel.COLOURS) },
      TileOf(Glyphs.Aspect, "Shape", shape != Player.Shape()) { onOpen(Panel.SHAPE) },
      TileOf(Glyphs.Tune, "Picture", settings.sharper != Sharper.OFF || settings.comfort != Comfort.OFF) { onOpen(Panel.LOOKS) },
      TileOf(Glyphs.Equalizer, "Equalizer", settings.equalizer.any { it != 0 }) { onOpen(Panel.EQUALIZER) },
    ),
  )
  Heading("This video")
  Tiles(
    listOfNotNull(
      TileOf(Glyphs.Bookmark, "Bookmarks") { onOpen(Panel.MARKS) },
      if (chapters.size > 1) TileOf(Glyphs.Chapters, "Chapters") { onOpen(Panel.CHAPTERS) } else null,
      if (video?.tidy?.isEpisode == true) TileOf(Glyphs.Next, "Skip the intro") { onOpen(Panel.INTRO) } else null,
      if (video?.address?.let(Web::isWeb) == true) TileOf(Glyphs.Download, "Download this video") { context.startActivity(MainActivity.load(context, video!!.address)) } else null,
      TileOf(Glyphs.Info, "About this video") { onOpen(Panel.DETAILS) },
    ),
  )
  Goes("Player settings", "Gestures, buttons and more", Glyphs.Settings) { onOpen(Panel.HABITS) }
}

class TileOf(val icon: ImageVector, val name: String, val on: Boolean = false, val onClick: () -> Unit)

/** Four in a row, and what is left keeps its size. */
@Composable
private fun Tiles(tiles: List<TileOf>) = tiles.chunked(4).forEach { row ->
  Row(Modifier.padding(horizontal = Space.s)) {
    row.forEach { Tile(it.icon, it.name, Modifier.weight(1f), it.on, onClick = it.onClick) }
    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
  }
}

fun snapshot(context: Context, player: Player) = player.savePicture { saved ->
  Toast.makeText(context, if (saved) "Saved in your gallery, in “Mira”" else "This picture can't be saved", Toast.LENGTH_SHORT).show()
}

@Composable
fun ChapterList(player: Player, onDone: () -> Unit) {
  val chapters by player.chapters.collectAsState()
  val position by player.positionMs.collectAsState()
  val now = Chapter.at(chapters, position)
  chapters.forEach { chapter ->
    Choice(chapter.title, clock(chapter.startMs), chapter == now) {
      player.seekTo(chapter.startMs)
      onDone()
    }
  }
}

@Composable
fun Details(player: Player) {
  // Once: these don't change while one reads them
  val details by produceState<List<Pair<String, String>>?>(null) { value = player.details() }
  if (details == null) RowBones(5, picture = false)
  if (details?.isEmpty() == true) Note("Nothing is known of this video yet.")
  details?.forEach { (name, value) ->
    Column(Modifier.padding(horizontal = Space.l, vertical = Space.s)) {
      Text(name, style = Type.caption, color = colours.muted)
      Text(value)
    }
  }
}
