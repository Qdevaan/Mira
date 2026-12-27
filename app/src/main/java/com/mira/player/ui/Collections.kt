package com.mira.player.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.data.turned
import com.mira.player.player.OnOff

/** Which collections a video is in, and the way to make a new one. */
@Composable
fun CollectionsOf(video: Video, onClose: () -> Unit) {
  val all by App.app.collections.flow.collectAsState()
  var name by remember { mutableStateOf("") }

  fun finish() {
    val new = name.trim()
    if (new.isNotEmpty() && video.key !in all[new].orEmpty()) App.app.collections.change { it.turned(new, video.key) }
    onClose()
  }

  AlertDialog(
    onClose,
    confirmButton = { TextButton(::finish) { Text(if (name.isBlank()) "Done" else "Add") } },
    title = { Text("Collections") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        all.forEach { (title, inside) -> OnOff(title, on = video.key in inside) { App.app.collections.change { it.turned(title, video.key) } } }
        OutlinedTextField(
          name, { name = it.take(60) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("New collection") }, singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions { finish() },
        )
      }
    },
  )
}
