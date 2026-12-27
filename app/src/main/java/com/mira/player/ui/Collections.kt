package com.mira.player.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.data.turned
import com.mira.player.tr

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

  Question(tr("Collections"), onClose, if (name.isBlank()) tr("Done") else tr("Add"), ::finish) {
    if (all.isEmpty()) Text(tr("Group videos that belong together. This is your first collection."))
    Column { all.forEach { (title, inside) -> OnOff(title, on = video.key in inside) { App.app.collections.change { it.turned(title, video.key) } } } }
    Field(
      name, tr("New collection"), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
      actions = KeyboardActions { finish() },
    ) { name = it.take(60) }
  }
}
