package com.mira.player.ui

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Backup
import com.mira.player.data.Library
import com.mira.player.data.Look
import com.mira.player.data.Settings
import com.mira.player.data.Tint
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The groups of settings, each on a page of its own. */
enum class Part(val title: String, val detail: String, val icon: ImageVector) {
  LOOK("Look", "Dark, light and colours", Glyphs.Palette),
  SUBTITLES("Subtitles", "Size, place, colours and languages", Glyphs.Subtitles),
  SOUND("Sound", "Equalizer, voices and languages", Glyphs.Equalizer),
  PICTURE("Picture", "Colours, sharpness and decoding", Glyphs.Contrast),
  GESTURES("Gestures and buttons", "What fingers do, and what stands in the player", Glyphs.Swipe),
  WATCHING("Watching", "How videos begin and go on", Glyphs.Play),
  LIBRARY("Library and privacy", "Posters, a lock and subtitle files", Glyphs.Videos),
  LOADING("Downloads", "How many connections", Glyphs.Download),
  UPDATES("New versions", "Mira gets them by itself", Glyphs.Update),
  BACKUP("Backup", "Take everything to another phone", Glyphs.Save),
  FORMATS("What Mira can play", "Every kind of video and sound", Glyphs.Info),
}

@Composable
fun SettingsPage(onBack: () -> Unit, onPcs: () -> Unit, onPrivate: () -> Unit, onCleanUp: () -> Unit, onPart: (Part) -> Unit) {
  var asked by rememberSaveable { mutableStateOf("") }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing())) {
    PageTitle("Settings", onBack)
    Field(asked, "Search the settings", Modifier.padding(horizontal = Space.l, vertical = Space.s), Glyphs.Search) { asked = it }
    if (asked.isNotBlank()) {
      val found = SettingsWords.find(asked)
      if (found.isEmpty()) Note("There is no setting like that.")
      found.forEach { one -> Goes(one.title, one.part.title, one.part.icon) { onPart(one.part) } }
      return@Column
    }
    Heading("Your videos")
    Goes("Videos on your PC", "Over your Wi-Fi, without copying them", Glyphs.Computer, onPcs)
    Goes("Private videos", "Behind your fingerprint", Glyphs.Lock, onPrivate)
    Goes("Clean up", "Watched, twice on the phone, or very large", Glyphs.Delete, onCleanUp)
    Heading("Settings")
    Part.entries.forEach { part -> Goes(part.title, part.detail, part.icon) { onPart(part) } }
    Note(
      "Mira ${BuildConfig.VERSION_NAME}\nPlays with mpv and FFmpeg. Free software under the GNU GPL, version 3. Letters: Archivo. Icons: Material Symbols.",
      Modifier.padding(top = Space.xl),
    )
  }
}

@Composable
fun SettingsPart(part: Part, onBack: () -> Unit) {
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing())) {
    PageTitle(part.title, onBack)
    when (part) {
      Part.LOOK -> LookSettings()
      Part.SUBTITLES -> {
        SubtitleSample()
        SubtitleLetters(onMove = null)
        SubtitleLanguages()
        OnlineSettings()
      }
      Part.SOUND -> {
        Heading("Equalizer")
        EqualizerSettings()
        SoundTaste()
        Heading("Language")
        SoundLanguage()
      }
      Part.PICTURE -> {
        Heading("Colours")
        PictureColours()
        PictureTaste()
        DecodingSettings()
      }
      Part.GESTURES -> PlayerHabits()
      Part.WATCHING -> Beginnings()
      Part.LIBRARY -> LibrarySettings()
      Part.LOADING -> LoadingSettings()
      Part.UPDATES -> UpdateSettings()
      Part.BACKUP -> BackupSettings()
      Part.FORMATS -> Formats()
    }
  }
}

@Composable
private fun now(): Settings {
  val settings by App.app.settings.flow.collectAsState()
  return settings
}

private fun change(how: (Settings) -> Settings) = App.app.settings.change(how)

private fun tell(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

@Composable
private fun LookSettings() {
  val settings = now()
  OneOf(listOf(Look.DARK to "Dark", Look.BLACK to "Black", Look.LIGHT to "Light", Look.PHONE to "Like phone"), settings.look) { look -> change { it.copy(look = look) } }
  Heading("One colour")
  Tints(settings.tint) { tint -> change { it.copy(tint = tint) } }
  Note("For the play button, for how far a video has gone, and for what is chosen.")
}

@Composable
private fun LibrarySettings() {
  val context = LocalContext.current
  val settings = now()
  OnOff("Posters", "For your films and shows. Looks up their names at TVmaze and Wikipedia", settings.posters) { on -> change { it.copy(posters = on) } }
  OnOff("Lock Mira", "Asks for your fingerprint when you were away for a minute", settings.lock) { on ->
    if (on && !context.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
      tell(context, "Your phone needs a screen lock first, such as a PIN or a fingerprint")
    } else {
      App.app.open.value = true
      change { it.copy(lock = on) }
    }
  }
  if (Build.VERSION.SDK_INT >= 30) {
    Goes("Show every kind of video file", if (Library.mayReadAllFiles()) "Allowed" else "Android hides rare ones, and subtitle files, until you allow “access to all files”") {
      runCatching { context.startActivity(allFilesPage(context.packageName)) }
    }
  }
}

@Composable
private fun OnlineSettings() {
  val settings = now()
  Heading("From OpenSubtitles.com")
  SubtitleLanguage()
  var writing by remember { mutableStateOf(false) }
  if (settings.subtitleKey.isEmpty() && BuildConfig.SUBTITLE_KEY.isEmpty()) {
    Goes("Set it up", "Needs a free key from them, once") { writing = true }
  } else {
    Note("Ready. Find them while you watch, under “Subtitles and sound”, or along with a download.")
    if (settings.subtitleKey.isNotEmpty()) Goes("Use another key") { writing = true }
  }
  if (writing) Question("OpenSubtitles.com", { writing = false }, "Done", { writing = false }) { SubtitleKey { writing = false } }
}

@Composable
private fun LoadingSettings() {
  Heading("Connections for a download")
  OneOf(listOf(1, 4, 8, 16).map { it to "$it" }, now().connections) { count -> change { it.copy(connections = count) } }
  Note("More are faster where a server is slow with each. Mira uses fewer if a server doesn't want that many.")
  Heading("Downloads at the same time")
  OneOf(listOf(1, 2, 3, 4).map { it to "$it" }, now().downloads) { count ->
    change { it.copy(downloads = count) }
    App.app.downloads.start()
  }
  OnOff("Also over mobile data", "Otherwise downloads wait for Wi-Fi, unless you say so for one", now().loadAnywhere) { on ->
    change { it.copy(loadAnywhere = on) }
    App.app.downloads.start()
  }
}

@Composable
private fun BackupSettings() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to ->
    if (to != null) scope.launch {
      val fine = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(App.app.backup().text().toByteArray()) } }.isSuccess }
      tell(context, if (fine) "The backup is saved" else "The backup can't be written there")
    }
  }
  val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from ->
    if (from != null) scope.launch {
      val old = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(from)!!.use { Backup.read(it.readBytes().decodeToString()) } }.getOrNull() }
      if (old != null) App.app.bringBack(old)
      tell(context, if (old != null) "Everything is back" else "This is no backup of Mira")
    }
  }
  Goes("Save a backup", "Where you were in your videos, bookmarks, collections and settings. Not the videos") { save.launch("Mira backup.json") }
  Goes("Bring one back", "Adds to what is here") { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
}

private fun nameOf(tint: Tint, dark: Boolean) = when (tint) {
  Tint.PLAIN -> if (dark) "White" else "Black"
  Tint.YELLOW -> "Yellow"
  Tint.RED -> "Red"
  Tint.GREEN -> "Green"
  Tint.BLUE -> "Blue"
  Tint.PHONE -> "Your phone's"
}

private fun near(one: Color, other: Color): Boolean = abs(one.red - other.red) + abs(one.green - other.green) + abs(one.blue - other.blue) < 0.35f

/** The colour of the play button, of how far a video has gone, and of what is chosen. */
@Composable
private fun Tints(chosen: Tint, onChoose: (Tint) -> Unit) {
  val phone = phoneTint(LocalContext.current)
  val dark = colours.dark
  // Where the phone's colour is nearly one of the others, two dots that look the same help nobody
  val others = Tint.entries.filter { it != Tint.PHONE }.map { paletteOf(Look.DARK, it, true).accent }
  val same = phone != null && others.any { near(it, phone.first) }
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.s, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
    Tint.entries.filter { it != Tint.PHONE || it == chosen || (phone != null && !same) }.forEach { tint ->
      val palette = paletteOf(if (dark) Look.DARK else Look.LIGHT, tint, dark, phone)
      val on = tint == chosen
      Box(
        Modifier.size(Size.touch).clip(Radius.play).selectable(on, role = Role.RadioButton) { onChoose(tint) }.semantics { contentDescription = nameOf(tint, dark) },
        contentAlignment = Alignment.Center,
      ) {
        Box(Modifier.size(Size.iconLarge).background(palette.accent, Radius.play), contentAlignment = Alignment.Center) {
          if (on) Icon(Glyphs.Check, null, Modifier.size(Size.icon), tint = palette.onAccent)
        }
      }
    }
    Text(nameOf(chosen, dark), Modifier.weight(1f).padding(horizontal = Space.s), style = Type.label, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
