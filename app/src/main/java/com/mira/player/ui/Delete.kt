package com.mira.player.ui

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    AlertDialog(
      { asking = null },
      confirmButton = {
        TextButton({
          asking = null
          scope.launch {
            withContext(Dispatchers.IO) {
              videos.forEach { video ->
                runCatching { if (video.hidden) video.path?.let { File(it).delete() } else context.contentResolver.delete(video.uri, null, null) }
              }
            }
            App.app.library.refresh()
            App.app.vault.refresh()
            onDone(true)
          }
        }) { Text("Delete") }
      },
      dismissButton = {
        TextButton({
          asking = null
          onDone(false)
        }) { Text(if (videos.size == 1) "Keep it" else "Keep them") }
      },
      title = { Text(if (videos.size == 1) "Delete this video?" else "Delete ${videos.size} videos?") },
      text = { Text(if (videos.size == 1) "“${videos[0].title}” is removed from the phone for good." else "They are removed from the phone for good.") },
    )
  }

  return { videos ->
    if (videos.isNotEmpty()) {
      if (Build.VERSION.SDK_INT >= 30 && videos.none { it.hidden }) {
        val request = MediaStore.createDeleteRequest(context.contentResolver, videos.map { it.uri })
        system.launch(IntentSenderRequest.Builder(request.intentSender).build())
      } else {
        asking = videos
      }
    }
  }
}
