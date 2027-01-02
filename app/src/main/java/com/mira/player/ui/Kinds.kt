package com.mira.player.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.FileKind
import com.mira.player.tr
import kotlinx.coroutines.launch

/*
 * How the kinds of files look and are called, and where they may go.
 */

internal fun iconOf(kind: FileKind, ending: String = ""): ImageVector = when (kind) {
  FileKind.VIDEO -> Glyphs.Movie
  FileKind.SOUND -> Glyphs.Music
  FileKind.PICTURE -> Glyphs.Poster
  FileKind.DOCUMENT -> if (ending.lowercase() == "pdf") Glyphs.Pdf else Glyphs.Text
  FileKind.ARCHIVE -> Glyphs.Archive
  FileKind.APP -> Glyphs.App
  FileKind.OTHER -> Glyphs.File
}

internal fun nameOf(kind: FileKind): String = when (kind) {
  FileKind.VIDEO -> tr("Videos")
  FileKind.SOUND -> tr("Music")
  FileKind.PICTURE -> tr("Pictures")
  FileKind.DOCUMENT -> tr("Documents")
  FileKind.ARCHIVE -> tr("Archives")
  FileKind.APP -> tr("Apps")
  FileKind.OTHER -> tr("Other files")
}

/** Lets one pick a folder, on the phone or on a memory card, and remembers that Mira may write there. */
@Composable
internal fun rememberFolder(onPick: (String) -> Unit): () -> Unit {
  val context = LocalContext.current
  val now by rememberUpdatedState(onPick)
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
    if (tree != null) {
      runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        .onSuccess { now(tree.toString()) }.onFailure { Toast.makeText(context, tr("Android doesn't let Mira write there"), Toast.LENGTH_LONG).show() }
    }
  }
  return { runCatching { pick.launch(null) } }
}
