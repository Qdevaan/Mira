package com.mira.player.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Vault
import com.mira.player.data.Video
import com.mira.player.tr


/** Gives videos to another app, such as a messenger. */
internal fun share(context: Context, videos: List<Video>) {
  if (videos.isEmpty()) return
  val intent = if (videos.size == 1) {
    Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, videos[0].uri)
  } else {
    Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(videos.map { it.uri }))
  }
  // So that the other app may read them, also while one still chooses it
  intent.clipData = android.content.ClipData.newRawUri(null, videos[0].uri).apply { videos.drop(1).forEach { addItem(android.content.ClipData.Item(it.uri)) } }
  runCatching { context.startActivity(Intent.createChooser(intent.setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }
}

/** Puts videos behind the fingerprint. Asks Android for the access it needs, if that is missing. */
@Composable
internal fun rememberHide(onDone: () -> Unit): (List<Video>) -> Unit {
  val context = LocalContext.current
  var needsLeave by remember { mutableStateOf(false) }
  if (needsLeave) {
    Question(tr("Android has to allow this"), { needsLeave = false }, tr("Allow it"), {
      needsLeave = false
      runCatching { context.startActivity(if (Build.VERSION.SDK_INT >= 30) allFilesPage(context.packageName) else appPage(context.packageName)) }
    }, tr("Not now")) { Text(tr("To put videos out of sight, Mira needs access to your files. Come back here afterwards and try again.")) }
  }
  return { videos ->
    if (!Vault.mayMove(context)) needsLeave = true else {
      App.app.vault.hide(videos)
      onDone()
    }
  }
}

/** What one can do with all [videos] one has chosen. */
@Composable
internal fun actsOf(videos: List<Video>, onDone: () -> Unit): List<Act> {
  val context = LocalContext.current
  val hearts by App.app.hearts.flow.collectAsStateWithLifecycle()
  var gathering by remember { mutableStateOf(false) }
  val delete = rememberDelete { gone -> if (gone) onDone() }
  val hide = rememberHide(onDone)
  if (gathering) CollectionsOf(videos) {
    gathering = false
    onDone()
  }
  fun some(act: () -> Unit): () -> Unit = { if (videos.isNotEmpty()) act() }
  return listOf(
    Act(tr("Share"), Glyphs.Share, does = some { share(context, videos) }),
    Act(tr("Favourite"), Glyphs.Heart, does = some {
      // All of them are, and only if all of them were already, none is any more
      val keys = videos.map { it.key }
      App.app.hearts.change { now -> if (hearts.containsAll(keys)) now - keys.toSet() else (keys + now).distinct() }
      onDone()
    }),
    Act(tr("Collection"), Glyphs.Collection, does = some { gathering = true }),
    Act(tr("Private"), Glyphs.Finger, does = some { hide(videos) }),
    Act(tr("Delete"), Glyphs.Delete, deletes = true, does = some { delete(videos) }),
  )
}
