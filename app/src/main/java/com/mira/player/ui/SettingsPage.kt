package com.mira.player.ui

import com.mira.player.Tongue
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
import com.mira.player.said
import com.mira.player.tr
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The groups of settings, each on a page of its own. */
enum class Part(private val named: String, private val about: String, val icon: ImageVector) {
  LOOK(said("Appearance"), said("Dark, light, colours and language"), Glyphs.Palette),
  SUBTITLES(said("Subtitles"), said("Size, position, colours and languages"), Glyphs.Subtitles),
  SOUND(said("Sound"), said("Equalizer, voices and languages"), Glyphs.Equalizer),
  PICTURE(said("Picture"), said("Colours, sharpness and decoding"), Glyphs.Contrast),
  GESTURES(said("Gestures and buttons"), said("Swipes, taps and quick buttons"), Glyphs.Swipe),
  WATCHING(said("Watching"), said("Resuming, speed and rotation"), Glyphs.Play),
  LIBRARY(said("Library and privacy"), said("Posters, a lock and subtitle files"), Glyphs.Videos),
  LOADING(said("Downloads"), said("Speed and mobile data"), Glyphs.Download),
  UPDATES(said("Updates"), said("Mira updates itself"), Glyphs.Update),
  BACKUP(said("Backup"), said("Move everything to another phone"), Glyphs.Save),
  FORMATS(said("Supported formats"), said("Video, sound and subtitles"), Glyphs.Info);

  val title: String get() = tr(named)
  val detail: String get() = tr(about)
}

@Composable
fun SettingsPage(onBack: () -> Unit, onPcs: () -> Unit, onPrivate: () -> Unit, onCleanUp: () -> Unit, onPart: (Part) -> Unit) {
  var asked by rememberSaveable { mutableStateOf("") }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing())) {
    PageTitle(tr("Settings"), onBack)
    Field(asked, tr("Search the settings"), Modifier.padding(horizontal = Space.l, vertical = Space.s), Glyphs.Search) { asked = it }
    if (asked.isNotBlank()) {
      val found = SettingsWords.find(asked)
      if (found.isEmpty()) Note(tr("No setting found."))
      found.forEach { one -> Goes(one.title, one.part.title, one.part.icon) { onPart(one.part) } }
      return@Column
    }
    Heading(tr("Your videos"))
    Goes(tr("Videos on your PC"), tr("Over Wi-Fi, without copying them"), Glyphs.Computer, onPcs)
    Goes(tr("Private videos"), tr("Behind your fingerprint"), Glyphs.Lock, onPrivate)
    Goes(tr("Clean up"), tr("Watched, duplicate and very large videos"), Glyphs.Delete, onCleanUp)
    Heading(tr("Settings"))
    Part.entries.forEach { part -> Goes(part.title, part.detail, part.icon) { onPart(part) } }
    Note(
      tr("Mira {0}\nPlays with mpv and FFmpeg. Free software under the GNU GPL, version 3. Letters: Archivo. Icons: Material Symbols.", BuildConfig.VERSION_NAME),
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
        Heading(tr("Equalizer"))
        EqualizerSettings()
        SoundTaste()
        Heading(tr("Language"))
        SoundLanguage()
      }
      Part.PICTURE -> {
        Heading(tr("Colours"))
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
  OneOf(listOf(Look.DARK to tr("Dark"), Look.BLACK to tr("Black"), Look.LIGHT to tr("Light"), Look.PHONE to tr("Same as phone")), settings.look) { look -> change { it.copy(look = look) } }
  Heading(tr("Accent colour"))
  Tints(settings.tint) { tint -> change { it.copy(tint = tint) } }
  Note(tr("Used for the play button, progress and whatever is selected."))
  Pick(tr("App language"), listOf("" to tr("Same as phone")) + Tongue.ALL, settings.language) { language ->
    change { it.copy(language = language) }
    App.app.speak()
  }
}

@Composable
private fun LibrarySettings() {
  val context = LocalContext.current
  val settings = now()
  OnOff(tr("Posters"), tr("For films and shows. Looks up their names on TVmaze and Wikipedia"), settings.posters) { on -> change { it.copy(posters = on) } }
  OnOff(tr("Lock Mira"), tr("Asks for your fingerprint after a minute away"), settings.lock) { on ->
    if (on && !context.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
      tell(context, tr("Your phone needs a screen lock first, such as a PIN or a fingerprint"))
    } else {
      App.app.open.value = true
      change { it.copy(lock = on) }
    }
  }
  if (Build.VERSION.SDK_INT >= 30) {
    Goes(tr("Show all types of video files"), if (Library.mayReadAllFiles()) tr("Allowed") else tr("Android hides rare types and subtitle files until you allow “access to all files”")) {
      runCatching { context.startActivity(allFilesPage(context.packageName)) }
    }
  }
}

@Composable
private fun OnlineSettings() {
  val settings = now()
  Heading(tr("From OpenSubtitles.com"))
  SubtitleLanguage()
  var writing by remember { mutableStateOf(false) }
  if (settings.subtitleKey.isEmpty() && BuildConfig.SUBTITLE_KEY.isEmpty()) {
    Goes(tr("Set up"), tr("Needs a free key, only once")) { writing = true }
  } else {
    Note(tr("Ready. Find them while you watch, under “Subtitles and sound”, or along with a download."))
    if (settings.subtitleKey.isNotEmpty()) Goes(tr("Use another key")) { writing = true }
  }
  if (writing) Question("OpenSubtitles.com", { writing = false }, tr("Done"), { writing = false }) { SubtitleKey { writing = false } }
}

@Composable
private fun LoadingSettings() {
  Heading(tr("Connections per download"))
  OneOf(listOf(1, 4, 8, 16).map { it to "$it" }, now().connections) { count -> change { it.copy(connections = count) } }
  Note(tr("More can be faster on slow servers. Mira uses fewer if a server limits them."))
  Heading(tr("Simultaneous downloads"))
  OneOf(listOf(1, 2, 3, 4).map { it to "$it" }, now().downloads) { count ->
    change { it.copy(downloads = count) }
    App.app.downloads.start()
  }
  OnOff(tr("Allow mobile data"), tr("When off, downloads wait for Wi-Fi unless you allow one"), now().loadAnywhere) { on ->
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
      tell(context, if (fine) tr("Backup saved") else tr("The backup can't be saved there"))
    }
  }
  val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from ->
    if (from != null) scope.launch {
      val old = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(from)!!.use { Backup.read(it.readBytes().decodeToString()) } }.getOrNull() }
      if (old != null) App.app.bringBack(old)
      tell(context, if (old != null) tr("Backup restored") else tr("This isn't a Mira backup"))
    }
  }
  Goes(tr("Save a backup"), tr("Positions, bookmarks, collections and settings, but not the videos")) { save.launch("Mira backup.json") }
  Goes(tr("Restore a backup"), tr("Adds to what is already here")) { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
}

private fun nameOf(tint: Tint, dark: Boolean) = when (tint) {
  Tint.PLAIN -> if (dark) tr("White") else tr("Black")
  Tint.YELLOW -> tr("Yellow")
  Tint.RED -> tr("Red")
  Tint.GREEN -> tr("Green")
  Tint.BLUE -> tr("Blue")
  Tint.PHONE -> tr("Your phone's")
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
