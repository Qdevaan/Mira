package com.mira.player.ui

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.Tongue
import com.mira.player.data.Backup
import com.mira.player.data.Decoding
import com.mira.player.data.FileKind
import com.mira.player.data.Library
import com.mira.player.data.Look
import com.mira.player.data.Settings
import com.mira.player.data.Shown
import com.mira.player.data.Tint
import com.mira.player.data.Video
import com.mira.player.data.Voices
import com.mira.player.loading.Downloads
import com.mira.player.loading.Saving
import com.mira.player.player.Sound
import com.mira.player.said
import com.mira.player.tr
import com.mira.player.trn
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext




/** The groups of settings, each on a page of its own. */
enum class Part(private val named: String, val icon: ImageVector) {
  LOOK(said("Appearance"), Glyphs.Palette),
  LANGUAGE(said("App language"), Glyphs.Globe),
  SUBTITLES(said("Subtitles"), Glyphs.Subtitles),
  SOUND(said("Sound"), Glyphs.Equalizer),
  PICTURE(said("Picture"), Glyphs.Hd),
  GESTURES(said("Gestures and buttons"), Glyphs.Swipe),
  WATCHING(said("Watching"), Glyphs.Movie),
  LIBRARY(said("Library and privacy"), Glyphs.Folder),
  LOADING(said("Downloads"), Glyphs.Download),
  UPDATES(said("Updates"), Glyphs.Update),
  BACKUP(said("Backup"), Glyphs.Backup),
  FORMATS(said("Supported formats"), Glyphs.Details),
  ABOUT(said("About Mira"), Glyphs.Info);

  val title: String get() = tr(named)
}

/** How it is set right now, so that one often needn't open the page at all. */
private fun stateOf(part: Part, settings: Settings): String = when (part) {
  Part.LOOK -> listOf(nameOf(settings.look), nameOf(settings.tint, settings.look != Look.LIGHT)).joinToString(", ")
  Part.LANGUAGE -> Tongue.ALL.first { it.first == Tongue.language }.second
  Part.SUBTITLES -> listOf(nameOf(settings.shown), "${(settings.subtitleLook.scale * 100).roundToInt()}%").joinToString(", ")
  Part.SOUND -> listOfNotNull(presetOf(settings), tr("Clearer voices").takeIf { settings.voices != Voices.OFF }).joinToString(", ")
  Part.PICTURE -> tr("Decoding") + ": " + nameOf(settings.decoding)
  Part.GESTURES -> tr("Double tap: {0} s", settings.skipSeconds)
  Part.WATCHING -> listOfNotNull(tr("Resume where I stopped").takeIf { settings.goOn }, times(settings.startSpeed)).joinToString(", ")
  Part.LIBRARY -> listOfNotNull(tr("Posters").takeIf { settings.posters }, tr("Lock Mira").takeIf { settings.lock }).joinToString(", ").ifEmpty { tr("Folders, posters and a lock") }
  Part.LOADING -> listOf(trn(settings.connections, "1 connection", "{0} connections"), if (settings.loadAnywhere) tr("Wi-Fi and mobile data") else tr("Only over Wi-Fi")).joinToString(", ")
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

/** Three cards: what one meets while watching, what there is, and the app itself. */
private val CARDS = listOf(
  listOf(Part.GESTURES, Part.SUBTITLES, Part.SOUND, Part.PICTURE, Part.WATCHING),
  listOf(Part.LIBRARY, Part.LOADING, Part.BACKUP),
  listOf(Part.LANGUAGE, Part.UPDATES, Part.FORMATS, Part.ABOUT),
)

@Composable
fun SettingsPage(onBack: () -> Unit, onPart: (Part) -> Unit) {
  var asked by rememberSaveable { mutableStateOf("") }
  val settings = now()
  Scrolls(tr("Settings"), onBack) {
    Field(asked, tr("Search the settings"), Modifier.padding(horizontal = Space.l).padding(bottom = Space.l), Glyphs.Search, high = Size.touch) { asked = it }
    if (asked.isNotBlank()) {
      val found = SettingsWords.find(asked)
      if (found.isEmpty()) Instead(Glyphs.Search, tr("No setting found."), detail = tr("Try another word for it."))
      Grouped { found.forEach { one -> Goes(one.title, one.part.title, one.part.icon) { onPart(one.part) } } }
      return@Scrolls
    }
    // What one likes to play with is here at once
    LookCard()
    Grouped {
      CARDS.forEachIndexed { n, parts ->
        if (n > 0) Apart()
        parts.forEach { part -> Goes(part.title, stateOf(part, settings), part.icon) { onPart(part) } }
      }
    }
  }
}

@Composable
fun SettingsPart(part: Part, onPlaces: () -> Unit, onKids: () -> Unit, onBack: () -> Unit) = Scrolls(part.title, onBack) {
  if (part == Part.LOOK) return@Scrolls LookCard()
  Grouped {
    when (part) {
      Part.LOOK -> Unit
      Part.LANGUAGE -> AppLanguage()
      Part.SUBTITLES -> {
        SubtitleSample()
        SubtitleLetters(onMove = null)
        Apart()
        SubtitleLanguages()
        OnlineSettings()
      }
      Part.SOUND -> {
        EqualizerSettings()
        Apart()
        SoundTaste()
        Apart()
        SoundLanguage()
      }
      Part.PICTURE -> {
        PictureColours()
        Apart()
        PictureTaste()
        Apart()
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
    }
  }
}

private fun change(how: (Settings) -> Settings) = App.app.settings.change(how)

private fun tell(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

/** Dark or light, and which colour: on one card, because one tries them out together. */
@Composable
private fun LookCard() {
  val settings = now()
  Column(
    Modifier.padding(horizontal = Space.l).padding(bottom = Space.l).fillMaxWidth().lies(Radius.control).padding(vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    OneOf(listOf(Look.DARK to tr("Dark"), Look.BLACK to tr("Black"), Look.LIGHT to tr("Light"), Look.PHONE to tr("Auto")), settings.look, onCard = true) { look -> change { it.copy(look = look) } }
    Tints(settings.tint) { tint -> change { it.copy(tint = tint) } }
    Text(
      if (settings.tint == Tint.FILM) tr("Takes its colour from the film you watched last") else tr("Accent colour") + ": " + nameOf(settings.tint, colours.dark),
      Modifier.padding(horizontal = Space.l), style = Type.caption, color = colours.muted,
    )
  }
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

/** As they lie next to each other in a rainbow. */
private val TINTS = listOf(Tint.FILM, Tint.PLAIN, Tint.YELLOW, Tint.ORANGE, Tint.RED, Tint.PINK, Tint.PURPLE, Tint.BLUE, Tint.TEAL, Tint.GREEN, Tint.LIME, Tint.PHONE)

/** The colours one can have: that of the film first, then those that stay. */
@Composable
private fun Tints(chosen: Tint, onChoose: (Tint) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Space.s)) {
  val phone = phoneTint(LocalContext.current)
  val dark = colours.dark
  val all = TINTS.filter { it != Tint.PHONE || phone != null || it == chosen }
  // Lines that are about equally long, each from one edge to the other
  val most = (maxWidth / Size.touch).toInt().coerceIn(1, all.size)
  val lines = (all.size + most - 1) / most
  val each = (all.size + lines - 1) / lines
  Column {
    all.chunked(each).forEach { some ->
      Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        some.forEach { tint ->
          val accent = accentOf(tint, dark, phone)
          Dot(nameOf(tint, dark), if (tint == Tint.FILM) Fade.wheel else SolidColor(if (dark || tint == Tint.PLAIN) accent.ink else accent.fill), tint == chosen) { onChoose(tint) }
        }
        repeat(each - some.size) { Spacer(Modifier.size(Size.touch)) }
      }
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
  Goes(tr("Choose folders"), tr("Which ones show up, and where"), Glyphs.Folder, onClick = onPlaces)
  if (Build.VERSION.SDK_INT >= 30) {
    Goes(tr("Hidden folders and rare types"), if (rememberSeesAll()) tr("Allowed") else tr("Android keeps them from Mira until you allow “access to all files”"), Glyphs.Drive) {
      runCatching { context.startActivity(allFilesPage(context.packageName)) }
    }
  }
  OnOff(tr("Posters"), tr("For films and shows. Looks up their names on TVmaze and Wikipedia"), settings.posters, Glyphs.Poster) { on -> change { it.copy(posters = on) } }
  Apart()
  OnOff(tr("Lock Mira"), tr("Asks for your fingerprint after a minute away"), settings.lock, Glyphs.Finger) { on ->
    if (!on || mayLock(context)) {
      App.app.open.value = true
      change { it.copy(lock = on) }
    }
  }
  LockPersonal(context, settings.lockPersonal)
  Goes(tr("Kids mode"), tr("Only some folders, and a time limit"), Glyphs.Kids, onClick = onKids)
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
    if (settings.subtitleKey.isNotEmpty()) Goes(tr("Use another key")) { writing = true }
    Note(tr("Ready. Find them while you watch, under “Subtitles and sound”, or along with a download."))
  }
  if (writing) Question("OpenSubtitles.com", { writing = false }, tr("Close"), { writing = false }) { SubtitleKey { writing = false } }
}

/** How high a picture may be. The last one is whatever there is. */
private val HEIGHTS = listOf(720 to "720p", 1080 to "1080p", 1440 to "1440p", 2160 to "4K")

@Composable
private fun LoadingSettings() {
  val context = LocalContext.current
  val settings = now()
  Among(tr("Usual quality"), HEIGHTS, HEIGHTS.firstOrNull { it.first >= settings.quality }?.first ?: 2160, tr("Mira suggests it first, and takes it for a whole list")) { high -> change { it.copy(quality = high) } }
  Among(tr("Connections per download"), listOf(1, 4, 8, 16).map { it to "$it" }, settings.connections, tr("More can be faster. Mira uses fewer where a server limits them")) { count -> change { it.copy(connections = count) } }
  Among(tr("Simultaneous downloads"), (1..Downloads.MOST_AT_ONCE).map { it to "$it" }, settings.downloads) { count ->
    change { it.copy(downloads = count) }
    App.app.downloads.start()
  }
  Pick(tr("Speed limit"), LIMITS.map { it to if (it == 0) tr("None") else "${size(it * 1024L)}/s" }, settings.speedLimit) { limit -> change { it.copy(speedLimit = limit) } }
  OnOff(tr("Allow mobile data"), tr("When off, downloads wait for Wi-Fi unless you allow one"), settings.loadAnywhere) { on ->
    change { it.copy(loadAnywhere = on) }
    App.app.downloads.start()
  }
  Heading(tr("Where they go"))
  Homes()
  Heading(tr("Web pages"))
  Does(tr("Sign out of web pages"), Glyphs.Globe) {
    Browser.forget()
    tell(context, tr("Signed out of all pages"))
  }
  Note(tr("If you sign in to a page under “Downloads”, only that page knows. It is remembered on this phone, and never in a backup."))
}

/** Into which folder each kind of file goes. A tap picks another one, and where one was picked, it can be taken back. */
@Composable
private fun Homes() {
  val context = LocalContext.current
  val settings = now()
  var asked by remember { mutableStateOf<FileKind?>(null) }
  var changing by remember { mutableStateOf<FileKind?>(null) }
  val pick = rememberFolder { folder -> asked?.let { kind -> change { it.copy(folders = it.folders + homeOf(kind).map { one -> one.name to folder }) } } }
  listOf(FileKind.VIDEO, FileKind.SOUND, FileKind.PICTURE, FileKind.OTHER).forEach { kind ->
    val own = settings.folders[kind.name]
    Goes(if (kind == FileKind.OTHER) tr("Documents and the rest") else nameOf(kind), Saving.nameOf(context, kind, own), iconOf(kind)) {
      asked = kind
      if (own != null) changing = kind else pick()
    }
  }
  changing?.let { kind ->
    Sheet(if (kind == FileKind.OTHER) tr("Documents and the rest") else nameOf(kind), { changing = null }) { leave ->
      Grouped {
        Does(tr("Choose another folder"), Glyphs.Folder) { leave { changing = null; pick() } }
        Does(tr("Back to {0}", Saving.nameOf(context, kind, null)), Glyphs.Replay) {
          leave {
            changing = null
            change { it.copy(folders = it.folders - homeOf(kind).map { one -> one.name }.toSet()) }
          }
        }
      }
    }
  }
}

/** Whatever Mira doesn't play goes to the same place. */
private fun homeOf(kind: FileKind): List<FileKind> = if (kind == FileKind.OTHER) listOf(FileKind.OTHER, FileKind.DOCUMENT, FileKind.ARCHIVE, FileKind.APP) else listOf(kind)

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
  Goes(tr("Save a backup"), tr("Positions, bookmarks, collections and settings, but not the videos"), Glyphs.Backup) { save.launch("Mira backup.json") }
  Goes(tr("Restore a backup"), tr("Adds to what is already here"), Glyphs.History) { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
}
