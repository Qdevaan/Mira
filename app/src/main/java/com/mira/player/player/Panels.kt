package com.mira.player.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Voices
import com.mira.player.ui.clock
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
    AnimatedVisibility(open != null, enter = fadeIn(), exit = fadeOut()) {
      Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).pointerInput(Unit) { detectTapGestures { onClose() } })
    }
    AnimatedVisibility(
      open != null,
      Modifier.align(if (lying) Alignment.CenterEnd else Alignment.BottomCenter),
      enter = if (lying) slideInHorizontally { it } else slideInVertically { it },
      exit = if (lying) slideOutHorizontally { it } else slideOutVertically { it },
    ) {
      val form = if (lying) Modifier.fillMaxHeight().padding(10.dp).width(380.dp) else Modifier.fillMaxWidth().padding(10.dp).heightIn(max = maxHeight * 0.7f)
      Column(
        form.clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f))
          // Not through to the video
          .pointerInput(Unit) { detectTapGestures { } },
      ) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          if (onBack != null) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
          } else {
            Spacer(Modifier.width(12.dp))
          }
          Text(shown?.title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          IconButton(onClose) { Icon(Icons.Rounded.Close, "Close") }
        }
        if (shown == Panel.SAID) {
          // A long list, which scrolls by itself
          Column(Modifier.padding(bottom = 10.dp).imePadding()) { content(Panel.SAID) }
        } else {
          Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            shown?.let { content(it) }
          }
        }
      }
    }
  }
}

@Composable
fun Heading(text: String) {
  Text(
    text,
    Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
  )
}

@Composable
fun Choice(title: String, detail: String = "", chosen: Boolean, onChoose: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(chosen, role = Role.RadioButton, onClick = onChoose)
      .background(if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
      .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (chosen) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
  }
}

@Composable
fun OnOff(title: String, detail: String = "", on: Boolean, onChange: (Boolean) -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).toggleable(on, role = Role.Switch, onValueChange = onChange)
      .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title)
      if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null)
  }
}

@Composable
fun Goes(title: String, detail: String = "", icon: ImageVector? = null, onClick: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
      Text(title)
      if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
fun MoreOrLess(title: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f))
    IconButton(onLess) { Icon(Icons.Rounded.Remove, "Less: $title") }
    Text(value, Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    IconButton(onMore) { Icon(Icons.Rounded.Add, "More: $title") }
  }
}

/** A few short answers side by side. */
@Composable
fun <T> OneOf(answers: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
  Row(
    modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    answers.forEach { (answer, text) ->
      val on = answer == chosen
      Box(
        Modifier.weight(1f).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
          .selectable(on, role = Role.RadioButton) { onChoose(answer) }.heightIn(min = 38.dp).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text,
          color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
        )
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

  OneOf(listOf(false to "Subtitles", true to "Sound"), sound, Modifier.padding(vertical = 8.dp)) { sound = it }
  if (!sound) {
    val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLES }
    val chosen = subtitles.firstOrNull { it.selected && help == null }
    Choice("Off", chosen = chosen == null) { player.chooseSubtitles(null) }
    subtitles.forEach { track -> Choice(track.label, track.detail, track.id == chosen?.id) { player.chooseSubtitles(track.id) } }
    Goes("Add a subtitle file", if (subtitles.isEmpty()) "This video has none of its own" else "") { pick.launch(arrayOf("*/*")) }
    Goes("Find subtitles online") { onOpen(Panel.ONLINE) }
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
    Text(
      "Speech gets louder than music and noise.",
      Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
    Text(
      "Lips and voices don't fit? Tap − if the sound is late. It is remembered${if (bluetooth) " for Bluetooth" else ""}.",
      Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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

  Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Tile(Icons.Rounded.Lock, "Lock", Modifier.weight(1f), onClick = onLock)
    Tile(Icons.Rounded.ScreenRotation, "Rotate", Modifier.weight(1f), onClick = onRotate)
    if (onFloat != null) Tile(Icons.Rounded.PictureInPictureAlt, "Float", Modifier.weight(1f), onClick = onFloat)
    Tile(Icons.Rounded.CropFree, "Fill", Modifier.weight(1f), on = filled, onClick = onFill)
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
  val details by produceState(emptyList<Pair<String, String>>()) { value = player.details() }
  details.forEach { (name, value) ->
    Column(Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
      Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(value)
    }
  }
}

@Composable
fun Tile(icon: ImageVector, text: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
  Column(
    modifier.clip(RoundedCornerShape(18.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
      .clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    val color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Icon(icon, null, Modifier.size(24.dp), tint = color)
    Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
  }
}
