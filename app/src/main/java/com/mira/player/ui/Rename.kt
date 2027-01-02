package com.mira.player.ui

import android.app.Activity
import android.content.IntentSender
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.mira.player.App
import com.mira.player.data.Renaming
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Asks for another name. The ending stays as it is, because it says what kind of file this is. */
@Composable
internal fun RenameSheet(video: Video, onClose: () -> Unit) {
  val scope = rememberCoroutineScope()
  val before = video.name.substringBeforeLast('.')
  val ending = video.name.substringAfterLast('.', "")
  var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(before, TextRange(0, before.length))) }
  var wrong by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  val focus = remember { FocusRequester() }
  val nicer = remember(video) { Renaming.tidied(video.name) }

  var ask by remember { mutableStateOf<((IntentSender) -> Unit)?>(null) }
  fun rename() {
    if (busy) return
    busy = true
    scope.launch {
      when (val now = App.app.renaming.rename(video, text.text)) {
        Renaming.Outcome.Done -> onClose()
        is Renaming.Outcome.Ask -> ask?.invoke(now.question)
        Renaming.Outcome.Taken -> wrong = tr("There is a file with this name already.")
        Renaming.Outcome.Refused -> wrong = tr("Android doesn't let Mira change this file.")
      }
      busy = false
    }
  }
  val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) rename() }
  LaunchedEffect(Unit) {
    ask = { question -> system.launch(IntentSenderRequest.Builder(question).build()) }
    // The keyboard comes once the sheet stands
    delay(Motion.SLOW.toLong())
    runCatching { focus.requestFocus() }
  }

  Sheet(tr("Rename"), onClose, foot = { Solid(tr("Rename"), Modifier.fillMaxWidth(), enabled = text.text.isNotBlank() && !busy, onClick = ::rename) }) {
    Row(
      Modifier.fillMaxWidth().padding(horizontal = Space.l).heightIn(min = Size.square).background(colours.high, Radius.play).padding(horizontal = Space.l + Space.xs, vertical = Space.s),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
      BasicTextField(
        text,
        {
          text = it
          wrong = null
        },
        Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = tr("Name") }, textStyle = Type.body.copy(color = colours.text), cursorBrush = SolidColor(colours.accent), maxLines = 3,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { rename() }),
      )
      if (ending.isNotEmpty()) Text(held(".$ending"), color = colours.muted)
    }
    wrong?.let { Text(it, Modifier.padding(horizontal = Space.l + Space.xs).padding(top = Space.s).semantics { liveRegion = LiveRegionMode.Polite }, color = colours.error, style = Type.label) }
    if (nicer != null && nicer != text.text) Does(tr("Use “{0}”", nicer), Glyphs.Edit) {
      text = TextFieldValue(nicer, TextRange(nicer.length))
      wrong = null
    }
  }
}
