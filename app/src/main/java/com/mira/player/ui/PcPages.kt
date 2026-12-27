package com.mira.player.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.mira.player.App
import com.mira.player.data.FoundPc
import com.mira.player.data.Listing
import com.mira.player.data.Pc
import com.mira.player.data.Pcs
import com.mira.player.data.Secret
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.tr
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The PCs one is signed in to, and the others in the same network. */
@Composable
fun PcsPage(onBack: () -> Unit, onOpen: (Pc) -> Unit) {
  val own by App.app.pcs.all.flow.collectAsState()
  var again by remember { mutableIntStateOf(0) }
  val found by produceState<List<FoundPc>?>(null, again) {
    value = null
    value = withContext(Dispatchers.IO) { runCatching { App.app.pcs.find() }.getOrDefault(emptyList()) }
  }
  var adding by remember { mutableStateOf<FoundPc?>(null) }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = spacing()) {
    item("title") { PageTitle(tr("Videos on your PC"), onBack) }
    items(own, { it.id }) { pc -> Goes(pc.name, tr("Signed in"), Glyphs.Computer) { onOpen(pc) } }
    item("near") { Heading(tr("On your Wi-Fi")) }
    val all = found
    if (all == null) {
      item("looking") { RowBones(2, picture = false) }
    } else {
      items(all.filter { there -> own.none { it.host == there.host } }, { "near " + it.host }) { pc ->
        Goes(pc.name, if (pc.name == pc.host) "" else pc.host, Glyphs.Computer) { adding = pc }
      }
      item("again") { Goes(tr("Search again"), if (all.isEmpty()) tr("No PC was found that shares a folder") else "", Glyphs.Search) { again++ } }
    }
    item("other") { Goes(tr("Enter the address"), tr("If your PC doesn't show up"), Glyphs.Add) { adding = FoundPc("", "") } }
    item("how") {
      Note(
        tr("To share a folder, right-click it on the PC and choose Properties, Sharing, Share. Sign in here with the password of your Windows account, not the PIN."),
        Modifier.padding(top = Space.l),
      )
    }
  }
  adding?.let { SignIn(it, null, { adding = null }) { pc -> adding = null; onOpen(pc) } }
}

/** [old] is one that is signed in to already, but whose password no longer fits. */
@Composable
private fun SignIn(there: FoundPc, old: Pc?, onClose: () -> Unit, onDone: (Pc) -> Unit) {
  var host by remember { mutableStateOf(there.host) }
  var user by remember { mutableStateOf(old?.user.orEmpty()) }
  var password by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  var trouble by remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()

  fun signIn() {
    busy = true
    trouble = null
    scope.launch {
      val at = host.trim().removePrefix("\\\\").removePrefix("smb://").trimEnd('/', '\\')
      val result = withContext(Dispatchers.IO) {
        runCatching {
          Pc(old?.id ?: UUID.randomUUID().toString(), there.name.ifEmpty { at }, at, user.trim(), Secret.close(password)).also { App.app.pcs.list(it, "") }
        }
      }
      busy = false
      result.onSuccess { pc ->
        App.app.pcs.all.change { all -> all.filter { it.id != pc.id } + pc }
        onDone(pc)
      }.onFailure { trouble = Pcs.why(it) }
    }
  }

  Question(there.name.ifEmpty { tr("Your PC") }, onClose, if (busy) tr("Signing in") else tr("Sign in"), ::signIn, tr("Not now"), busy, host.isNotBlank()) {
    if (there.host.isEmpty()) Field(host, tr("Address, such as 192.168.1.5"), label = true) { host = it }
    Field(user, tr("User name on the PC"), label = true, keyboard = KeyboardOptions(autoCorrectEnabled = false)) { user = it }
    Field(password, tr("Password"), label = true, secret = true, keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)) { password = it }
    trouble?.let { Text(it, color = colours.error, style = Type.label) }
  }
}

private class Look(val listing: Listing?, val trouble: String? = null)

/** A folder on the PC. [path] is empty for all that it shares. */
@Composable
fun PcPage(pc: Pc, path: String, seen: Map<String, Seen>, onBack: () -> Unit, onFolder: (String) -> Unit, onGone: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  var again by remember { mutableIntStateOf(0) }
  val look by produceState(Look(App.app.pcs.lastSeen(pc, path)), pc, path, again) {
    if (value.trouble != null) value = Look(null)
    value = withContext(Dispatchers.IO) { runCatching { Look(App.app.pcs.list(pc, path)) }.getOrElse { Look(null, Pcs.why(it)) } }
  }
  var asking by remember { mutableStateOf(false) }
  var signing by remember { mutableStateOf(false) }
  val listing = look.listing
  Rows {
    whole("title") {
      PageTitle(path.substringAfterLast('/').ifEmpty { pc.name }, onBack) {
        if (path.isEmpty()) Tap(Glyphs.Delete, tr("Forget this PC")) { asking = true }
      }
    }
    val trouble = look.trouble
    if (trouble != null) {
      val password = trouble == Pcs.PASSWORD
      whole("trouble") { Middle { Instead(if (password) Glyphs.Lock else Glyphs.Computer, trouble, action = if (password) tr("Sign in again") else tr("Try again")) { if (password) signing = true else again++ } } }
    } else if (listing == null) {
      whole("looking") { RowBones(5, picture = path.isNotEmpty()) }
    } else {
      if (listing.folders.isEmpty() && listing.videos.isEmpty()) {
        whole("nothing") {
          Middle { Instead(Glyphs.Folder, if (path.isEmpty()) tr("This PC shares no folders with you.") else tr("There are no videos in this folder."), action = tr("Search again")) { again++ } }
        }
      }
      items(listing.folders, { "folder $it" }) { name -> PlaceRow(name) { onFolder(if (path.isEmpty()) name else "$path/$name") } }
      items(listing.videos, { it.address }) { video -> VideoRow(video, seen[video.key], onHold = { onHold(video) }) { onPlay(video, listing.videos) } }
    }
  }
  if (signing) SignIn(FoundPc(pc.host, pc.name), pc, { signing = false }) { signing = false }
  if (asking) {
    Question(tr("Forget “{0}”?", pc.name), { asking = false }, tr("Forget"), {
      asking = false
      App.app.pcs.forget(pc)
      onGone()
    }, tr("Keep it")) { Text(tr("Mira forgets the password. Nothing on the PC changes.")) }
  }
}
