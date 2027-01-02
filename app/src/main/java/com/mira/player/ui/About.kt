package com.mira.player.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mira.player.BuildConfig
import com.mira.player.tr

private const val MAKER = "https://github.com/Qdevaan"
private const val PROJECT = "https://github.com/Qdevaan/Mira"

private fun open(context: Context, page: String) {
  runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) }
}

/** Who made it, what it is made of, and what it may do. The same stands in PRIVACY.md. */
@Composable
internal fun AboutMira() {
  val context = LocalContext.current
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
    // As on the phone's first page
    Box(Modifier.size(Size.tile).background(Over.ground, Radius.art).rim(Over.rim, Over.rim, Corner.art), contentAlignment = Alignment.Center) { Icon(Glyphs.Play, null, Modifier.size(Size.iconLarge), tint = Over.text) }
    Column {
      Text("Mira", style = Type.title)
      Text(tr("Version {0}", BuildConfig.VERSION_NAME), style = Type.label, color = colours.muted)
    }
  }
  Goes(tr("Developed by {0}", "Qdevaan"), "github.com/Qdevaan", Glyphs.Heart) { open(context, MAKER) }
  Goes(tr("Source code"), tr("Open for everybody to read, change and build"), Glyphs.Code) { open(context, PROJECT) }
  Goes(tr("Licence"), "GNU GPL 3.0", Glyphs.Shield) { open(context, "$PROJECT/blob/main/LICENSE") }

  Heading(tr("What leaves your phone"))
  Fact(tr("No ads, no tracking, no account"), tr("Mira has no server of its own and counts nothing."))
  Fact("github.com", tr("Asked for new versions. You can turn that off under “Updates”."))
  Fact("tvmaze.com, wikipedia.org", tr("Get the names of films and shows, only if you turn posters on. Never the names of personal or private videos."))
  Fact("opensubtitles.com", tr("Gets the title and a checksum of a video, only when you look for subtitles there."))
  Fact("huggingface.co", tr("Gives your phone what it needs to understand speech, once, when you first want subtitles written. The sound stays on your phone."))
  Fact(tr("Phones you send a video to"), tr("Get only that video, straight over your Wi-Fi, while the page with the code is open."))
  Fact(tr("Links and PCs you enter"), tr("Contacted only to play or download what you asked for."))
  Fact(tr("Pages you open under “Downloads”"), tr("Are the page itself, as in any browser. What you type there goes to the page and nobody else."))

  Heading(tr("What Mira may do"))
  Fact(tr("See your videos"), tr("To list and play them."))
  Fact(tr("See all files"), tr("Off until you allow it. For rare types, subtitle files and private videos."))
  Fact(tr("Install apps"), tr("Only for new versions of Mira itself. Android asks you first."))
  Fact(tr("Notifications"), tr("To show how far downloads are, and what is playing with the screen off."))

  Heading(tr("Made with"))
  listOf(
    Triple("mpv, FFmpeg", "GPL 2.0+, LGPL 2.1+", "https://mpv.io"),
    Triple("mpv-android-lib", "MIT", "https://github.com/abdallahmehiz/mpv-android"),
    Triple("mpvKt", "Apache 2.0", "https://github.com/abdallahmehiz/mpvKt"),
    Triple("Anime4K", "MIT", "https://github.com/bloc97/Anime4K"),
    Triple("whisper.cpp, Whisper", "MIT", "https://github.com/ggml-org/whisper.cpp"),
    Triple("Jetpack Compose", "Apache 2.0", "https://developer.android.com/compose"),
    Triple("Media3", "Apache 2.0", "https://github.com/androidx/media"),
    Triple("smbj", "Apache 2.0", "https://github.com/hierynomus/smbj"),
    Triple("Hugeicons", "MIT", "https://github.com/hugeicons/hugeicons"),
    Triple("Inter", "SIL Open Font License", "https://github.com/rsms/inter"),
    Triple(tr("Letters of the posters"), "SIL Open Font License", "$PROJECT/blob/main/app/src/main/assets/licences/Fonts-OFL.txt"),
    Triple(tr("Picture on the first page"), "Greg Rakozy, Unsplash", "https://unsplash.com/photos/oMpAz-DN-9I"),
  ).forEach { (name, licence, page) -> Goes(name, licence) { open(context, page) } }
}

@Composable
private fun Fact(name: String, text: String) {
  Column(Modifier.onCard().fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m)) {
    Text(name, style = Type.body.strong)
    Text(text, style = Type.label.even, color = colours.muted)
  }
}
