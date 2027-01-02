package com.mira.player.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.tr

/** Which collections some videos are in, and the way to make a new one. */
@Composable
fun CollectionsOf(videos: List<Video>, onClose: () -> Unit) {
  val keys = videos.map { it.key }
  val all by App.app.collections.flow.collectAsStateWithLifecycle()
  var name by remember { mutableStateOf("") }

  fun finish() {
    val new = name.trim()
    if (new.isNotEmpty()) App.app.collections.change { it + (new to (it[new].orEmpty() + keys).distinct()) }
    onClose()
  }

  Question(tr("Collections"), onClose, if (name.isBlank()) tr("Done") else tr("Add"), ::finish) {
    if (all.isEmpty()) Text(tr("Group videos that belong together. This is your first collection."), Modifier.padding(bottom = Space.m))
    all.forEach { (title, inside) ->
      OnOff(title, on = inside.containsAll(keys)) { on ->
        App.app.collections.change { now -> (now + (title to if (on) (now[title].orEmpty() + keys).distinct() else now[title].orEmpty() - keys.toSet())).filterValues { it.isNotEmpty() } }
      }
    }
    Field(
      name, tr("New collection"), keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
      actions = KeyboardActions { finish() },
    ) { name = it.take(60) }
  }
}
