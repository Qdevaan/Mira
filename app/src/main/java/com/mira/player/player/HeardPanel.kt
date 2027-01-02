package com.mira.player.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mira.player.App
import com.mira.player.data.Spoken
import com.mira.player.held
import com.mira.player.tr
import com.mira.player.ui.Goes
import com.mira.player.ui.LANGUAGES
import com.mira.player.ui.LocalEdge
import com.mira.player.ui.Menu
import com.mira.player.ui.MenuRow
import com.mira.player.ui.Note
import com.mira.player.ui.OnOff
import com.mira.player.ui.OneOf
import com.mira.player.ui.Progress
import com.mira.player.ui.Quiet
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.clock
import com.mira.player.ui.languageName
import com.mira.player.ui.onCard
import kotlin.math.roundToInt


/** Subtitles for a video that has none: the phone listens, and writes them down. */
@Composable
fun HeardPanel(player: Player) {
  val hearing = App.app.hearing
  val settings by App.app.settings.flow.collectAsState()
  val state by hearing.state.collectAsState()
  val duration by player.durationMs.collectAsState()
  val how = settings.hear
  val model = Hearing.model(how)
  val wide = Modifier.fillMaxWidth().padding(horizontal = LocalEdge.current, vertical = Space.s)

  /** Something else was asked for, so it doesn't go on with this. */
  fun choose(new: Spoken.How) {
    App.app.settings.change { it.copy(hear = new) }
    if (state != null) hearing.stop()
  }

  when (val now = state) {
    null -> {
      Solid(tr("Write the subtitles"), wide) { hearing.start(how) }
      Note(
        if (hearing.has(model)) tr("Nothing leaves your phone. It may mishear a word now and then.")
        else tr("Nothing leaves your phone. The first time, {0} are downloaded for it. It may mishear a word now and then.", "${model.bytes / 1_000_000} MB"),
      )
    }
    is Hearing.State.Failed -> {
      Note(now.why)
      Solid(tr("Try again"), wide) { hearing.start(how) }
    }
    is Hearing.State.Fetching -> {
      Note(tr("Getting ready for the first time: {0}", held("${(now.part * 100).roundToInt()} %")))
      Progress(now.part, Modifier.padding(horizontal = Space.l))
      Quiet(tr("Stop"), wide) { hearing.stop() }
    }
    Hearing.State.Begins -> {
      Note(tr("Listening. The first lines come in a moment."))
      Progress(0f, Modifier.padding(horizontal = Space.l))
      Quiet(tr("Stop"), wide) { hearing.stop() }
    }
    is Hearing.State.Writes -> {
      Note(if (now.rests) tr("Written until {0}. It goes on when you get closer.", clock(now.untilMs)) else tr("Written until {0}", clock(now.untilMs)))
      Progress(if (duration > 0) now.untilMs.toFloat() / duration else 0f, Modifier.padding(horizontal = Space.l))
      Quiet(tr("Stop"), wide) { hearing.stop() }
    }
    Hearing.State.Done -> Note(tr("All of it is written. You find it with the other subtitles of this video."))
  }

  Spacer(Modifier.height(Space.s))
  OneOf(listOf(false to tr("Quick"), true to tr("Exact")), how.exact) { choose(how.copy(exact = it)) }
  Note(if (how.exact) tr("Understands more, and needs more of the battery.") else tr("Good for clear speech."))
  SpokenLanguage(how) { choose(how.copy(language = it)) }
  OnOff(tr("Into English"), tr("Translates while it writes"), how.english) { choose(how.copy(english = it)) }
  OnOff(tr("The whole video at once"), tr("Otherwise ten minutes ahead, which keeps the phone cool"), settings.hearAll) { on -> App.app.settings.change { it.copy(hearAll = on) } }
}

@Composable
private fun SpokenLanguage(how: Spoken.How, onChoose: (String) -> Unit) {
  var choosing by remember { mutableStateOf(false) }
  Box(Modifier.onCard()) {
    Goes(tr("Spoken language"), if (how.language.isEmpty()) tr("Found out by itself") else languageName(how.language)) { choosing = true }
    Menu(choosing, { choosing = false }) {
      MenuRow(tr("Found out by itself"), chosen = how.language.isEmpty()) {
        choosing = false
        onChoose("")
      }
      LANGUAGES.map { it.substringBefore('-') }.distinct().forEach { one ->
        MenuRow(languageName(one), chosen = one == how.language) {
          choosing = false
          onChoose(one)
        }
      }
    }
  }
}
