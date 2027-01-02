package com.mira.player.ui

import android.app.Activity
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Bin
import com.mira.player.data.Library
import com.mira.player.data.Video
import com.mira.player.tr
import com.mira.player.trn
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Throws videos away. Where the phone has a bin they go there, and one tap brings them back. What goes [forGood], and what can't go there, never
 * goes without a question. [onDone] is told whether they went.
 */
@Composable
fun rememberDelete(forGood: Boolean = false, onDone: (Boolean) -> Unit): (List<Video>) -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var asking by remember { mutableStateOf<List<Video>?>(null) }
  var going by remember { mutableStateOf(emptyList<Video>()) }
  val bin = Bin.THERE && !forGood

  // Android's own question
  val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
    val gone = it.resultCode == Activity.RESULT_OK
    if (gone) {
      stopIfPlaying(going)
      if (bin) Notices.say(inBin(going.size), Glyphs.Delete)
    }
    App.app.library.refresh()
    onDone(gone)
  }

  asking?.let { videos ->
    val one = videos.size == 1
    Question(
      trn(videos.size, "Delete this video?", "Delete {0} videos?"),
      {
        asking = null
        onDone(false)
      },
      tr("Delete"),
      {
        asking = null
        scope.launch {
          stopIfPlaying(videos)
          val left = withContext(Dispatchers.IO) {
            videos.count { video ->
              runCatching { if (video.hidden) App.app.vault.delete(video) else if (video.loose) File(video.path!!).delete() else context.contentResolver.delete(video.uri, null, null) > 0 }.getOrDefault(false).not()
            }
          }
          // Android only notices by itself what is deleted through it
          val loose = videos.filter { it.loose }.mapNotNull { it.path }
          if (loose.isNotEmpty()) MediaScannerConnection.scanFile(context, loose.toTypedArray(), null) { _, _ -> App.app.library.refresh() }
          App.app.library.refresh()
          App.app.vault.refresh()
          if (left > 0) Notices.wrong(trn(left, "One video can’t be deleted. Android doesn’t let Mira change this folder.", "{0} videos can’t be deleted. Android doesn’t let Mira change this folder."))
          onDone(left == 0)
        }
      },
      if (one) tr("Keep it") else tr("Keep them"), final = true,
    ) { Quoted(if (one) tr("“{0}” is removed from the phone for good.", videos[0].title) else tr("They are removed from the phone for good.")) }
  }

  fun ask(videos: List<Video>) {
    if (Build.VERSION.SDK_INT < 30) return
    going = videos
    val addresses = videos.map { it.uri }
    val request = if (bin) MediaStore.createTrashRequest(context.contentResolver, addresses, true) else MediaStore.createDeleteRequest(context.contentResolver, addresses)
    system.launch(IntentSenderRequest.Builder(request.intentSender).build())
  }

  return { videos ->
    when {
      videos.isEmpty() -> Unit
      Build.VERSION.SDK_INT < 30 || videos.any { it.hidden || it.loose } -> asking = videos
      // Nothing is lost by it, so there is nothing to ask
      bin && Library.mayReadAllFiles() -> scope.launch {
        stopIfPlaying(videos)
        val gone = withContext(Dispatchers.IO) { App.app.bin.move(videos, into = true) }
        App.app.library.refresh()
        if (gone.isNotEmpty()) Notices.say(inBin(gone.size), Glyphs.Delete, tr("Undo")) { App.app.bin.giveBack(gone) }
        val left = videos - gone.toSet()
        if (left.isEmpty()) onDone(true) else ask(left)
      }
      else -> ask(videos)
    }
  }
}

internal fun inBin(count: Int): String = trn(count, "In the bin for 30 days", "{0} videos are in the bin for 30 days")

/** A file that goes can't go on playing. */
private fun stopIfPlaying(videos: List<Video>) {
  val player = App.app.running.value ?: return
  if (videos.any { it.address == player.video.value?.address }) player.stop()
}
