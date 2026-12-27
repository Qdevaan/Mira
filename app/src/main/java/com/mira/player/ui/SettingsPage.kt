package com.mira.player.ui

import android.app.KeyguardManager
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.data.Backup
import com.mira.player.data.Decoding
import com.mira.player.data.Library
import com.mira.player.data.Look
import com.mira.player.data.Settings
import com.mira.player.data.Tint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One short page. What belongs to a video is set while watching it. */
@Composable
fun SettingsPage(onBack: () -> Unit, onPcs: () -> Unit, onPrivate: () -> Unit, onCleanUp: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsState()
  fun change(how: (Settings) -> Settings) = App.app.settings.change(how)
  val scope = rememberCoroutineScope()

  fun tell(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
  val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to ->
    if (to != null) scope.launch {
      val fine = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(App.app.backup().text().toByteArray()) } }.isSuccess }
      tell(if (fine) "The backup is saved" else "The backup can't be written there")
    }
  }
  val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from ->
    if (from != null) scope.launch {
      val old = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(from)!!.use { Backup.read(it.readBytes().decodeToString()) } }.getOrNull() }
      if (old != null) App.app.bringBack(old)
      tell(if (old != null) "Everything is back" else "This is no backup of Mira")
    }
  }

  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing())) {
    PageTitle("Settings", onBack)

    Heading("Look")
    OneOf(listOf(Look.DARK to "Dark", Look.BLACK to "Black", Look.LIGHT to "Light", Look.PHONE to "Like phone"), settings.look) { look -> change { it.copy(look = look) } }
    Tints(settings.tint) { tint -> change { it.copy(tint = tint) } }

    Heading("Your videos")
    Goes("Videos on your PC", "Over your Wi-Fi, without copying them", onClick = onPcs)
    Goes("Private videos", "Behind your fingerprint", onClick = onPrivate)
    Goes("Clean up", "Watched, twice on the phone, or very large", onClick = onCleanUp)
    OnOff("Posters", "For your films and shows. Looks up their names at TVmaze and Wikipedia", settings.posters) { on -> change { it.copy(posters = on) } }
    OnOff("Lock Mira", "Asks for your fingerprint when you were away for a minute", settings.lock) { on ->
      if (on && !context.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
        tell("Your phone needs a screen lock first, such as a PIN or a fingerprint")
      } else {
        App.app.open.value = true
        change { it.copy(lock = on) }
      }
    }

    Heading("Watching")
    OnOff("Play the next episode by itself", on = settings.playNext) { on -> change { it.copy(playNext = on) } }
    OnOff("Small window when you leave", "The video goes on over your other apps", settings.floatWhenLeaving) { on -> change { it.copy(floatWhenLeaving = on) } }
    OnOff("What did they say?", "Skipping back shows subtitles for the part you missed", settings.helpWhenSkippingBack) { on ->
      change { it.copy(helpWhenSkippingBack = on) }
    }
    OnOff("Skip intros without asking", "Where the video has chapters, or where you marked one", settings.skipIntros) { on -> change { it.copy(skipIntros = on) } }
    OnOff("Light beside the picture", "The colours of the video in its black bars. Uses a little more battery", settings.glow) { on -> change { it.copy(glow = on) } }
    Heading("A double tap skips")
    OneOf(listOf(5, 10, 15, 30).map { it to "$it s" }, settings.skipSeconds) { seconds -> change { it.copy(skipSeconds = seconds) } }

    Heading("Decoding")
    OneOf(listOf(Decoding.AUTO to "Auto", Decoding.HARDWARE to "Hardware", Decoding.SOFTWARE to "Software"), settings.decoding) { how ->
      change { it.copy(decoding = how) }
    }
    Note(
      when (settings.decoding) {
        Decoding.AUTO -> "The phone's video chip where it does well, software for everything else."
        Decoding.HARDWARE -> "The video chip for everything it accepts. Software only if it can't."
        Decoding.SOFTWARE -> "Never the video chip. For videos that look wrong otherwise. Uses more battery."
      },
    )

    Heading("Subtitles from OpenSubtitles.com")
    SubtitleLanguage()
    var writing by remember { mutableStateOf(false) }
    val built = BuildConfig.SUBTITLE_KEY.isNotEmpty()
    if (settings.subtitleKey.isEmpty() && !built) {
      Goes("Set it up", "Needs a free key from them, once") { writing = true }
    } else {
      Note("Ready. Find them while you watch, under “Subtitles and sound”, or along with a download.")
      if (settings.subtitleKey.isNotEmpty()) Goes("Use another key") { writing = true }
    }
    if (writing) Question("OpenSubtitles.com", { writing = false }, "Done", { writing = false }) { SubtitleKey { writing = false } }

    Heading("Connections for a download")
    OneOf(listOf(1, 4, 8, 16).map { it to "$it" }, settings.connections) { count -> change { it.copy(connections = count) } }
    Note("More are faster where a server is slow with each. Mira uses fewer if a server doesn't want that many.")

    if (Build.VERSION.SDK_INT >= 30) {
      Heading("Subtitle files")
      Goes(
        "Find them next to your videos",
        if (Library.mayReadAllFiles()) "Allowed" else "Android calls this “access to all files”",
      ) { runCatching { context.startActivity(allFilesPage(context.packageName)) } }
    }

    Heading("Backup")
    Goes("Save a backup", "Where you were in your videos, bookmarks, collections and settings. Not the videos") { save.launch("Mira backup.json") }
    Goes("Bring one back", "Adds to what is here") { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }

    Note(
      "Mira ${BuildConfig.VERSION_NAME}\nPlays with mpv and FFmpeg. Free software under the GNU GPL, version 3. Letters: Archivo. Icons: Material Symbols.",
      Modifier.padding(top = Space.xl),
    )
  }
}

private fun nameOf(tint: Tint, dark: Boolean) = when (tint) {
  Tint.PLAIN -> if (dark) "White" else "Black"
  Tint.YELLOW -> "Yellow"
  Tint.RED -> "Red"
  Tint.GREEN -> "Green"
  Tint.BLUE -> "Blue"
  Tint.PHONE -> "Your phone's"
}

/** The colour of the play button, of how far a video has gone, and of what is chosen. */
@Composable
private fun Tints(chosen: Tint, onChoose: (Tint) -> Unit) {
  val phone = phoneTint(LocalContext.current)
  val dark = colours.dark
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.s, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
    Tint.entries.filter { it != Tint.PHONE || phone != null }.forEach { tint ->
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
