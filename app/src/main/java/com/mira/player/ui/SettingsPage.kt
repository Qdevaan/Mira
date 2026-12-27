package com.mira.player.ui

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.Tongue
import com.mira.player.data.Backup
import com.mira.player.data.Decoding
import com.mira.player.data.Library
import com.mira.player.data.Look
import com.mira.player.data.Settings
import com.mira.player.data.Shown
import com.mira.player.data.Tint
import com.mira.player.data.Video
import com.mira.player.data.Voices
import com.mira.player.player.Sound
import com.mira.player.said
import com.mira.player.tr
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The groups of settings, each on a page of its own. */
enum class Part(private val named: String, val icon: ImageVector, val hue: Hue) {
  LOOK(said("Appearance"), Glyphs.Palette, Hue.PINK),
  LANGUAGE(said("App language"), Glyphs.Globe, Hue.BLUE),
  SUBTITLES(said("Subtitles"), Glyphs.Subtitles, Hue.BLUE),
  SOUND(said("Sound"), Glyphs.Equalizer, Hue.PINK),
  PICTURE(said("Picture"), Glyphs.Contrast, Hue.ORANGE),
  GESTURES(said("Gestures and buttons"), Glyphs.Swipe, Hue.VIOLET),
  WATCHING(said("Watching"), Glyphs.Play, Hue.GREEN),
  LIBRARY(said("Library and privacy"), Glyphs.Shield, Hue.TEAL),
  LOADING(said("Downloads"), Glyphs.Download, Hue.BLUE),
  UPDATES(said("Updates"), Glyphs.Update, Hue.GREEN),
  BACKUP(said("Backup"), Glyphs.Save, Hue.VIOLET),
  FORMATS(said("Supported formats"), Glyphs.Movie, Hue.ORANGE),
  ABOUT(said("About Mira"), Glyphs.Info, Hue.PINK);

  val title: String get() = tr(named)
}

/** How it is set right now, so that one often needn't open the page at all. */
private fun stateOf(part: Part, settings: Settings, dark: Boolean): String = when (part) {
  Part.LOOK -> listOf(nameOf(settings.look), nameOf(settings.tint, dark)).joinToString(", ")
  Part.LANGUAGE -> Tongue.ALL.first { it.first == Tongue.language }.second
  Part.SUBTITLES -> listOf(nameOf(settings.shown), "${(settings.subtitleLook.scale * 100).roundToInt()}%").joinToString(", ")
  Part.SOUND -> listOf(
    tr("Equalizer") + ": " + (Sound.PRESETS.firstOrNull { (_, bands) -> bands == Sound.BANDS.indices.map { settings.equalizer.getOrElse(it) { 0 } } }?.first?.let { tr(it) } ?: tr("Your own")),
    tr("Clearer voices").takeIf { settings.voices != Voices.OFF },
  ).filterNotNull().joinToString(", ")
  Part.PICTURE -> tr("Decoding") + ": " + nameOf(settings.decoding)
  Part.GESTURES -> tr("Double tap: {0} s", settings.skipSeconds)
  Part.WATCHING -> listOfNotNull(tr("Resume where I stopped").takeIf { settings.goOn }, times(settings.startSpeed)).joinToString(", ")
  Part.LIBRARY -> listOfNotNull(tr("Posters").takeIf { settings.posters }, tr("Lock Mira").takeIf { settings.lock }).joinToString(", ").ifEmpty { tr("Folders, posters and a lock") }
  Part.LOADING -> if (settings.loadAnywhere) tr("Wi-Fi and mobile data") else tr("Only over Wi-Fi")
  Part.UPDATES -> BuildConfig.VERSION_NAME
  Part.BACKUP -> tr("Move everything to another phone")
  Part.FORMATS -> tr("Video, sound and subtitles")
  Part.ABOUT -> tr("Developed by {0}", "Qdevaan")
}

private fun nameOf(look: Look) = when (look) {
  Look.DARK -> tr("Dark")
  Look.BLACK -> tr("Black")
  Look.LIGHT -> tr("Light")
  Look.PHONE -> tr("Auto")
}

private fun nameOf(shown: Shown) = when (shown) {
  Shown.ON -> tr("Always")
  Shown.FOREIGN -> tr("Foreign only")
  Shown.OFF -> tr("Never")
}

private fun nameOf(decoding: Decoding) = when (decoding) {
  Decoding.AUTO -> tr("Auto")
  Decoding.HARDWARE -> tr("Hardware")
  Decoding.SOFTWARE -> tr("Software")
}

@Composable
fun SettingsPage(onPart: (Part) -> Unit) {
  var asked by rememberSaveable { mutableStateOf("") }
  val settings = now()
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing())) {
    Field(asked, tr("Search the settings"), Modifier.padding(horizontal = Space.l).padding(bottom = Space.l), Glyphs.Search) { asked = it }
    if (asked.isNotBlank()) {
      val found = SettingsWords.find(asked)
      if (found.isEmpty()) Note(tr("No setting found."))
      Grouped { found.forEach { one -> Goes(one.title, one.part.title, one.part.icon, one.part.hue) { onPart(one.part) } } }
      return@Column
    }
    // What one likes to play with is here at once
    LookCard()
    val dark = colours.dark
    Grouped {
      listOf(
        null to listOf(Part.LIBRARY, Part.LANGUAGE),
        tr("While you watch") to listOf(Part.GESTURES, Part.SUBTITLES, Part.SOUND, Part.PICTURE, Part.WATCHING),
        tr("The app") to listOf(Part.LOADING, Part.UPDATES, Part.BACKUP, Part.FORMATS, Part.ABOUT),
      ).forEach { (name, parts) ->
        if (name != null) Heading(name)
        parts.forEach { part -> Goes(part.title, stateOf(part, settings, dark), part.icon, part.hue) { onPart(part) } }
      }
    }
  }
}

@Composable
fun SettingsPart(part: Part, onPlaces: () -> Unit, onKids: () -> Unit, onBack: () -> Unit) {
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing())) {
    PageTitle(part.title, onBack)
    if (part == Part.LOOK) return@Column LookCard()
    Grouped { when (part) {
      Part.LOOK -> {}
      Part.LANGUAGE -> AppLanguage()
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
      Part.LIBRARY -> LibrarySettings(onPlaces, onKids)
      Part.LOADING -> LoadingSettings()
      Part.UPDATES -> UpdateSettings()
      Part.BACKUP -> BackupSettings()
      Part.FORMATS -> Formats()
      Part.ABOUT -> AboutMira()
    } }
  }
}

@Composable
private fun now(): Settings {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  return settings
}

private fun change(how: (Settings) -> Settings) = App.app.settings.change(how)

private fun tell(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

/** Dark or light, and which colour: on one card, because one tries them out together. */
@Composable
private fun LookCard() {
  val settings = now()
  Column(Modifier.padding(horizontal = Space.l).padding(bottom = Space.m).fillMaxWidth().clip(Radius.control).background(colours.raised).padding(vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) {
    CompositionLocalProvider(LocalEdge provides Space.m) {
      OneOf(listOf(Look.DARK to tr("Dark"), Look.BLACK to tr("Black"), Look.LIGHT to tr("Light"), Look.PHONE to tr("Auto")), settings.look, ground = colours.high) { look -> change { it.copy(look = look) } }
      Text(tr("Accent colour"), Modifier.padding(start = Space.l, end = Space.l, top = Space.xs), style = Type.label.strong)
      Tints(settings.tint) { tint -> change { it.copy(tint = tint) } }
    }
  }
}

@Composable
private fun AppLanguage() {
  (listOf("" to tr("Same as phone")) + Tongue.ALL).forEach { (language, name) ->
    Choice(name, chosen = now().language == language) {
      change { it.copy(language = language) }
      App.app.speak()
    }
  }
}

@Composable
private fun LibrarySettings(onPlaces: () -> Unit, onKids: () -> Unit) {
  val context = LocalContext.current
  val settings = now()
  Goes(tr("Choose folders"), tr("Which ones show up, and where"), Glyphs.Folder, Hue.TEAL, onPlaces)
  Goes(tr("Kids mode"), tr("Only some folders, and a time limit"), Glyphs.Kids, Hue.ORANGE, onKids)
  LockPersonal(context, settings.lockPersonal)
  OnOff(tr("Posters"), tr("For films and shows. Looks up their names on TVmaze and Wikipedia"), settings.posters, Glyphs.Poster, Hue.VIOLET) { on -> change { it.copy(posters = on) } }
  OnOff(tr("Lock Mira"), tr("Asks for your fingerprint after a minute away"), settings.lock, Glyphs.Finger, Hue.RED) { on ->
    if (!on || mayLock(context)) {
      App.app.open.value = true
      change { it.copy(lock = on) }
    }
  }
  if (Build.VERSION.SDK_INT >= 30) {
    Goes(tr("Show all types of video files"), if (Library.mayReadAllFiles()) tr("Allowed") else tr("Android hides rare types and subtitle files until you allow “access to all files”"), Glyphs.Movie, Hue.BLUE) {
      runCatching { context.startActivity(allFilesPage(context.packageName)) }
    }
  }
}

/** Without a lock of its own, the phone has nothing to ask for. */
internal fun mayLock(context: Context): Boolean {
  val secure = context.getSystemService(KeyguardManager::class.java).isDeviceSecure
  if (!secure) tell(context, tr("Your phone needs a screen lock first, such as a PIN or a fingerprint"))
  return secure
}

@Composable
internal fun LockPersonal(context: Context, on: Boolean) = OnOff(tr("Lock “Personal”"), tr("Asks for your fingerprint before it shows those videos"), on, Glyphs.Lock) { now ->
  if (!now || mayLock(context)) {
    App.app.unlocked.value = true
    change { it.copy(lockPersonal = now) }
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
  if (writing) Question("OpenSubtitles.com", { writing = false }, tr("Close"), { writing = false }) { SubtitleKey { writing = false } }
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
  val context = LocalContext.current
  Heading(tr("Web pages"))
  Note(tr("If you sign in to a page under “Downloads”, only that page knows. It is remembered on this phone, and never in a backup."))
  Quiet(tr("Sign out of web pages"), Modifier.padding(start = Space.s)) {
    Browser.forget()
    tell(context, tr("Signed out of all pages"))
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
  Goes(tr("Save a backup"), tr("Positions, bookmarks, collections and settings, but not the videos"), Glyphs.Save, Hue.VIOLET) { save.launch("Mira backup.json") }
  Goes(tr("Restore a backup"), tr("Adds to what is already here"), Glyphs.Update, Hue.GREEN) { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
}

private fun nameOf(tint: Tint, dark: Boolean) = when (tint) {
  Tint.FILM -> tr("Film")
  Tint.PLAIN -> if (dark) tr("White") else tr("Black")
  Tint.PINK -> tr("Pink")
  Tint.RED -> tr("Red")
  Tint.ORANGE -> tr("Orange")
  Tint.YELLOW -> tr("Yellow")
  Tint.LIME -> tr("Lime")
  Tint.GREEN -> tr("Green")
  Tint.TEAL -> tr("Teal")
  Tint.BLUE -> tr("Blue")
  Tint.PURPLE -> tr("Purple")
  Tint.PHONE -> tr("Phone")
}

private fun near(one: Color, other: Color): Boolean = abs(one.red - other.red) + abs(one.green - other.green) + abs(one.blue - other.blue) < 0.12f

/** The colours one can have: that of the film first, then those that stay. Each has its name below. */
@Composable
private fun Tints(chosen: Tint, onChoose: (Tint) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Space.s)) {
  val phone = phoneTint(LocalContext.current)
  val dark = colours.dark
  // Where the phone's colour is nearly one of the others, two dots that look the same help nobody
  val others = Tint.entries.filter { it != Tint.PHONE && it != Tint.FILM }.map { paletteOf(Look.DARK, it, true).accent }
  val same = phone != null && others.any { near(it, phone.first) }
  val film by Film.shown.collectAsStateWithLifecycle()
  val tones = film?.let(Film::known) ?: Tones.OWN
  val all = Tint.entries.filter { it != Tint.PHONE || it == chosen || (phone != null && !same) }
  val each = (maxWidth / Size.door).toInt().coerceIn(1, all.size)
  Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    // Lines that are about equally long
    val lines = (all.size + each - 1) / each
    all.chunked((all.size + lines - 1) / lines).let { rows ->
      rows.forEach { row ->
        Row(Modifier.fillMaxWidth()) {
          row.forEach { tint -> Swatch(tint, nameOf(tint, dark), paletteOf(if (dark) Look.DARK else Look.LIGHT, tint, dark, phone, tones), tint == chosen, film.takeIf { tint == Tint.FILM }, Modifier.weight(1f)) { onChoose(tint) } }
          repeat(rows.first().size - row.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

@Composable
private fun Swatch(tint: Tint, name: String, palette: Palette, on: Boolean, film: Video?, modifier: Modifier, onChoose: () -> Unit) {
  val ring by animateFloatAsState(if (on) 1f else 0f, Motion.spring(), label = "ring")
  Column(modifier.clip(Radius.small).selectable(on, role = Role.RadioButton, onClick = onChoose).padding(vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    val edge = colours.text
    Box(Modifier.size(Size.touch).drawBehind { drawCircle(edge, size.minDimension / 2 - Size.ring.toPx() / 2, alpha = ring.coerceIn(0f, 1f), style = Stroke(Size.ring.toPx())) }, contentAlignment = Alignment.Center) {
      Box(Modifier.size(Size.knob + Space.l - Space.xs).clip(Radius.play).background(palette.accent), contentAlignment = Alignment.Center) {
        if (film != null) Thumb(film, Modifier.fillMaxSize()) else if (tint == Tint.FILM) Icon(Glyphs.Movie, null, Modifier.size(Size.icon), tint = palette.onAccent)
        if (on && film == null && tint != Tint.FILM) Icon(Glyphs.Check, null, Modifier.size(Size.icon), tint = palette.onAccent)
      }
    }
    Name(name, if (on) colours.text else colours.muted, style = Type.caption.atMost(1.2f))
  }
}
