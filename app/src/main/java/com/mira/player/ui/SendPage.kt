package com.mira.player.ui

import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Near
import com.mira.player.data.Qr
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.listed
import com.mira.player.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** While this page is open, whoever has the code can get the video. */
@Composable
internal fun SendPage(video: Video, onBack: () -> Unit) {
  val near = App.app.near
  val context = LocalContext.current
  val window = LocalActivity.current?.window
  var tries by remember { mutableIntStateOf(0) }
  // Null while it looks, and with nothing inside if there is no network
  val given by produceState<List<Near.Given>?>(null, video.address, tries) { value = withContext(Dispatchers.IO) { listOfNotNull(near.give(video)) } }
  DisposableEffect(window) {
    // The phone would fall asleep in the middle of it
    window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose {
      window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      near.end()
    }
  }
  fun otherwise() {
    val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, video.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
  }
  Rows(title = tr("Send to another phone"), onBack = onBack) {
    val now = given ?: return@Rows whole("bones") { RowBones(3) }
    val one = now.firstOrNull()
    if (one == null) {
      whole("none") {
        Middle {
          Instead(
            Glyphs.Error, tr("This phone isn't in a Wi-Fi."), detail = tr("Connect both phones to the same Wi-Fi. Or turn on the hotspot here, and let the other one join it."), action = tr("Try again"),
          ) { tries++ }
        }
      }
    } else {
      whole("code") {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.l), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.l)) {
          About(video, Modifier)
          Code(one.page)
          Text(tr("Point the other phone's camera at this code. Both have to be in the same Wi-Fi."), Modifier.widthIn(max = Size.reading), color = colours.muted, textAlign = TextAlign.Center)
          SelectionContainer { Text(held(one.page), style = Type.label.code) }
          val part by near.part.collectAsStateWithLifecycle()
          if (part > 0f) {
            Text(if (part >= 0.999f) tr("All of it is sent.") else tr("Sent {0}", held("${(part * 100).roundToInt()}%")), style = Type.label.strong)
            Progress(part)
          }
          Text(tr("Leave this page open until it is done. After that the address no longer works."), Modifier.widthIn(max = Size.reading), style = Type.label, color = colours.muted, textAlign = TextAlign.Center)
        }
      }
    }
    whole("others") { OnItsCard(Modifier.padding(top = Space.l)) { Goes(tr("Other ways to send"), tr("Quick Share, messengers and more"), Glyphs.Share) { otherwise() } } }
  }
}

/** Which video a page is about. */
@Composable
internal fun About(video: Video, modifier: Modifier = Modifier.padding(horizontal = Space.l).padding(bottom = Space.l)) =
  Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
    Still(video, Modifier.width(Size.thumb).aspectRatio(16f / 9f), corner = Corner.small)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
      Text(video.title, style = Type.body.strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text(listOfNotNull(brief(video.durationMs).takeIf { video.durationMs > 0 }, size(video.size).takeIf { video.size > 0 }, sharpness(video).ifEmpty { null }).listed(), style = Type.caption, color = colours.muted)
    }
  }

/** Dark on light, whatever the app looks like: some cameras can't read it the other way round. */
@Composable
internal fun Code(text: String, small: Boolean = false) {
  val code = remember(text) { Qr.of(text) }
  Canvas(Modifier.background(Over.text, Radius.control).padding(if (small) Space.l else Space.xl).size(if (small) Size.codeSmall else Size.code).semantics { contentDescription = tr("A code with the address {0}", text) }) {
    val one = size.width / code.size
    code.forEachIndexed { y, row ->
      row.forEachIndexed { x, dark ->
        // A hair wider, so that no light line shows between two of them
        if (dark) drawRect(Over.ground, Offset(x * one, y * one), Area(one + 0.5f, one + 0.5f))
      }
    }
  }
}
