package com.mira.player.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.mira.player.App
import com.mira.player.data.Web
import com.mira.player.MainActivity
import androidx.compose.ui.platform.LocalContext
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Voices
import com.mira.player.ui.Choice
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Goes
import com.mira.player.ui.Heading
import com.mira.player.ui.MoreOrLess
import com.mira.player.ui.Motion
import com.mira.player.ui.Note
import com.mira.player.ui.OnOff
import com.mira.player.ui.OneOf
import com.mira.player.ui.Over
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
  LOOKS("Picture"), SLEEP("Sleep timer"), REPEAT("Repeat"), SECOND("Learn a language"), MARKS("Bookmarks");

  /** Where the arrow leads back to. */
  val behind: Panel?
    get() = when (this) {
      SUBTITLES, MORE -> null
      SAID, ONLINE, SECOND -> SUBTITLES
      CHAPTERS, DETAILS, INTRO, LOOKS, SLEEP, REPEAT, MARKS -> MORE
    }
}

/** Comes in from the side when the screen lies, from below when it stands. */
@Composable
fun PanelHost(open: Panel?, onClose: () -> Unit, onBack: (() -> Unit)?, content: @Composable ColumnScope.(Panel) -> Unit) {
  // Kept while it slides out
  var shown by remember { mutableStateOf(open) }
  if (open != null) shown = open
  BackHandler(open != null) { onBack?.invoke() ?: onClose() }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val lying = maxWidth > maxHeight
    AnimatedVisibility(open != null, enter = fadeIn(tween(Motion.NORMAL)), exit = fadeOut(tween(Motion.QUICK))) {
      Box(Modifier.fillMaxSize().background(Over.shade).pointerInput(Unit) { detectTapGestures { onClose() } })
    }
    AnimatedVisibility(
      open != null,
      Modifier.align(if (lying) Alignment.CenterEnd else Alignment.BottomCenter),
      enter = if (lying) slideInHorizontally(tween(Motion.NORMAL)) { it } else slideInVertically(tween(Motion.NORMAL)) { it },
      exit = if (lying) slideOutHorizontally(tween(Motion.NORMAL)) { it } else slideOutVertically(tween(Motion.NORMAL)) { it },
    ) {
      val form = if (lying) Modifier.fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.7f)
      Column(
        form.background(colours.raised)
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
          Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(bottom = Space.l).navigationBarsPadding()) {
            shown?.let { content(it) }
          }
        }
      }
    }
  }
}

@Composable
fun SubtitlesAndSound(player: Player, onMoveSubtitles: () -> Unit, onOpen: (Panel) -> Unit) {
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
      Heading("Look")
      val look = settings.subtitleLook
      fun change(how: (SubtitleLook) -> SubtitleLook) = player.settings { it.copy(subtitleLook = how(it.subtitleLook)) }
      Goes("Move and resize with your fingers", onClick = onMoveSubtitles)
      MoreOrLess(
        "Size",
        "${(look.scale * 100).roundToInt()}%",
        { change { it.copy(scale = (it.scale - 0.1).coerceAtLeast(0.4)) } },
        { change { it.copy(scale = (it.scale + 0.1).coerceAtMost(3.0)) } },
      )
      OnOff("Yellow", on = look.yellow) { on -> change { it.copy(yellow = on) } }
      OnOff("Dark box behind them", on = look.box) { on -> change { it.copy(box = on) } }
      Heading("Timing")
      MoreOrLess(
        if (delay == 0.0) "In time" else if (delay > 0) "Shown later" else "Shown earlier",
        String.format(Locale.ROOT, "%+.1f s", delay).takeIf { delay != 0.0 } ?: "0 s",
        { player.setSubtitleDelay(((delay - 0.1) * 10).roundToInt() / 10.0) },
        { player.setSubtitleDelay(((delay + 0.1) * 10).roundToInt() / 10.0) },
      )
    }
  } else {
    val audio = tracks.filter { it.kind == TrackKind.AUDIO }
    if (audio.size > 1) {
      Heading("Language")
      audio.forEach { track -> Choice(track.label, track.detail, track.selected) { player.chooseAudio(track.id) } }
    }
    Heading("Clearer voices")
    OneOf(listOf(Voices.OFF to "Off", Voices.CLEARER to "Clearer", Voices.MUCH_CLEARER to "Much"), settings.voices) { voices ->
      player.settings { it.copy(voices = voices) }
    }
    Note("Speech gets louder than music and noise.")
    OnOff("Even volume", "Quiet scenes louder, loud ones quieter", settings.evenVolume) { on -> player.settings { it.copy(evenVolume = on) } }
    OnOff("Skip silence", "Goes four times as fast where nothing is to be heard", settings.skipSilence) { on -> player.settings { it.copy(skipSilence = on) } }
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
fun More(
  player: Player,
  filled: Boolean,
  onLock: () -> Unit,
  onRotate: () -> Unit,
  onFloat: (() -> Unit)?,
  onFill: () -> Unit,
  onOpen: (Panel) -> Unit,
) {
  val speed by player.speed.collectAsState()
  val chapters by player.chapters.collectAsState()
  val video by player.video.collectAsState()

  Row(Modifier.padding(horizontal = Space.s)) {
    Tile(Glyphs.Lock, "Lock", Modifier.weight(1f), onClick = onLock)
    Tile(Glyphs.Rotate, "Rotate", Modifier.weight(1f), onClick = onRotate)
    if (onFloat != null) Tile(Glyphs.Float, "Float", Modifier.weight(1f), onClick = onFloat)
    Tile(Glyphs.Fill, "Fill", Modifier.weight(1f), on = filled, onClick = onFill)
  }
  MoreTiles(player, onOpen)
  Heading("Speed")
  OneOf(SPEEDS.map { it to times(it) }, speed) { player.setSpeed(it) }
  MoreOrLess(
    "Exactly",
    times(speed),
    { player.setSpeed(((speed - 0.05) * 20).roundToInt().coerceAtLeast(5) / 20.0) },
    { player.setSpeed(((speed + 0.05) * 20).roundToInt().coerceAtMost(80) / 20.0) },
  )
  Goes("Picture", "Sharper, warmer, without black bars") { onOpen(Panel.LOOKS) }
  Goes("Bookmarks", "To find a place again") { onOpen(Panel.MARKS) }
  if (chapters.size > 1) Goes("Chapters", "${chapters.size} of them") { onOpen(Panel.CHAPTERS) }
  if (video?.tidy?.isEpisode == true) Goes("Skip the intro", "In every episode of this show") { onOpen(Panel.INTRO) }
  if (video?.address?.let(Web::isWeb) == true) {
    val context = LocalContext.current
    Goes("Download this video", "To watch it without the internet") { context.startActivity(MainActivity.load(context, video!!.address)) }
  }
  Goes("About this video") { onOpen(Panel.DETAILS) }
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
