package com.mira.player.ui

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.mira.player.App
import com.mira.player.data.Links
import com.mira.player.data.Seen
import com.mira.player.data.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plays what is somewhere on the internet, or at home, by its address. */
@Composable
internal fun LinkPage(seen: Map<String, Seen>, onBack: () -> Unit, onPlay: (Video) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val recent by App.app.links.flow.collectAsState()
  var typed by rememberSaveable { mutableStateOf("") }
  var trouble by remember { mutableStateOf<String?>(null) }
  var checking by remember { mutableStateOf<Job?>(null) }
  var held by remember { mutableStateOf<Video?>(null) }
  val first = remember { FocusRequester() }
  // Somebody who comes back to a list wants to see it, and not the keyboard over it
  LaunchedEffect(Unit) { if (recent.isEmpty()) first.requestFocus() }

  fun change(text: String) {
    typed = text
    trouble = null
    checking?.cancel()
    checking = null
  }

  fun go() {
    val address = Links.find(typed)
    if (address == null) {
      trouble = "This isn't a link. It has to begin with something like https://"
      return
    }
    trouble = null
    checking = scope.launch {
      val found = withContext(Dispatchers.IO) { Links.check(address) }
      checking = null
      if (found == null) onPlay(App.app.link(address)) else trouble = found
    }
  }

  Rows {
    whole("title") { PageTitle("Play a link", onBack) }
    whole("field") {
      Column(Modifier.padding(horizontal = Space.l, vertical = Space.s), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Field(
          typed, "Address of a video", icon = Glyphs.Link, keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
          actions = KeyboardActions { go() }, inner = Modifier.focusRequester(first), onChange = ::change,
        )
        trouble?.let { Text(it, style = Type.label, color = colours.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
          Solid(if (checking != null) "Checking the link" else "Play", Modifier.weight(1f), Glyphs.Play, enabled = checking == null && typed.isNotBlank(), plays = true, onClick = ::go)
          Quiet("Paste") {
            // Only when asked: Android tells everyone when an app looks there
            val text = context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            change(Links.find(text) ?: text.trim())
            if (text.isBlank()) trouble = "Nothing was copied yet."
          }
        }
        Text(
          "For links to a video file or a stream, such as .mp4, .mkv or .m3u8. You can also share a link to Mira from your browser. Pages like YouTube's can't be played.",
          style = Type.label, color = colours.muted,
        )
      }
    }
    if (recent.isNotEmpty()) whole("recent") { Section("Recent links", recent.size) }
    items(recent, { it.address }) { link ->
      val video = link.video(seen[link.address]?.durationMs ?: 0)
      VideoRow(video, seen[video.key], onHold = { held = video }) { onPlay(App.app.link(link.address)) }
    }
  }
  held?.let { video -> Options(video, seen[video.key], { held = null }) { onPlay(App.app.link(video.address)) } }
}
