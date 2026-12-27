package com.mira.player.player

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mira.player.App
import com.mira.player.data.Comfort
import com.mira.player.data.Decoding
import com.mira.player.data.Sharper
import com.mira.player.ui.clock

/** The second row of buttons under "More". */
@Composable
fun MoreTiles(player: Player, onOpen: (Panel) -> Unit) {
  val context = LocalContext.current
  val soundOnly by player.soundOnly.collectAsState()
  val sleep by player.sleep.collectAsState()
  val loop by player.loop.collectAsState()
  val video by player.video.collectAsState()
  Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Tile(Icons.Rounded.Headphones, "Sound only", Modifier.weight(1f), on = soundOnly) { player.setSoundOnly(!soundOnly) }
    // What is private doesn't belong in the gallery
    if (video?.hidden != true && !soundOnly) {
      Tile(Icons.Rounded.CameraAlt, "Snapshot", Modifier.weight(1f)) {
        player.savePicture { saved ->
          Toast.makeText(context, if (saved) "Saved in your gallery, in “Mira”" else "This picture can't be saved", Toast.LENGTH_SHORT).show()
        }
      }
    }
    Tile(Icons.Rounded.Bedtime, "Sleep", Modifier.weight(1f), on = sleep != null) { onOpen(Panel.SLEEP) }
    Tile(Icons.Rounded.Repeat, "Repeat", Modifier.weight(1f), on = loop != Player.Loop()) { onOpen(Panel.REPEAT) }
  }
}

@Composable
fun LooksPanel(player: Player) {
  val settings by App.app.settings.flow.collectAsState()
  val decoder by player.decoder.collectAsState()
  val hdr by player.hdr.collectAsState()

  // Only where there is something to choose
  if (hdr && player.canShine) {
    val resting = settings.comfort != Comfort.OFF
    OnOff("HDR brightness", if (resting) "Rests while “Easy on the eyes” is on" else "Bright scenes really shine. Uses more battery", settings.hdr && !resting) { on ->
      player.settings { it.copy(hdr = on, comfort = if (on) Comfort.OFF else it.comfort) }
    }
  }
  Heading("Sharper")
  OneOf(listOf(Sharper.OFF to "Off", Sharper.ON to "On", Sharper.DRAWN to "Anime"), settings.sharper) { how -> player.settings { it.copy(sharper = how) } }
  Note(
    when (settings.sharper) {
      Sharper.OFF -> "For small or old videos on a large screen. Uses more battery."
      Sharper.ON -> "Finer edges and smoother skies. Uses more battery."
      Sharper.DRAWN -> "Made for anime and cartoons, with Anime4K. Uses a lot of battery. If the video stutters, take “On”."
    },
  )
  Heading("Easy on the eyes")
  OneOf(listOf(Comfort.OFF to "Off", Comfort.SOFT to "Soft", Comfort.STRONG to "Strong"), settings.comfort) { how -> player.settings { it.copy(comfort = how) } }
  Note("Warmer colours and less glare, for watching in the dark.")
  OnOff("Cut off black bars", "Those that are part of the video itself", settings.cutBars) { on -> player.settings { it.copy(cutBars = on) } }
  OnOff("Glow around the picture", on = settings.glow) { on -> player.settings { it.copy(glow = on) } }

  Heading("Decoding")
  OneOf(listOf(Decoding.AUTO to "Auto", Decoding.HARDWARE to "Hardware", Decoding.SOFTWARE to "Software"), settings.decoding) { how ->
    player.settings { it.copy(decoding = how) }
  }
  Note(
    if (decoder.isNullOrEmpty() || decoder == "no") {
      "Now in software. It plays nearly everything but uses more battery."
    } else {
      "Now by the phone's video chip, which saves battery."
    },
  )
}

@Composable
fun SleepPanel(player: Player, onDone: () -> Unit) {
  val sleep by player.sleep.collectAsState()
  Note(
    sleep?.atMs?.let { "The video stops in ${((it - SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1)} min." }
      ?: "The sound gets quieter at the end, and the screen goes off.",
  )
  Choice("Off", chosen = sleep == null) {
    player.sleepIn(null)
    onDone()
  }
  listOf(15, 30, 45, 60, 90).forEach { minutes ->
    Choice("In $minutes minutes", chosen = false) {
      player.sleepIn(minutes)
      onDone()
    }
  }
  Choice("When this video ends", chosen = sleep != null && sleep?.atMs == null) {
    player.sleepAtTheEnd()
    onDone()
  }
}

@Composable
fun RepeatPanel(player: Player) {
  val context = LocalContext.current
  val video by player.video.collectAsState()
  var cutting by remember { mutableStateOf(false) }
  val loop by player.loop.collectAsState()
  val position by player.positionMs.collectAsState()
  val from = loop.fromMs
  val to = loop.toMs
  when {
    from == null -> Goes("Begin the part here, at ${clock(position)}", "To play a part again and again", onClick = player::markLoop)
    to == null -> Goes("End it here, at ${clock(position)}", "It began at ${clock(from)}", onClick = player::markLoop)
    else -> {
      Goes("Stop repeating", "${clock(from)} to ${clock(to)}", onClick = player::markLoop)
      if (video?.hidden != true && video?.uri?.scheme in setOf("content", "file")) {
        Goes(if (cutting) "Cutting" else "Save this part as a video", "In “Movies”, folder “Mira”. The quality stays the same") {
          if (!cutting) {
            cutting = true
            player.cutClip { fine ->
              cutting = false
              Toast.makeText(context, if (fine) "Saved" else "This kind of video can't be cut yet", Toast.LENGTH_SHORT).show()
            }
          }
        }
      }
    }
  }
  OnOff("Repeat the whole video", on = loop.whole, onChange = player::loopWhole)
  Heading("Picture by picture")
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Tile(Icons.Rounded.SkipPrevious, "One back", Modifier.weight(1f)) { player.nudge(false) }
    Tile(Icons.Rounded.SkipNext, "One on", Modifier.weight(1f)) { player.nudge(true) }
  }
}

@Composable
fun SecondPanel(player: Player) {
  val settings by App.app.settings.flow.collectAsState()
  val tracks by player.tracks.collectAsState()
  val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLES && it.isText }
  val second = subtitles.firstOrNull { it.second }
  OnOff("Line by line", "A swipe goes to the next line or back. Pause, and you can tap any word to look it up", settings.learn) { on -> player.settings { it.copy(learn = on) } }
  if (subtitles.size < 2) return
  Heading("A second language at the top")
  Choice("Off", chosen = second == null) { player.chooseSecond(null) }
  subtitles.filter { !it.selected }.forEach { track -> Choice(track.label, track.detail, track == second) { player.chooseSecond(track.id) } }
}

@Composable
fun MarksPanel(player: Player, onDone: () -> Unit) {
  val video by player.video.collectAsState()
  val all by App.app.marks.flow.collectAsState()
  val position by player.positionMs.collectAsState()
  var note by remember { mutableStateOf("") }
  val marks = all[video?.key].orEmpty()
  OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth().padding(horizontal = 4.dp), label = { Text("Note, if you like") }, singleLine = true, shape = RoundedCornerShape(18.dp))
  Button(
    {
      player.mark(position, note.trim())
      note = ""
    },
    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
  ) { Text("Mark ${clock(position)}") }
  marks.forEach { mark ->
    Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
        player.seekTo(mark.atMs)
        onDone()
      }.heightIn(min = 48.dp).padding(start = 12.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(clock(mark.atMs), Modifier.widthIn(min = 44.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
      Column(Modifier.weight(1f)) { Text(mark.note.ifEmpty { "Bookmark" }) }
      IconButton({ player.unmark(mark) }) { Icon(Icons.Rounded.Close, "Remove ${clock(mark.atMs)}") }
    }
  }
}
