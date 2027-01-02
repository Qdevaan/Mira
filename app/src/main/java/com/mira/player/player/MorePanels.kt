package com.mira.player.player

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Comfort
import com.mira.player.tr
import com.mira.player.ui.Choice
import com.mira.player.ui.DecodingSettings
import com.mira.player.ui.Field
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Goes
import com.mira.player.ui.Heading
import com.mira.player.ui.LocalEdge
import com.mira.player.ui.MoreOrLess
import com.mira.player.ui.Note
import com.mira.player.ui.Notices
import com.mira.player.ui.OnOff
import com.mira.player.ui.OneOf
import com.mira.player.ui.Pick
import com.mira.player.ui.PictureTaste
import com.mira.player.ui.Size
import com.mira.player.ui.Slide
import com.mira.player.ui.Soft
import com.mira.player.ui.Solid
import com.mira.player.ui.Space
import com.mira.player.ui.Tap
import com.mira.player.ui.Tile
import com.mira.player.ui.Type
import com.mira.player.ui.alone
import com.mira.player.ui.clock
import com.mira.player.ui.colours
import com.mira.player.ui.onCard
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt


@Composable
fun LooksPanel(player: Player) {
  val settings by App.app.settings.flow.collectAsState()
  val decoder by player.decoder.collectAsState()
  val hdr by player.hdr.collectAsState()

  // Only where there is something to choose
  if (hdr && player.canShine) {
    val resting = settings.comfort != Comfort.OFF
    OnOff(tr("HDR brightness"), if (resting) tr("Paused while “Eye comfort” is on") else tr("Shows bright scenes at full brightness. Uses more battery"), settings.hdr && !resting) { on ->
      player.settings { it.copy(hdr = on, comfort = if (on) Comfort.OFF else it.comfort) }
    }
  }
  PictureTaste()
  DecodingSettings()
  Note(if (decoder.isNullOrEmpty() || decoder == "no") tr("Now this video is decoded in software.") else tr("Now this video is decoded by the phone's video chip."))
}

/** For this video only. */
@Composable
fun ShapePanel(player: Player, filled: Boolean, onFill: () -> Unit) {
  val shape by player.shape.collectAsState()
  Heading(tr("Picture size"))
  OneOf(listOf("fit" to tr("Fit"), "fill" to tr("Fill"), "stretch" to tr("Stretch")), if (shape.stretched) "stretch" else if (filled) "fill" else "fit") { how ->
    if (shape.stretched != (how == "stretch")) player.shape { it.copy(stretched = how == "stretch") }
    if (filled != (how == "fill")) onFill()
  }
  Note(
    when {
      shape.stretched -> tr("Fills the screen, but distorts the picture.")
      filled -> tr("Fills the screen and crops what doesn't fit.")
      else -> tr("Shows the whole picture.")
    },
  )
  Heading(tr("Aspect ratio"))
  OneOf(listOf(null to tr("Original")) + listOf("16:9", "4:3", "1:1", "1.85:1", "2.39:1", "3:2", "9:16").map { it to it }, shape.aspect) { aspect -> player.shape { it.copy(aspect = aspect) } }
  Note(tr("For videos that look squeezed."))
  Heading(tr("Rotate the picture"))
  OneOf(listOf(0 to tr("Original"), 90 to "90°", 180 to "180°", 270 to "270°"), shape.turned) { turned -> player.shape { it.copy(turned = turned) } }
  OnOff(tr("Mirror"), tr("Swaps left and right, to follow a dance or a workout"), shape.mirrored) { on -> player.shape { it.copy(mirrored = on) } }
  if (shape != Player.Shape()) Soft(tr("Reset"), Modifier.alone()) { player.shape { Player.Shape() } }
}

private val LETTERS = listOf(
  null to tr("Automatic"), "windows-1256" to tr("Arabic, Urdu"), "windows-1257" to tr("Baltic"), "windows-1250" to tr("Central European"), "GB18030" to tr("Chinese, simplified"), tr("Big5") to tr("Chinese, traditional"),
  "windows-1251" to tr("Cyrillic"), "KOI8-R" to tr("Cyrillic, older"), "windows-1253" to tr("Greek"), "windows-1255" to tr("Hebrew"), "Shift_JIS" to tr("Japanese"), "EUC-KR" to tr("Korean"), "windows-874" to tr("Thai"),
  "windows-1254" to tr("Turkish"), "windows-1258" to tr("Vietnamese"), "windows-1252" to tr("Western European"),
)

@Composable
fun TimingPanel(player: Player) {
  val delay by player.subtitleDelay.collectAsState()
  val drift by player.subtitleSpeed.collectAsState()
  val tracks by player.tracks.collectAsState()
  val letters by player.letters.collectAsState()
  Slide(tr("Subtitles appear"), (delay * 10).roundToInt().coerceIn(-100, 100), -100..100, if (delay == 0.0) tr("In time") else tr("{0} s", String.format(Locale.ROOT, "%.1f", abs(delay))).let { if (delay > 0) tr("{0} later", it) else tr("{0} earlier", it) }) {
    player.setSubtitleDelay(it / 10.0)
  }
  MoreOrLess(
    tr("Fine adjustment"), tr("{0} s", if (delay == 0.0) 0 else String.format(Locale.ROOT, "%+.1f", delay)),
    { player.setSubtitleDelay(((delay - 0.1) * 10).roundToInt() / 10.0) },
    { player.setSubtitleDelay(((delay + 0.1) * 10).roundToInt() / 10.0) },
  )
  Heading(tr("Drifting out of sync?"))
  val way = if (drift > 1.0002) 1 else if (drift < 0.9998) -1 else 0
  OneOf(listOf(0 to tr("No"), 1 to tr("Too early"), -1 to tr("Too late")), way) { how ->
    player.setSubtitleSpeed(if (how == 0) 1.0 else Drift.COMMON.last().first.let { if (how > 0) it else 1 / it })
  }
  if (way != 0) OneOf(Drift.COMMON, Drift.common(drift), Modifier.padding(top = Space.s)) { speed -> speed?.let { player.setSubtitleSpeed(if (way > 0) it else 1 / it) } }
  Note(
    if (way == 0) tr("For subtitles that fit at the start but not later. They were made for a slightly faster or slower version.")
    else tr("If this doesn't fit, try another number, or match two places."),
  )
  val anchor by player.anchor.collectAsState()
  val context = LocalContext.current
  val first = anchor
  Goes(
    if (first == null) tr("Match two places") else tr("They fit here too"),
    if (first == null) tr("Near the beginning, move them until they fit, then tap here") else tr("They fit at {0}. Go near the end, move them until they fit again, then tap here", clock((first.at * 1000).toLong())),
  ) {
    val fine = player.fitsHere()
    if (!fine) Notices.wrong(tr("That is too close to the first place")) else Notices.say(if (first == null) tr("Now go near the end") else tr("Matched"))
  }
  if (first != null) Soft(tr("Start over"), Modifier.alone(), onClick = player::forgetAnchor)
  // Those inside of a video say what they are
  if (tracks.any { it.kind == TrackKind.SUBTITLES && it.selected && it.isText && it.file != null }) {
    Heading(tr("Unreadable characters"))
    Pick(tr("Text encoding"), LETTERS, letters) { player.setLetters(it) }
    Note(tr("For older files that show symbols instead of letters."))
  }
}

@Composable
fun SleepPanel(player: Player, onDone: () -> Unit) {
  val sleep by player.sleep.collectAsState()
  Note(
    sleep?.atMs?.let { tr("The video stops in {0} min.", ((it - SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1)) }
      ?: tr("The sound gets quieter at the end, and the screen goes off."),
  )
  Choice(tr("Off"), chosen = sleep == null) {
    player.sleepIn(null)
    onDone()
  }
  listOf(15, 30, 45, 60, 90).forEach { minutes ->
    Choice(tr("In {0} minutes", minutes), chosen = false) {
      player.sleepIn(minutes)
      onDone()
    }
  }
  Choice(tr("When this video ends"), chosen = sleep != null && sleep?.atMs == null) {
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
    from == null -> Goes(tr("Start the part here, at {0}", clock(position)), tr("Repeats a part of the video"), onClick = player::markLoop)
    to == null -> Goes(tr("End the part here, at {0}", clock(position)), tr("Starts at {0}", clock(from)), onClick = player::markLoop)
    else -> {
      Goes(tr("Stop repeating"), "${clock(from)} to ${clock(to)}", onClick = player::markLoop)
      if (video?.hidden != true && video?.uri?.scheme in setOf("content", "file")) {
        Goes(if (cutting) tr("Saving the clip") else tr("Save this part as a clip"), tr("In “Movies”, folder “Mira”. The quality stays the same")) {
          if (!cutting) {
            cutting = true
            player.cutClip { fine ->
              cutting = false
              if (fine) Notices.say(tr("Saved")) else Notices.wrong(tr("This kind of video can't be cut yet"))
            }
          }
        }
      }
    }
  }
  OnOff(tr("Repeat the whole video"), on = loop.whole, onChange = player::loopWhole)
  Heading(tr("Frame by frame"))
  Row(Modifier.fillMaxWidth().padding(horizontal = LocalEdge.current), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
    Tile(Glyphs.Previous, tr("Previous frame"), Modifier.weight(1f)) { player.nudge(false) }
    Tile(Glyphs.Next, tr("Next frame"), Modifier.weight(1f)) { player.nudge(true) }
  }
}

@Composable
fun SecondPanel(player: Player) {
  val settings by App.app.settings.flow.collectAsState()
  val tracks by player.tracks.collectAsState()
  val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLES && it.isText }
  val second = subtitles.firstOrNull { it.second }
  OnOff(tr("Line by line"), tr("Swipe to move between lines. Pause and tap a word to look it up"), settings.learn) { on -> player.settings { it.copy(learn = on) } }
  if (subtitles.size < 2) return
  Heading(tr("A second language at the top"))
  Choice(tr("Off"), chosen = second == null) { player.chooseSecond(null) }
  subtitles.filter { !it.selected }.forEach { track -> Choice(track.label, track.detail, track == second) { player.chooseSecond(track.id) } }
}

@Composable
fun MarksPanel(player: Player, onDone: () -> Unit) {
  val video by player.video.collectAsState()
  val all by App.app.marks.flow.collectAsState()
  val position by player.positionMs.collectAsState()
  var note by remember { mutableStateOf("") }
  val marks = all[video?.key].orEmpty()
  Field(note, tr("Note (optional)"), Modifier.padding(horizontal = LocalEdge.current)) { note = it }
  Solid(tr("Mark {0}", clock(position)), Modifier.fillMaxWidth().padding(horizontal = LocalEdge.current, vertical = Space.m), Glyphs.Bookmark) {
    player.mark(position, note.trim())
    note = ""
  }
  if (marks.isEmpty()) Note(tr("No bookmarks in this video yet."))
  marks.forEach { mark ->
    Row(
      Modifier.onCard(Space.l + Size.time + Space.m).fillMaxWidth().clickable {
        player.seekTo(mark.atMs)
        onDone()
      }.heightIn(min = Size.touch).padding(start = Space.l, end = Space.xs),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Text(clock(mark.atMs), Modifier.widthIn(min = Size.time), color = colours.muted, style = Type.label)
      Text(mark.note.ifEmpty { tr("Unnamed bookmark") }, Modifier.weight(1f))
      Tap(Glyphs.Close, tr("Remove {0}", clock(mark.atMs))) { player.unmark(mark) }
    }
  }
}
