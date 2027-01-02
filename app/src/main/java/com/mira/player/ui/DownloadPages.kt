package com.mira.player.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.BuildConfig
import com.mira.player.Tongue
import com.mira.player.data.Codec
import com.mira.player.data.FileKind
import com.mira.player.data.Kinds
import com.mira.player.data.Many
import com.mira.player.data.Names
import com.mira.player.data.Offering
import com.mira.player.data.Pages
import com.mira.player.data.Rendition
import com.mira.player.data.Settings
import com.mira.player.data.Video
import com.mira.player.held
import com.mira.player.loading.Download
import com.mira.player.loading.Downloads
import com.mira.player.loading.Peeks
import com.mira.player.loading.Saving
import com.mira.player.loading.Stage
import com.mira.player.said
import com.mira.player.tr
import com.mira.player.trn
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// In words

/** "214 of 369 MB": the unit stands there once, where both have the same. */
internal fun amount(held: Long, size: Long, about: Boolean = false): String {
  if (size <= 0) return size(held)
  val whole = maxOf(size, held)
  val here = when {
    whole >= 1_000_000_000 && held >= 100_000_000 -> String.format(Locale.ROOT, "%.1f", held / 1e9)
    whole in 1_000_000 until 1_000_000_000 && held >= 1_000_000 -> "${held / 1_000_000}"
    whole < 1_000_000 -> "${held / 1_000}"
    else -> size(held)
  }
  return tr(if (about) said("{0} of about {1}") else said("{0} of {1}"), held(here), size(whole))
}

internal fun rate(bytes: Long): String = held(if (bytes >= 1_000_000) String.format(Locale.ROOT, "%.1f MB/s", bytes / 1e6) else "${bytes / 1_000} KB/s")

private fun left(now: Downloads.Now): String? {
  if (now.speed < 1_000 || now.size <= now.held) return null
  val seconds = (now.size - now.held) / now.speed
  return if (seconds < 90) tr("{0} s left", seconds + 1) else if (seconds < 5_400) tr("{0} min left", seconds / 60 + 1) else tr("{0} h left", seconds / 3_600 + 1)
}

/** "Today, 02:00". */
internal fun whenOf(at: Long): String = "${dayOf(at / 1000).let { day -> if (at / 1000 > System.currentTimeMillis() / 1000 && day == tr("Today") && !isToday(at)) tr("Tomorrow") else day }}, ${DateFormat.getTimeFormat(App.app).format(Date(at))}"

private fun isToday(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()

/** What a download is doing. [place] is where it stands in the queue, and [waits] says that it only goes on over Wi-Fi. */
private fun stateOf(one: Download, now: Downloads.Now?, place: Int, waits: Boolean, online: Boolean): String {
  val held = now?.held ?: one.held
  val amount = amount(held, one.size, !one.single)
  return when (one.stage) {
    Stage.WAITING -> when {
      one.due > System.currentTimeMillis() -> tr("Starts {0}", whenOf(one.due).replaceFirstChar { it.lowercase(Tongue.locale) })
      waits -> tr("Waits for Wi-Fi")
      !online -> tr("Waits for a connection")
      place == 0 -> tr("Next in line")
      else -> tr("Number {0} in line", place + 1)
    }
    Stage.LOADING -> if (!online) tr("Waits for a connection") else if (now == null) tr("Starting") else listOf(amount, rate(now.speed)).joinToString(", ")
    Stage.JOINING -> tr("Joining video and sound")
    Stage.PAUSED -> one.trouble ?: listOfNotNull(tr("Paused"), amount.takeIf { held > 0 }).joinToString(", ")
    Stage.FAILED -> one.trouble ?: tr("It didn't work.")
    Stage.DONE -> ""
  }
}

// What it looks like

/** The first look at something that isn't here yet. Without one it is the sign of the page it comes from, or of its kind. */
@Composable
internal fun FirstLook(still: String?, address: String, kind: FileKind, ending: String, page: String?, modifier: Modifier = Modifier.size(Size.square)) {
  val context = LocalContext.current
  val metered by App.app.downloads.metered.collectAsStateWithLifecycle()
  val picture by produceState(Peeks.now(still, address), still, address, metered) { if (value == null) value = Peeks.of(context, still, address, kind, !metered) }
  Crossfade(picture, modifier.clip(Radius.small).background(colours.high), tween(Motion.NORMAL), "look") { now ->
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      if (now != null) Image(now.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(page?.let(Pages::nameOf)?.let(Logos::of) ?: iconOf(kind, ending), null, Modifier.size(Size.icon))
    }
  }
}

@Composable
private fun FileLook(one: Download, video: Video?, modifier: Modifier = Modifier.size(Size.square)) =
  if (video != null) Still(video, modifier, corner = Corner.small) else FirstLook(one.still, one.saved ?: one.address, one.what, one.label, one.page, modifier)

private fun titleOf(one: Download) = if (one.what.plays) Names.of(one.name).label else one.name

@Composable
private fun Words(one: Download, detail: String, modifier: Modifier, wrong: Boolean = false) = Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs / 2)) {
  Text(remember(one.name) { titleOf(one) }, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
  Text(detail, style = Type.caption, color = if (wrong) colours.error else colours.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What a tap on the ring does, whatever the download is doing. */
@Composable
private fun Turn(one: Download, now: Downloads.Now?, waits: Boolean) {
  val all = App.app.downloads
  val part = now?.part ?: one.part
  when (one.stage) {
    Stage.PAUSED -> Ring(part, Glyphs.Play, tr("Resume"), false) { all.goOn(one.id) }
    Stage.FAILED -> Ring(part, Glyphs.Replay, tr("Try again"), false) { all.goOn(one.id) }
    Stage.WAITING -> if (waits) Ring(part, Glyphs.Play, tr("Download now anyway"), false) { all.goAnyway(one.id) } else Ring(part, Glyphs.Play, tr("Start now"), false) { all.goNow(one.id) }
    // How much a server sends is a secret that some keep
    else -> Ring(if (now == null || one.size <= 0 && part == 0f) -1f else part, Glyphs.Pause, tr("Pause"), true) { all.pause(one.id) }
  }
}

/** How fast it is and how long it still takes, or what it does instead. */
@Composable
private fun Speed(one: Download, now: Downloads.Now?, modifier: Modifier) {
  val online by App.app.downloads.online.collectAsStateWithLifecycle()
  val instead = if (one.stage == Stage.JOINING) tr("Joining video and sound") else if (!online) tr("Waits for a connection") else if (now == null) tr("Starting") else null
  Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
    Text(instead ?: rate(now?.speed ?: 0), Modifier.alignByBaseline(), style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (instead == null && now != null) {
      val rest = listOfNotNull(left(now), now.connections.takeIf { it > 0 }?.let { trn(it, "1 connection", "{0} connections") }).joinToString(", ")
      Text(rest, Modifier.weight(1f).alignByBaseline(), style = Type.label, color = colours.muted, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/** What is going on right now: how far, how fast, and how long still. */
@Composable
internal fun GoingCard(one: Download, now: Downloads.Now?, modifier: Modifier = Modifier, onOpen: () -> Unit) {
  // The line stays as it was while nothing more comes, so that nothing jumps
  val past = remember(one.id) { arrayOf(emptyList<Long>()) }
  if (now != null && one.stage == Stage.LOADING) past[0] = now.past
  Column(modifier.padding(horizontal = Space.l).padding(top = Space.s, bottom = Space.s).fillMaxWidth().lies(Radius.control).clip(Radius.control).inRow(onClick = onOpen)) {
    Row(Modifier.padding(start = Space.l, end = Space.m, top = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
      FileLook(one, null)
      Words(one, amount(now?.held ?: one.held, one.size, !one.single), Modifier.weight(1f))
      Turn(one, now, false)
    }
    Speed(one, now, Modifier.padding(start = Space.l, end = Space.l, top = Space.m))
    Curve(past[0], Modifier.padding(top = Space.s))
  }
}

/** Everything else that is going on, waits, or didn't work. */
@Composable
internal fun GoingRow(one: Download, now: Downloads.Now?, place: Int, modifier: Modifier = Modifier, onOpen: () -> Unit) {
  // Read, so that the row changes with the network
  val metered by App.app.downloads.metered.collectAsStateWithLifecycle()
  val online by App.app.downloads.online.collectAsStateWithLifecycle()
  val waits = one.stage == Stage.WAITING && metered && !App.app.downloads.mayLoad(one)
  Row(modifier.fillMaxWidth().inRow(onClick = onOpen).heightIn(min = Size.tile).padding(start = Space.l, end = Space.m, top = Space.s, bottom = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
    FileLook(one, null)
    Words(one, stateOf(one, now, place, waits, online), Modifier.weight(1f), one.stage == Stage.FAILED)
    Turn(one, now, waits)
  }
}

/** One that is finished, for as long as nobody clears the list. The file may be gone in the meantime. */
@Composable
internal fun DoneRow(one: Download, video: Video?, modifier: Modifier = Modifier, onOpen: () -> Unit, onMore: () -> Unit) {
  val gone by rememberGone(one, video)
  val detail = if (gone) tr("No longer on your phone") else one.trouble ?: listOf(one.label, size(one.held), dayOf(one.at / 1000)).filter { it.isNotEmpty() }.joinToString(", ")
  Row(
    modifier.fillMaxWidth().inRow(holdLabel = tr("Options"), onHold = onMore, onClick = if (gone) onMore else onOpen).heightIn(min = Size.tile).padding(start = Space.l, end = Space.xs, top = Space.s, bottom = Space.s),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    FileLook(one, video, Modifier.size(Size.square).graphicsLayer { alpha = if (gone) 0.5f else 1f })
    Words(one, detail, Modifier.weight(1f))
    Tap(Glyphs.Options, tr("Options"), tint = colours.muted, onClick = onMore)
  }
}

@Composable
private fun rememberGone(one: Download, video: Video?): State<Boolean> {
  val context = LocalContext.current
  return produceState(false, one.saved, video) {
    value = video == null && one.stage == Stage.DONE && withContext(Dispatchers.IO) { runCatching { context.contentResolver.openAssetFileDescriptor(Uri.parse(one.saved), "r")!!.close() }.isFailure }
  }
}

/** Shows a file in whatever app can do that. What Mira plays, it plays itself. */
internal fun openFile(context: Context, one: Download) {
  val uri = Uri.parse(one.saved ?: return)
  val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, Kinds.typeOf(one.label.lowercase()) ?: context.contentResolver.getType(uri) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  runCatching { context.startActivity(view) }.onFailure { Notices.wrong(tr("No app on your phone opens this kind of file")) }
}

private fun shareFile(context: Context, one: Download) {
  val uri = Uri.parse(one.saved ?: return)
  val send = Intent(Intent.ACTION_SEND).setType(Kinds.typeOf(one.label.lowercase()) ?: context.contentResolver.getType(uri) ?: "*/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

private fun copyLink(context: Context, one: Download) {
  context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, one.page ?: one.address))
  // Since Android 13 the phone says so itself
  if (Build.VERSION.SDK_INT < 33) Notices.say(tr("Link copied"), Glyphs.Link)
}

/** Everything about one download, and what one can do with it. */
@Composable
internal fun DownloadSheet(one: Download, video: Video?, now: Downloads.Now?, first: Boolean, onClose: () -> Unit, onPage: (String) -> Unit, onAgain: () -> Unit, onOpen: () -> Unit, onRemove: () -> Unit) {
  val context = LocalContext.current
  val all = App.app.downloads
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val gone by rememberGone(one, video)
  val done = one.stage == Stage.DONE
  val about = listOfNotNull(
    one.label.takeIf { it.isNotEmpty() }, if (done) size(one.held) else amount(now?.held ?: one.held, one.size, !one.single).takeIf { one.size > 0 || one.held > 0 }, Pages.nameOf(one.page ?: one.address).takeIf { it.isNotEmpty() },
  ).joinToString(", ")
  Sheet("", onClose) { leave ->
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
      Row(Modifier.padding(horizontal = Space.l).padding(bottom = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        FileLook(one, video, Modifier.width(Size.thumb).aspectRatio(16f / 9f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
          Text(remember(one.name) { titleOf(one) }, Modifier.semantics { heading() }, style = Type.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
          Text(about, style = Type.caption, color = colours.muted)
        }
      }
      if (now != null && one.stage == Stage.LOADING) {
        Speed(one, now, Modifier.padding(horizontal = Space.l))
        Curve(now.past, Modifier.padding(top = Space.s, bottom = Space.l))
      }
      one.trouble?.let { Text(it, Modifier.padding(horizontal = Space.l).padding(bottom = Space.m), style = Type.label, color = if (one.stage == Stage.FAILED) colours.error else colours.muted) }
      Row(Modifier.padding(horizontal = Space.l).padding(bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        val each = Modifier.weight(1f)
        when {
          done && !gone -> {
            if (one.what.plays) Tile(Glyphs.Play, tr("Play"), each) { leave { onClose(); onOpen() } } else Tile(Glyphs.Open, tr("Open"), each) { leave { onClose(); onOpen() } }
            Tile(Glyphs.Share, tr("Share"), each) { leave { onClose(); shareFile(context, one) } }
          }
          done -> Tile(Glyphs.Replay, tr("Download again"), each) { leave { onClose(); onAgain() } }
          one.stage == Stage.LOADING || one.stage == Stage.JOINING -> Tile(Glyphs.Pause, tr("Pause"), each) { all.pause(one.id) }
          else -> {
            Tile(Glyphs.Play, if (one.stage == Stage.WAITING) tr("Start now") else if (one.stage == Stage.FAILED) tr("Try again") else tr("Resume"), each) { if (one.stage == Stage.WAITING) all.goNow(one.id) else all.goOn(one.id) }
            if (one.stage == Stage.WAITING && !first) Tile(Glyphs.Up, tr("To the front"), each) { all.goFirst(one.id) }
          }
        }
        Tile(Glyphs.Link, tr("Copy link"), each) { copyLink(context, one) }
        Tile(Glyphs.Delete, if (done) tr("Remove") else tr("Stop"), each) { leave { onClose(); onRemove() } }
      }
      Grouped {
        if (one.page != null) Goes(tr("Open the page"), Pages.nameOf(one.page), Glyphs.Globe) { leave { onClose(); onPage(one.page) } }
        if (!done) {
          Limit(settings)
          OnOff(tr("Allow mobile data"), tr("For all downloads"), settings.loadAnywhere, Glyphs.Wifi) { on ->
            App.app.settings.change { it.copy(loadAnywhere = on) }
            all.start()
          }
        } else if (gone.not() && one.page == null) {
          Does(tr("Download again"), Glyphs.Replay) { leave { onClose(); onAgain() } }
        }
      }
    }
  }
}

@Composable
private fun Limit(settings: Settings) = Box(Modifier.onCard()) {
  var choosing by remember { mutableStateOf(false) }
  fun name(limit: Int) = if (limit == 0) tr("None") else "${size(limit * 1024L)}/s"
  Goes(tr("Speed limit"), tr("For all downloads together"), Glyphs.Speed, name(settings.speedLimit)) { choosing = true }
  Menu(choosing, { choosing = false }) {
    LIMITS.forEach { limit ->
      MenuRow(name(limit), chosen = limit == settings.speedLimit) {
        App.app.settings.change { it.copy(speedLimit = limit) }
        choosing = false
      }
    }
  }
}

/** In KB a second. */
internal val LIMITS = listOf(0, 512, 1024, 2 * 1024, 5 * 1024, 10 * 1024)

// Before it begins

/** Asks Android for what has to be asked before downloads can be written or seen. Whatever one answers, it goes on after that. */
@Composable
private fun rememberBegin(): (() -> Unit) -> Unit {
  val context = LocalContext.current
  var then by remember { mutableStateOf<(() -> Unit)?>(null) }
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    then?.invoke()
    then = null
  }
  return { what ->
    val wanted = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else if (Build.VERSION.SDK_INT < 29) Manifest.permission.WRITE_EXTERNAL_STORAGE else null
    if (wanted == null || context.checkSelfPermission(wanted) == PackageManager.PERMISSION_GRANTED) {
      what()
    } else {
      then = what
      ask.launch(wanted)
    }
  }
}

/** Once, where each byte may cost something. */
@Composable
private fun NotOnWifi(bytes: Long, onClose: () -> Unit, onLoad: (Boolean) -> Unit) = Question(tr("You aren't on Wi-Fi"), onClose, tr("Wait for Wi-Fi"), { onLoad(false) }, tr("Cancel")) {
  Text(if (bytes > 0) tr("This download uses about {0} of your mobile data.", size(bytes)) else tr("This download uses your mobile data, and nobody knows how much."))
  Quiet(tr("Download now anyway")) { onLoad(true) }
}

/** One of a few that lie below each other. The chosen one has a ground of its own. */
@Composable
private fun Line(text: String, detail: String, chosen: Boolean, onChoose: () -> Unit) = Row(
  Modifier.padding(horizontal = Space.s).fillMaxWidth().clip(Radius.art).background(if (chosen) colours.high else Color.Transparent).selectable(chosen, role = Role.RadioButton, onClick = onChoose).heightIn(min = Size.row)
    .padding(horizontal = Space.s),
  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
) {
  Text(held(text), Modifier.weight(1f), style = if (chosen) Type.body.strong else Type.body)
  Text(held(detail), style = Type.label, color = colours.muted)
  if (chosen) Icon(Glyphs.Check, null, Modifier.size(Size.iconSmall), tint = colours.accent) else Spacer(Modifier.size(Size.iconSmall))
}

/** Several of these, which open below the row that says what is chosen. */
@Composable
private fun Several(title: String, icon: ImageVector, all: List<Rendition>, chosen: List<Rendition>, onTurn: (Rendition, Boolean) -> Unit) {
  var open by remember { mutableStateOf(false) }
  Goes(title, chosen.joinToString(", ") { it.label }.ifEmpty { tr("None") }, icon) { open = !open }
  AnimatedVisibility(open, Modifier.onCard(), enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(Motion.settle()), exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(Motion.settle())) {
    Column { all.forEach { one -> OnOff(one.label, on = one in chosen) { on -> onTurn(one, on) } } }
  }
}

/** Where it goes. [into] is null for the folder that Mira takes by itself. */
@Composable
private fun SaveTo(kind: FileKind, into: String?, onChange: (String?) -> Unit) = Box(Modifier.onCard()) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  var choosing by remember { mutableStateOf(false) }
  val pick = rememberFolder(onChange)
  val own = (settings.folders.values + listOfNotNull(into)).distinct().filter { Saving.mayUse(context, it) }
  Goes(tr("Save to"), Saving.nameOf(context, kind, into), Glyphs.Folder) { if (own.isEmpty() && into == null) pick() else choosing = true }
  Menu(choosing, { choosing = false }) {
    (listOf(null) + own).forEach { one ->
      MenuRow(Saving.nameOf(context, kind, one), chosen = one == into) {
        choosing = false
        onChange(one)
      }
    }
    MenuRow(tr("Another folder"), Glyphs.Add) {
      choosing = false
      pick()
    }
  }
}

private const val HOUR_MS = 3_600_000L

/** At which hour the night is at its most quiet. */
private const val NIGHT = 2

private fun next(hour: Int, minute: Int): Long {
  val now = LocalDateTime.now()
  val at = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
  return (if (at.isAfter(now)) at else at.plusDays(1)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

/** When it begins. 0 is at once. */
@Composable
private fun Start(due: Long, onChange: (Long) -> Unit) = Box(Modifier.onCard()) {
  var choosing by remember { mutableStateOf(false) }
  var setting by remember { mutableStateOf(false) }
  Goes(tr("Start"), if (due == 0L) tr("Now") else whenOf(due), Glyphs.Clock) { choosing = true }
  Menu(choosing, { choosing = false }) {
    fun take(at: Long) {
      choosing = false
      onChange(at)
    }
    MenuRow(tr("Now"), chosen = due == 0L) { take(0) }
    MenuRow(tr("In an hour")) { take(System.currentTimeMillis() + HOUR_MS) }
    MenuRow(tr("At night, {0}", whenOf(next(NIGHT, 0)).substringAfterLast(", "))) { take(next(NIGHT, 0)) }
    MenuRow(tr("At another time")) {
      choosing = false
      setting = true
    }
  }
  if (setting) {
    val begin = remember { LocalDateTime.now().plusHours(1) }
    var at by remember { mutableStateOf(begin.hour to 0) }
    Question(tr("When should it start?"), { setting = false }, tr("Set"), {
      setting = false
      onChange(next(at.first, at.second))
    }, tr("Cancel")) {
      Wheels(24, at.first, at.second, null) { hour, minute, _ -> at = hour to minute }
      Text(whenOf(next(at.first, at.second)), Modifier.fillMaxWidth(), color = colours.muted, textAlign = TextAlign.Center)
    }
  }
}

/** What of a link one wants to have: which quality, which languages, which subtitles, where to, and when. */
@Composable
internal fun AddSheet(offering: Offering, onClose: () -> Unit, onPlay: (() -> Unit)?, onDone: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val own = remember { Locale.getDefault().language }
  val file = offering.file
  var name by rememberSaveable { mutableStateOf(offering.name) }
  var naming by remember { mutableStateOf(false) }
  var picture by remember { mutableStateOf(offering.usualPicture(settings.quality)) }
  val sounds = offering.soundsOf(picture)
  var chosenSounds by remember { mutableStateOf(offering.usualSounds(picture, own)) }
  val subtitles = offering.subtitlesOf(picture)
  var without by remember { mutableStateOf(emptySet<String>()) }
  val key = settings.subtitleKey.ifEmpty { BuildConfig.SUBTITLE_KEY }
  var online by remember { mutableStateOf(false) }
  var writing by remember { mutableStateOf(false) }

  /** Of a file, which has everything in it otherwise. */
  var alone by remember { mutableStateOf(false) }
  val metered by App.app.downloads.metered.collectAsStateWithLifecycle()
  var asking by remember { mutableStateOf(false) }
  val kind = if (alone || file == null && picture == null) FileKind.SOUND else file?.kind ?: FileKind.VIDEO
  var into by remember(kind) { mutableStateOf(settings.folders[kind.name]?.takeIf { Saving.mayUse(context, it) }) }
  var due by rememberSaveable { mutableLongStateOf(0L) }
  val begin = rememberBegin()

  fun take(one: Rendition?) {
    picture = one
    // The same languages as before, in the group that belongs to this quality
    val now = offering.soundsOf(one)
    chosenSounds = now.filter { new -> chosenSounds.any { it.label == new.label } }.ifEmpty { offering.usualSounds(one, own) }
    if (one != null && one.height > 0) App.app.settings.change { it.copy(quality = one.height) }
  }

  val bytes = if (file != null && alone) 0 else offering.size(picture, chosenSounds)
  fun load(anywhere: Boolean, leave: Leave) = begin {
    App.app.downloads.add(
      offering, name.ifBlank { offering.name }, picture, if (file != null && !alone) emptyList() else chosenSounds, subtitles.filter { it.label !in without }, subtitleLanguage(settings).takeIf { online && key.isNotEmpty() }, anywhere, into, due,
    )
    leave(onDone)
  }

  var leaving by remember { mutableStateOf<Leave?>(null) }
  Sheet("", onClose, foot = { leave ->
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
      if (onPlay != null && kind.plays) Round(Glyphs.Play, tr("Play without downloading"), size = Size.square) { leave(onPlay) }
      Solid(if (bytes > 0) tr("Download {0}", size(bytes)) else tr("Download"), Modifier.weight(1f), high = Size.square) {
        if (metered && !settings.loadAnywhere) {
          leaving = leave
          asking = true
        } else {
          load(false, leave)
        }
      }
    }
  }) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
      Row(Modifier.padding(start = Space.l, end = Space.s, bottom = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l)) {
        FirstLook(offering.still, offering.address, file?.kind ?: FileKind.VIDEO, file?.extension.orEmpty(), offering.page, Modifier.width(Size.thumb).aspectRatio(16f / 9f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
          Text(if (kind.plays) remember(name) { Names.of(name).label } else name, Modifier.semantics { heading() }, style = Type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
          Text(listOfNotNull(Pages.nameOf(offering.page ?: offering.address), clock((offering.seconds * 1000).toLong()).takeIf { offering.seconds >= 1 }, file?.extension?.uppercase()).joinToString(", "), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Tap(Glyphs.Edit, tr("Rename"), tint = colours.muted) { naming = !naming }
      }
      AnimatedVisibility(naming) { Field(name, tr("Name"), Modifier.padding(horizontal = Space.l).padding(bottom = Space.l), label = true) { name = it } }
      offering.pictures.forEach { one -> Line(one.label, listOfNotNull(Codec.name(one.codecs)?.takeIf { one == picture }, size(offering.size(one, chosenSounds)).takeIf { offering.size(one, chosenSounds) > 0 }).joinToString(", "), one == picture) { take(one) } }
      // Whatever is not in the picture can be had without it
      if (offering.pictures.isNotEmpty() && offering.soundsOf(null).any { it.pieces != null }) Line(tr("Sound only"), size(offering.size(null, offering.usualSounds(null, own))).takeIf { offering.seconds > 0 }.orEmpty(), picture == null) { take(null) }
      if (file != null && offering.sounds.isNotEmpty()) {
        Line(tr("Video and sound"), size(file.size).takeIf { file.size > 0 }.orEmpty(), !alone) { alone = false }
        Line(tr("Sound only"), "", alone) { alone = true }
      }
      if (offering.pictures.isNotEmpty() || file != null && offering.sounds.isNotEmpty()) Hairline()
      Grouped {
        val heard = sounds.filter { picture != null || it.pieces != null }
        if (heard.size > 1) Several(tr("Sound"), Glyphs.Volume, heard, chosenSounds) { one, on -> chosenSounds = if (on) chosenSounds + one else (chosenSounds - one).ifEmpty { chosenSounds } }
        if (subtitles.isNotEmpty()) Several(tr("Subtitles"), Glyphs.Subtitles, subtitles, subtitles.filter { it.label !in without }) { one, on -> without = if (on) without - one.label else without + one.label }
        if (kind == FileKind.VIDEO) OnOff(tr("Subtitles from OpenSubtitles.com"), if (key.isEmpty()) tr("Needs a free key, once") else tr("In {0}, looked up by the name above", languageName(subtitleLanguage(settings))), online && key.isNotEmpty(), Glyphs.Subtitles.takeIf { subtitles.isEmpty() } ?: Glyphs.Globe) { on ->
          if (key.isEmpty()) writing = true
          online = on
        }
        SaveTo(kind, into) { folder ->
          into = folder
          App.app.settings.change { it.copy(folders = if (folder == null) it.folders - kind.name else it.folders + (kind.name to folder)) }
        }
        Start(due) { due = it }
      }
    }
  }
  if (asking) NotOnWifi(bytes, { asking = false }) { anywhere ->
    asking = false
    leaving?.let { load(anywhere, it) }
  }
  if (writing) Question("OpenSubtitles.com", { writing = false }, tr("Close"), { writing = false }) { SubtitleKey { writing = false } }
}

@Composable
internal fun Hairline() = Spacer(Modifier.padding(horizontal = Space.l, vertical = Space.s).fillMaxWidth().height(Size.hair).background(colours.hair))

// Many at once

/** Which of many one wants to have. */
@Composable
internal fun ListSheet(listed: Many, onClose: () -> Unit, onDone: () -> Unit) {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val metered by App.app.downloads.metered.collectAsStateWithLifecycle()
  var kind by remember { mutableStateOf<FileKind?>(null) }
  var picked by remember { mutableStateOf(listed.usual) }
  var due by rememberSaveable { mutableLongStateOf(0L) }
  var asking by remember { mutableStateOf<Leave?>(null) }
  val begin = rememberBegin()
  val kinds = remember { listed.all.groupingBy { it.kind }.eachCount().toList().sortedByDescending { it.second }.map { it.first } }
  val shown = remember(kind) { listed.all.filter { kind == null || it.kind == kind } }
  val all = shown.all { it.address in picked }

  fun load(anywhere: Boolean, leave: Leave) = begin {
    App.app.downloads.addAll(listed.all.filter { it.address in picked }, listed.page, anywhere, due)
    leave(onDone)
  }

  Sheet("", onClose, foot = { leave ->
    Solid(if (picked.isEmpty()) tr("Choose what you want") else trn(picked.size, "Download 1 file", "Download {0} files"), Modifier.fillMaxWidth(), enabled = picked.isNotEmpty(), high = Size.square) {
      if (metered && !settings.loadAnywhere) asking = leave else load(false, leave)
    }
  }) {
    Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.s, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(trn(listed.all.size, "1 file", "{0} files"), Modifier.semantics { heading() }, style = Type.title)
        Text(if (listed.page != null) tr("Found on {0}", Pages.nameOf(listed.page)) else tr("From your links"), style = Type.caption, color = colours.muted)
      }
      Quiet(if (all) tr("Select none") else tr("Select all")) { picked = shown.map { it.address }.toSet().let { here -> if (all) picked - here else picked + here } }
    }
    if (kinds.size > 1) OneOf<FileKind?>(listOf(null to tr("All")) + kinds.take(4).map { it to nameOf(it) }, kind, Modifier.padding(bottom = Space.s)) { kind = it }
    LazyColumn(Modifier.weight(1f, fill = false)) {
      items(shown, { it.address }) { one ->
        val on = one.address in picked
        Row(
          Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { now -> picked = if (now) picked + one.address else picked - one.address }.heightIn(min = Size.tile).padding(horizontal = Space.l, vertical = Space.s),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
        ) {
          FirstLook(null, one.address, if (one.kind == FileKind.VIDEO) FileKind.OTHER else one.kind, one.ending, null)
          Column(Modifier.weight(1f)) {
            Text(one.name, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(one.ending.uppercase(), Pages.nameOf(one.address)).filter { it.isNotEmpty() }.joinToString(", "), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          Tick(on)
        }
      }
    }
    Grouped { Start(due) { due = it } }
  }
  asking?.let { leave ->
    NotOnWifi(0, { asking = null }) { anywhere ->
      asking = null
      load(anywhere, leave)
    }
  }
}

/** Whether one of several is chosen. */
@Composable
internal fun Tick(on: Boolean) {
  val palette = colours
  val full by animateFloatAsState(if (on) 1f else 0f, Motion.spring(), label = "tick")
  Box(
    Modifier.size(Size.tick).drawBehind {
      drawCircle(palette.track, size.minDimension / 2 - Size.ring.toPx() / 2, style = Stroke(Size.ring.toPx()))
      if (full > 0f) drawCircle(palette.accent, size.minDimension / 2 * full)
    },
    contentAlignment = Alignment.Center,
  ) { if (on) Icon(Glyphs.Check, null, Modifier.size(Size.inButton), tint = palette.onAccent) }
}
