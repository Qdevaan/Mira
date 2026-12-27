package com.mira.player.ui

import android.app.Activity
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.tr
import com.mira.player.trn
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Deletes videos for good, but never without asking. [onDone] is told whether they went. */
@Composable
fun rememberDelete(onDone: (Boolean) -> Unit): (List<Video>) -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var asking by remember { mutableStateOf<List<Video>?>(null) }
  // Since Android 11 the phone itself asks
  val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
    App.app.library.refresh()
    onDone(it.resultCode == Activity.RESULT_OK)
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
          if (left > 0) Toast.makeText(context, trn(left, "One video can’t be deleted. Android doesn’t let Mira change this folder.", "{0} videos can’t be deleted. Android doesn’t let Mira change this folder."), Toast.LENGTH_LONG).show()
          onDone(left == 0)
        }
      },
      if (one) tr("Keep it") else tr("Keep them"), final = true,
    ) { Quoted(if (one) tr("“{0}” is removed from the phone for good.", videos[0].title) else tr("They are removed from the phone for good.")) }
  }

  return { videos ->
    if (videos.isNotEmpty()) {
      if (Build.VERSION.SDK_INT >= 30 && videos.none { it.hidden || it.loose }) {
        val request = MediaStore.createDeleteRequest(context.contentResolver, videos.map { it.uri })
        system.launch(IntentSenderRequest.Builder(request.intentSender).build())
      } else {
        asking = videos
      }
    }
  }
}
