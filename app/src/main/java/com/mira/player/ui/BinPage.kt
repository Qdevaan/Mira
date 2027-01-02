package com.mira.player.ui

import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Bin
import com.mira.player.data.Library
import com.mira.player.listed
import com.mira.player.tr
import com.mira.player.trn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What one threw away, for as long as the phone keeps it. Without a choice, the buttons are for all of it. */
@Composable
internal fun BinPage(onBack: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val known by App.app.library.videos.collectAsStateWithLifecycle()
  var all by remember { mutableStateOf<List<Bin.Thrown>?>(null) }
  var picked by remember { mutableStateOf(emptySet<String>()) }
  var again by remember { mutableIntStateOf(0) }
  // Other apps throw away as well, and then the list of videos changes too
  LaunchedEffect(known, again) { all = withContext(Dispatchers.IO) { runCatching { App.app.bin.all() }.getOrDefault(emptyList()) } }
  val inside = all.orEmpty()
  val some = inside.filter { it.video.address in picked }.ifEmpty { inside }.map { it.video }
  val now = System.currentTimeMillis()

  fun went() {
    picked = emptySet()
    again++
    App.app.library.refresh()
  }
  val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { went() }
  val own = Library.mayReadAllFiles()

  fun back() {
    if (Build.VERSION.SDK_INT < 30) return
    if (!own) return system.launch(IntentSenderRequest.Builder(MediaStore.createTrashRequest(context.contentResolver, some.map { it.uri }, false).intentSender).build())
    scope.launch {
      val back = withContext(Dispatchers.IO) { App.app.bin.move(some, into = false) }
      if (back.isNotEmpty()) Notices.say(trn(back.size, "Back in its folder", "{0} videos are back in their folders"), Glyphs.Folder)
      went()
    }
  }

  fun empty() {
    if (Build.VERSION.SDK_INT < 30) return
    if (!own) return system.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(context.contentResolver, some.map { it.uri }).intentSender).build())
    scope.launch {
      withContext(Dispatchers.IO) { App.app.bin.delete(some) }
      went()
    }
  }

  Box(Modifier.fillMaxSize()) {
    Rows(title = tr("Bin"), onBack = onBack) {
      when {
        all == null -> whole("bones") { RowBones(4) }
        inside.isEmpty() -> whole("nothing") { Middle { Instead(Glyphs.Delete, tr("The bin is empty."), detail = tr("Videos you delete stay here for 30 days."), action = tr("Go back"), onAction = onBack) } }
        else -> {
          whole("how") { Note(tr("Your phone deletes them for good when their time is up.")) }
          items(inside, { it.video.address }, contentType = { "row" }) { one ->
            val address = one.video.address
            PickRow(one.video, one.video.title, listOf(trn(one.days(now), "1 day left", "{0} days left"), size(one.video.size)).listed(), address in picked) { on -> picked = if (on) picked + address else picked - address }
          }
          whole("room") { Spacer(Modifier.height(Size.dock + Space.xl)) }
        }
      }
    }
    AnimatedVisibility(inside.isNotEmpty(), Modifier.align(Alignment.BottomCenter), enter = slideInVertically(Motion.settle()) { it } + fadeIn(tween(Motion.NORMAL)), exit = slideOutVertically(Motion.settle()) { it } + fadeOut(tween(Motion.QUICK))) {
      Row(Modifier.aboveTheEdge().padding(Space.l).widthIn(max = Size.dockWide).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        val whole = picked.isEmpty()
        Solid(if (whole) tr("Put all back") else tr("Put back"), Modifier.weight(1f).lifted(Radius.play), onClick = ::back)
        Hold(if (whole) tr("Empty the bin") else tr("Delete"), Modifier.weight(1f).lifted(Radius.play), ground = colours.sheet, onAsk = ::empty, onDone = ::empty)
      }
    }
  }
}
