package com.mira.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.FoundPc
import com.mira.player.data.Listing
import com.mira.player.data.Pc
import com.mira.player.data.Pcs
import com.mira.player.data.Secret
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.player.Goes
import com.mira.player.player.Heading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** The PCs one is signed in to, and the others in the same network. */
@Composable
fun PcsPage(padding: PaddingValues, onBack: () -> Unit, onOpen: (Pc) -> Unit) {
  val own by App.app.pcs.all.flow.collectAsState()
  var again by remember { mutableIntStateOf(0) }
  val found by produceState<List<FoundPc>?>(null, again) {
    value = null
    value = withContext(Dispatchers.IO) { runCatching { App.app.pcs.find() }.getOrDefault(emptyList()) }
  }
  var adding by remember { mutableStateOf<FoundPc?>(null) }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
    item("title") { PageTitle("Videos on your PC", onBack) }
    items(own, { it.id }) { pc -> Goes(pc.name, "Signed in", Icons.Rounded.Computer) { onOpen(pc) } }
    item("near") { Heading("On your Wi-Fi") }
    val all = found
    if (all == null) {
      item("looking") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp)) }
    } else {
      items(all.filter { there -> own.none { it.host == there.host } }, { "near " + it.host }) { pc ->
        Goes(pc.name, if (pc.name == pc.host) "" else pc.host, Icons.Rounded.Computer) { adding = pc }
      }
      item("again") { Goes("Look again", if (all.isEmpty()) "No PC was found that shares a folder" else "") { again++ } }
    }
    item("other") { Goes("Type the address", "If your PC doesn't show up") { adding = FoundPc("", "") } }
    item("how") {
      Text(
        "To share a folder, right-click it on the PC and choose Properties, Sharing, Share. Sign in here with the password of your Windows account, not the PIN.",
        Modifier.padding(horizontal = 12.dp, vertical = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
  adding?.let { SignIn(it, { adding = null }) { pc -> adding = null; onOpen(pc) } }
}

@Composable
private fun SignIn(there: FoundPc, onClose: () -> Unit, onDone: (Pc) -> Unit) {
  var host by remember { mutableStateOf(there.host) }
  var user by remember { mutableStateOf("") }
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
          Pc(UUID.randomUUID().toString(), there.name.ifEmpty { at }, at, user.trim(), Secret.close(password)).also { App.app.pcs.list(it, "") }
        }
      }
      busy = false
      result.onSuccess { pc ->
        App.app.pcs.all.change { it + pc }
        onDone(pc)
      }.onFailure { trouble = Pcs.why(it) }
    }
  }

  AlertDialog(
    { if (!busy) onClose() },
    confirmButton = { Button(::signIn, enabled = !busy && host.isNotBlank()) { Text(if (busy) "Signing in" else "Sign in") } },
    dismissButton = { TextButton(onClose, enabled = !busy) { Text("Not now") } },
    title = { Text(there.name.ifEmpty { "Your PC" }) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (there.host.isEmpty()) OutlinedTextField(host, { host = it }, label = { Text("Address, such as 192.168.1.5") }, singleLine = true)
        OutlinedTextField(user, { user = it }, label = { Text("User name on the PC") }, singleLine = true, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
        OutlinedTextField(
          password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        )
        trouble?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
      }
    },
  )
}

private class Look(val listing: Listing?, val trouble: String? = null)

/** A folder on the PC. [path] is empty for all that it shares. */
@Composable
fun PcPage(pc: Pc, path: String, seen: Map<String, Seen>, onBack: () -> Unit, onFolder: (String) -> Unit, onGone: () -> Unit, onHold: (Video) -> Unit, onPlay: (Video, List<Video>) -> Unit) {
  var again by remember { mutableIntStateOf(0) }
  val look by produceState(Look(App.app.pcs.lastSeen(pc, path)), pc.id, path, again) {
    if (value.trouble != null) value = Look(null)
    value = withContext(Dispatchers.IO) { runCatching { Look(App.app.pcs.list(pc, path)) }.getOrElse { Look(null, Pcs.why(it)) } }
  }
  var asking by remember { mutableStateOf(false) }
  val listing = look.listing
  LazyVerticalGrid(
    GridCells.Adaptive(164.dp), Modifier.fillMaxSize(), contentPadding = spacing(),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    whole("title") {
      PageTitle(path.substringAfterLast('/').ifEmpty { pc.name }, onBack) {
        if (path.isEmpty()) IconButton({ asking = true }) { Icon(Icons.Rounded.Delete, "Forget this PC") }
      }
    }
    val trouble = look.trouble
    if (trouble != null) {
      whole("trouble") {
        Column(Modifier.fillMaxWidth().padding(vertical = 90.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Icon(Icons.Rounded.Computer, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
          Text(trouble, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
          Button({ again++ }) { Text("Try again") }
        }
      }
    } else if (listing == null) {
      whole("looking") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 24.dp)) }
    } else {
      if (listing.folders.isEmpty() && listing.videos.isEmpty()) whole("nothing") { Nothing(if (path.isEmpty()) "This PC shares no folders with you." else "There are no videos in this folder.") }
      items(listing.folders, { "folder $it" }, span = { GridItemSpan(minOf(2, maxLineSpan)) }) { name ->
        PlaceRow(Icons.Rounded.Folder, name) { onFolder(if (path.isEmpty()) name else "$path/$name") }
      }
      items(listing.videos, { it.address }) { video -> VideoCard(video, seen[video.key], onHold = { onHold(video) }) { onPlay(video, listing.videos) } }
    }
  }
  if (asking) {
    AlertDialog(
      { asking = false },
      confirmButton = {
        TextButton({
          asking = false
          App.app.pcs.forget(pc)
          onGone()
        }) { Text("Forget it") }
      },
      dismissButton = { TextButton({ asking = false }) { Text("Keep it") } },
      title = { Text("Forget “${pc.name}”?") },
      text = { Text("Mira forgets the password. Nothing on the PC changes.") },
    )
  }
}

@Composable
fun PlaceRow(icon: ImageVector, name: String, onOpen: () -> Unit) {
  Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen).padding(vertical = 14.dp, horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
