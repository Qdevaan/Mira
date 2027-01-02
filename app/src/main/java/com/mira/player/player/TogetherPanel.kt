package com.mira.player.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.mira.player.App
import com.mira.player.held
import com.mira.player.tr
import com.mira.player.trn
import com.mira.player.ui.Code
import com.mira.player.ui.LocalEdge
import com.mira.player.ui.Note
import com.mira.player.ui.Quiet
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.Type
import com.mira.player.ui.code
import com.mira.player.ui.colours
import com.mira.player.ui.strong
import kotlinx.coroutines.launch


/** Two people, two phones, one film: the others see and hear the same at the same moment. */
@Composable
fun TogetherPanel() {
  val together = App.app.together
  val state by together.state.collectAsState()
  val scope = rememberCoroutineScope()
  var alone by remember { mutableStateOf(false) }
  val wide = Modifier.fillMaxWidth().padding(horizontal = LocalEdge.current, vertical = Space.s)
  when (val now = state) {
    null -> {
      Note(tr("The same video on another phone, at the same moment, each with your own headphones. This phone leads: when you pause or skip, the other one does too."))
      if (alone) Note(tr("This phone isn't in a Wi-Fi.") + " " + tr("Connect both phones to the same Wi-Fi. Or turn on the hotspot here, and let the other one join it."))
      Solid(if (alone) tr("Try again") else tr("Begin"), wide) { scope.launch { alone = !together.lead() } }
    }
    is Together.State.Leads -> {
      Column(wide, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Code(now.page, small = true)
        Text(if (now.others == 0) tr("Nobody is there yet.") else trn(now.others, "One is watching with you", "{0} are watching with you"), style = Type.label.strong)
        // Always, so that the button below doesn't move away from the finger when somebody comes. And more than one may come
        Text(tr("Point the other phone's camera at this code. Both have to be in the same Wi-Fi."), style = Type.label, color = colours.muted, textAlign = TextAlign.Center)
      }
      Quiet(tr("Stop"), wide) { together.end() }
      SelectionContainer(wide) { Text(held(now.page), Modifier.fillMaxWidth(), style = Type.label.code, color = colours.muted, textAlign = TextAlign.Center) }
    }
    is Together.State.Follows -> {
      Note(if (now.lost) tr("The other phone doesn't answer any more.") else tr("This phone follows the other one. Pausing and skipping happens there."))
      Quiet(tr("Go on alone"), wide) { together.end() }
    }
  }
}
