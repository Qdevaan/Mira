package com.mira.player.player

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.MainActivity
import com.mira.player.data.Comfort
import com.mira.player.data.PictureLook
import com.mira.player.data.Sharper
import com.mira.player.data.Web
import com.mira.player.held
import com.mira.player.said
import com.mira.player.tr
import com.mira.player.ui.Choice
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Goes
import com.mira.player.ui.Grip
import com.mira.player.ui.Grouped
import com.mira.player.ui.Heading
import com.mira.player.ui.Hue
import com.mira.player.ui.LocalEdge
import com.mira.player.ui.MoreOrLess
import com.mira.player.ui.Motion
import com.mira.player.ui.Note
import com.mira.player.ui.OneOf
import com.mira.player.ui.Radius
import com.mira.player.ui.Round
import com.mira.player.ui.RowBones
import com.mira.player.ui.Size as Sizes
import com.mira.player.ui.Slide
import com.mira.player.ui.SoundTaste
import com.mira.player.ui.Space
import com.mira.player.ui.Tap
import com.mira.player.ui.Tile
import com.mira.player.ui.Type
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.onCard
import com.mira.player.ui.reading
import com.mira.player.ui.strong
import com.mira.player.ui.times
import com.mira.player.ui.turn
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

enum class Panel(private val english: String) {
  SUBTITLES(said("Subtitles")), SOUND(said("Sound")), MORE(said("More")), CHAPTERS(said("Chapters")), DETAILS(said("About this video")),
  SAID(said("Search the dialogue")), ONLINE(said("Subtitles online")), INTRO(said("Skip the intro")),
  LOOKS(said("Picture")), SLEEP(said("Sleep timer")), REPEAT(said("Repeat")), SECOND(said("Learn a language")), MARKS(said("Bookmarks")),
  LETTERS(said("Subtitle style")), TIMING(said("Subtitle timing")), HEARD(said("Subtitles from the speech")), TOGETHER(said("Watch together")), EQUALIZER(said("Equalizer")), COLOURS(said("Colours")), SHAPE(said("Shape")), SPEED(said("Speed")), HABITS(said("Player settings"));

  val title: String get() = tr(english)
}

/**
 * Comes in from the side when the screen lies, from below when it stands, and lies on top of the video. One can also push it back
 * to where it came from.
 */
@Composable
fun PanelHost(open: Panel?, onClose: () -> Unit, onBack: (() -> Unit)?, behind: (Panel?) -> Panel?, content: @Composable ColumnScope.(Panel) -> Unit) {
  // Kept while it slides out
  var shown by remember { mutableStateOf(open) }
  if (open != null) shown = open
  val scope = rememberCoroutineScope()
  val pushed = remember { Animatable(0f) }
  LaunchedEffect(open != null) { if (open != null) pushed.snapTo(0f) }
  BackHandler(open != null) { onBack?.invoke() ?: onClose() }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val lying = maxWidth > maxHeight
    val most = maxHeight * SHEET
    if (open != null) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } })
    AnimatedVisibility(
      open != null,
      Modifier.align(if (lying) Alignment.CenterEnd else Alignment.BottomCenter),
      enter = if (lying) slideInHorizontally(Motion.settle()) { it } else slideInVertically(Motion.settle()) { it },
      exit = if (lying) slideOutHorizontally(tween(Motion.NORMAL)) { it } else slideOutVertically(tween(Motion.NORMAL)) { it },
    ) {
      Column(
        Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End)).padding(Space.s)
          .graphicsLayer { if (lying) translationX = pushed.value else translationY = pushed.value }
          .then(if (lying) Modifier.fillMaxHeight().width(Sizes.panel) else Modifier.widthIn(max = Sizes.sheet).fillMaxWidth().heightIn(max = most))
          .clip(Radius.sheet).background(colours.background)
          // Not through to the video
          .pointerInput(Unit) { detectTapGestures { } },
      ) {
        Column(
          Modifier.fillMaxWidth().draggable(
            rememberDraggableState { by -> scope.launch { pushed.snapTo((pushed.value + by).coerceAtLeast(0f)) } },
            if (lying) Orientation.Horizontal else Orientation.Vertical,
            onDragStopped = { speed -> if (pushed.value > FAR || (speed > FLUNG && pushed.value > 0f)) onClose() else pushed.animateTo(0f, Motion.settle()) },
          ),
        ) {
          if (!lying) Grip()
          Row(Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.m, top = if (lying) Space.s else Dp.Hairline, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) Tap(Glyphs.Back, tr("Back"), onClick = onBack) else Spacer(Modifier.width(Space.l))
            Text(shown?.title.orEmpty(), Modifier.weight(1f).semantics { heading() }, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Round(Glyphs.Close, tr("Close"), ground = colours.raised, onClick = onClose)
          }
        }
        CompositionLocalProvider(LocalEdge provides Space.m) {
          AnimatedContent(shown, transitionSpec = { turn(deeper = behind(targetState) == initialState, fromRight = false) }, label = "panel") { which ->
            if (which == Panel.SAID) {
              // A long list, which scrolls by itself
              Column(Modifier.imePadding()) { content(Panel.SAID) }
            } else {
              Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(bottom = Space.m)) {
                CompositionLocalProvider(LocalLayoutDirection provides reading()) { Grouped { which?.let { this@Column.content(it) } } }
              }
            }
          }
        }
      }
    }
  }
}

/** Pushed so far, or so fast, it goes. In pixels, and pixels in a second. */
private const val FAR = 240f
private const val FLUNG = 1_600f

@Composable
fun SubtitleChoice(player: Player, onOpen: (Panel) -> Unit) {
  val tracks by player.tracks.collectAsState()
  val settings by App.app.settings.flow.collectAsState()
  val help by player.helpUntilMs.collectAsState()
  val delay by player.subtitleDelay.collectAsState()
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
    if (file != null) {
      // So that it is still there the next time
      runCatching { App.app.contentResolver.takePersistableUriPermission(file, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      player.addSubtitles(file)
    }
  }
  val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLES }
  val chosen = subtitles.firstOrNull { it.selected && help == null }
  if (subtitles.isEmpty()) {
    Note(tr("This video has no subtitles of its own."))
  } else {
    Choice(tr("Off"), chosen = chosen == null) { player.chooseSubtitles(null) }
    subtitles.forEach { track -> Choice(track.label, track.detail, track.id == chosen?.id) { player.chooseSubtitles(track.id) } }
    Heading(tr("Customise"))
    Goes(tr("Subtitle style"), tr("Size, position, colours and font"), Glyphs.Letters, Hue.BLUE) { onOpen(Panel.LETTERS) }
    Goes(tr("Subtitle timing"), if (delay == 0.0) tr("Too early or late, unreadable characters") else String.format(Locale.ROOT, "%+.1f s", delay), Glyphs.Sleep, Hue.ORANGE) { onOpen(Panel.TIMING) }
  }
  Heading(tr("Add more"))
  Goes(tr("Find subtitles online"), tr("At OpenSubtitles.com"), Glyphs.Globe, Hue.TEAL) { onOpen(Panel.ONLINE) }
  if (Ears.possible) Goes(tr("Write them from the speech"), tr("Your phone listens and writes them down"), Glyphs.Listen, Hue.VIOLET) { onOpen(Panel.HEARD) }
  Goes(tr("Add a subtitle file"), tr("From your phone"), Glyphs.Folder) { pick.launch(arrayOf("*/*")) }
  if (subtitles.any { it.isText }) {
    Heading(tr("Use them"))
    Goes(tr("Learn a language"), listOfNotNull(tr("On").takeIf { settings.learn }, subtitles.firstOrNull { it.second }?.label).joinToString(", "), Glyphs.Learn, Hue.GREEN) { onOpen(Panel.SECOND) }
    Goes(tr("Search the dialogue"), icon = Glyphs.Search, hue = Hue.PINK) { onOpen(Panel.SAID) }
  }
}

@Composable
fun SoundChoice(player: Player, onOpen: (Panel) -> Unit) {
  val tracks by player.tracks.collectAsState()
  val settings by App.app.settings.flow.collectAsState()
  val bluetooth by player.bluetooth.collectAsState()
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
    if (file != null) {
      runCatching { App.app.contentResolver.takePersistableUriPermission(file, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      player.addSound(file)
    }
  }
  val audio = tracks.filter { it.kind == TrackKind.AUDIO }
  if (audio.size > 1) audio.forEach { track -> Choice(track.label, track.detail, track.selected) { player.chooseAudio(track.id) } }
  if (audio.size > 1) Spacer(Modifier.height(Space.xs))
  Goes(tr("Equalizer"), Sound.PRESETS.firstOrNull { (_, bands) -> bands == Sound.BANDS.indices.map { settings.equalizer.getOrElse(it) { 0 } } }?.first?.let { tr(it) } ?: tr("Your own"), Glyphs.Equalizer, Hue.PINK) { onOpen(Panel.EQUALIZER) }
  Goes(tr("Add a sound file"), tr("Another language from your phone"), Glyphs.Folder) { pick.launch(arrayOf("audio/*", "video/*", "application/octet-stream")) }
  SoundTaste()
  Heading(if (bluetooth) tr("Timing with Bluetooth") else tr("Timing"))
  val late = if (bluetooth) settings.bluetoothDelayMs else settings.soundDelayMs
  fun shift(by: Int) = player.settings {
    val new = (late + by).coerceIn(-2_000, 2_000)
    if (bluetooth) it.copy(bluetoothDelayMs = new) else it.copy(soundDelayMs = new)
  }
  MoreOrLess(
    if (late == 0) tr("In time") else if (late > 0) tr("Sound comes later") else tr("Sound comes earlier"),
    if (late == 0) "0 s" else String.format(Locale.ROOT, "%+.2f s", late / 1000.0), { shift(-50) }, { shift(50) },
  )
  Note(if (bluetooth) tr("Out of sync with the lips? Tap − if the sound is late. This is remembered for Bluetooth.") else tr("Out of sync with the lips? Tap − if the sound is late. This is remembered."))
}

private val SPEEDS = listOf(0.75, 1.0, 1.25, 1.5, 2.0)

@Composable
fun SpeedSettings(player: Player) {
  val speed by player.speed.collectAsState()
  OneOf(SPEEDS.map { it to times(it) }, speed) { player.setSpeed(it) }
  Slide(tr("Exactly"), (speed * 20).roundToInt(), 5..80, times(speed), 20) { player.setSpeed(it / 20.0) }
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
  val hearts by App.app.hearts.flow.collectAsState()
  val together by App.app.together.state.collectAsState()
  val tracks by player.tracks.collectAsState()
  val spoken = tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.selected }
  val written = tracks.firstOrNull { it.kind == TrackKind.SUBTITLES && it.selected }

  Row(Modifier.padding(horizontal = LocalEdge.current).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    Large(Glyphs.Subtitles, tr("Subtitles"), written?.label ?: tr("Off"), Modifier.weight(1f)) { onOpen(Panel.SUBTITLES) }
    Large(Glyphs.Volume, tr("Sound"), spoken?.label.orEmpty(), Modifier.weight(1f)) { onOpen(Panel.SOUND) }
  }
  Spacer(Modifier.height(Space.s))
  Tiles(
    listOfNotNull(
      TileOf(Glyphs.Lock, tr("Lock"), onClick = doings.lock),
      TileOf(Glyphs.Rotate, tr("Rotate"), onClick = doings.rotate),
      doings.float?.let { TileOf(Glyphs.Float, tr("Float"), onClick = it) },
      TileOf(Glyphs.Fill, tr("Fill"), doings.filled, doings.fill),
      TileOf(Glyphs.Headphones, tr("Sound only"), soundOnly) { player.setSoundOnly(!soundOnly) },
      // What is private doesn't belong in the gallery
      if (video?.hidden != true && !soundOnly) TileOf(Glyphs.Camera, tr("Snapshot")) { snapshot(context, player) } else null,
      TileOf(Glyphs.Sleep, tr("Sleep"), sleep != null) { onOpen(Panel.SLEEP) },
      TileOf(Glyphs.Repeat, tr("Repeat"), loop != Player.Loop()) { onOpen(Panel.REPEAT) },
    ),
  )
  Heading(tr("Speed"))
  SpeedSettings(player)
  Heading(tr("Picture and sound"))
  Tiles(
    listOf(
      TileOf(Glyphs.Contrast, tr("Colours"), settings.picture != PictureLook()) { onOpen(Panel.COLOURS) },
      TileOf(Glyphs.Aspect, tr("Shape"), shape != Player.Shape()) { onOpen(Panel.SHAPE) },
      TileOf(Glyphs.Tune, tr("Picture"), settings.sharper != Sharper.OFF || settings.comfort != Comfort.OFF) { onOpen(Panel.LOOKS) },
      TileOf(Glyphs.Equalizer, tr("Equalizer"), settings.equalizer.any { it != 0 }) { onOpen(Panel.EQUALIZER) },
    ),
  )
  Heading(tr("This video"))
  Tiles(
    listOfNotNull(
      TileOf(Glyphs.Bookmark, tr("Bookmarks")) { onOpen(Panel.MARKS) },
      if (chapters.size > 1) TileOf(Glyphs.Chapters, tr("Chapters")) { onOpen(Panel.CHAPTERS) } else null,
      if (video?.tidy?.isEpisode == true) TileOf(Glyphs.Next, tr("Skip the intro")) { onOpen(Panel.INTRO) } else null,
      if (video?.address?.let(Web::isWeb) == true) TileOf(Glyphs.Download, tr("Download this video")) { context.startActivity(MainActivity.load(context, video!!.address)) } else null,
      if (video?.hidden != true) TileOf(Glyphs.Heart, tr("Favourite"), video?.key in hearts) { video?.let(App.app::heart) } else null,
      video?.takeIf { !it.hidden }?.let { one -> TileOf(Glyphs.Tv, tr("Play on a TV")) { context.startActivity(MainActivity.tv(context, one)) } },
      if (together != null || video?.let(Together::mayShare) == true) TileOf(Glyphs.People, tr("Watch together"), together != null) { onOpen(Panel.TOGETHER) } else null,
      TileOf(Glyphs.Info, tr("About this video")) { onOpen(Panel.DETAILS) },
    ),
  )
  Spacer(Modifier.height(Space.s))
  Goes(tr("Player settings"), tr("Gestures, buttons and more"), Glyphs.Settings, Hue.SLATE) { onOpen(Panel.HABITS) }
}

class TileOf(val icon: ImageVector, val name: String, val on: Boolean = false, val onClick: () -> Unit)

/** On a card, four in a row. What is left keeps its size. */
@Composable
private fun Tiles(tiles: List<TileOf>) = Column(Modifier.onCard().fillMaxWidth().padding(Space.s)) {
  tiles.chunked(4).forEach { row ->
    Row {
      row.forEach { Tile(it.icon, it.name, Modifier.weight(1f), it.on, onClick = it.onClick) }
      repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
    }
  }
}

/** One of the two that are wanted most, with what is chosen there. */
@Composable
private fun Large(icon: ImageVector, name: String, now: String, modifier: Modifier, onClick: () -> Unit) {
  Row(
    modifier.fillMaxHeight().clip(Radius.control).background(colours.raised).clickable(role = Role.Button, onClick = onClick).heightIn(min = Sizes.row).padding(Space.m),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Box(Modifier.size(Sizes.sign).background(colours.accent, Radius.play), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(Sizes.icon), tint = colours.onAccent) }
    Column(Modifier.weight(1f)) {
      Text(name, style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (now.isNotEmpty()) Text(now, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

fun snapshot(context: Context, player: Player) = player.savePicture { saved ->
  Toast.makeText(context, if (saved) tr("Saved in your gallery, in “Mira”") else tr("This picture can't be saved"), Toast.LENGTH_SHORT).show()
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
  if (details?.isEmpty() == true) Note(tr("There is no information about this video yet."))
  details?.forEach { (name, value) ->
    Column(Modifier.onCard().fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m)) {
      Text(name, style = Type.caption, color = colours.muted)
      Text(held(value))
    }
  }
}
