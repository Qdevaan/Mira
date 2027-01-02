package com.mira.player.player

import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mira.player.App
import com.mira.player.MainActivity
import com.mira.player.data.PictureLook
import com.mira.player.data.Shortcut
import com.mira.player.data.Video
import com.mira.player.listed
import com.mira.player.tr
import com.mira.player.ui.Corner
import com.mira.player.ui.Glyphs
import com.mira.player.ui.Heart
import com.mira.player.ui.LocalLight
import com.mira.player.ui.MOST_SHORTCUTS
import com.mira.player.ui.Motion
import com.mira.player.ui.Over
import com.mira.player.ui.PlayButton
import com.mira.player.ui.Radius
import com.mira.player.ui.SHORTCUTS
import com.mira.player.ui.Size
import com.mira.player.ui.Space
import com.mira.player.ui.Still
import com.mira.player.ui.Tap
import com.mira.player.ui.Type
import com.mira.player.ui.atMost
import com.mira.player.ui.colours
import com.mira.player.ui.even
import com.mira.player.ui.gives
import com.mira.player.ui.iconOf
import com.mira.player.ui.lit
import com.mira.player.ui.magnetic
import com.mira.player.ui.nameOf
import com.mira.player.ui.onVideo
import com.mira.player.ui.pane
import com.mira.player.ui.strong
import com.mira.player.ui.times
import java.util.Date
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * What lies on a video, or below it when the phone stands. On the video everything is a piece of glass, and below it everything lies in the
 * light of the film.
 */

internal val appear: EnterTransition = fadeIn(tween(Motion.NORMAL))
internal val vanish: ExitTransition = fadeOut(tween(Motion.QUICK))

/** Keeps a finger that misses a button from hiding all of them. */
internal fun Modifier.solid() = pointerInput(Unit) { detectTapGestures { } }

/** The camera is only on one side. Kept clear on both, so that the play button stays in the middle of the video. */
@Composable
internal fun evenCutout(): WindowInsets {
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val cut = WindowInsets.displayCutout
  val side = maxOf(cut.getLeft(density, direction), cut.getRight(density, direction))
  return WindowInsets(left = side, top = cut.getTop(density), right = side, bottom = cut.getBottom(density))
}

/** As far from the sides as the camera needs, and never closer than [least]. */
@Composable
internal fun Modifier.keepsClear(least: Dp) = windowInsetsPadding(evenCutout().union(WindowInsets(left = least, right = least)))

/** Everything around the picture, in the light of the film. The picture loses a hair above and below, so that there is never a gap. */
@Composable
internal fun Page(top: Float, high: Float) {
  val light = LocalLight.current
  val palette = colours
  Canvas(Modifier.fillMaxSize()) {
    clipRect(0f, ceil(top), size.width, floor(top + high), ClipOp.Difference) { with(light) { paint(palette) } }
  }
}

/** Nothing but the light of the film, where there is no picture of it. */
@Composable
internal fun Ground(content: @Composable BoxScope.() -> Unit = { }) = Box(Modifier.fillMaxSize().background().lit(), contentAlignment = Alignment.Center, content = content)

/** Where there is nothing to see: the light of the film, and its picture once the buttons are gone. */
@Composable
internal fun OnlyHeard(video: Video, alone: Boolean) = Ground {
  AnimatedVisibility(alone, enter = appear, exit = vanish) {
    Column(Modifier.padding(Space.xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.l)) {
      Still(video, Modifier.width(Size.preview).aspectRatio(16f / 9f), corner = Corner.control)
      Text(video.title, Modifier.widthIn(max = Size.reading), color = Over.text, style = Type.title.even, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun Modifier.background(): Modifier = drawBehind { drawRect(Over.ground) }

/** Only shown for what takes long. Most videos are there before one would notice it. */
@Composable
internal fun Waiting(video: Video?, modifier: Modifier) {
  var long by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(500)
    long = true
  }
  if (!long) return
  // Around the play button, which may be there or not
  Box(modifier, contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.size(Size.playRing), color = Over.text, trackColor = Color.Transparent, strokeWidth = Size.circleLine)
    if (video?.streamed == true) {
      Text(tr("Loading"), Modifier.padding(top = Size.playRing * 1.6f).pane().padding(horizontal = Space.m, vertical = Space.xs), color = Over.text, style = Type.label)
    }
  }
}

@Composable
internal fun ClockAndBattery() {
  val context = LocalContext.current
  val life = LocalLifecycleOwner.current.lifecycle
  val now by produceState("") {
    life.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        val battery = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        value = DateFormat.getTimeFormat(context).format(Date()) + if (battery in 0..100) "   $battery%" else ""
        delay(10_000)
      }
    }
  }
  Text(now, color = Over.text, style = Type.label.atMost(1.3f).strong.onVideo, maxLines = 1)
}

/** One button or more, in one piece of glass. */
@Composable
internal fun OnGlass(modifier: Modifier = Modifier, high: Dp = Size.touch, arrangement: Arrangement.Horizontal = Arrangement.Start, content: @Composable RowScope.() -> Unit) =
  Row(modifier.height(high).pane(), arrangement, Alignment.CenterVertically, content)

/** The way out, and where else the video can go: to a TV, into a small window, or the other way round. */
@Composable
internal fun TopRow(stands: Boolean, video: Video?, float: (() -> Unit)?, clock: Boolean, kids: Boolean, onClose: () -> Unit, onRotate: () -> Unit) {
  val context = LocalContext.current
  Row(
    Modifier.fillMaxWidth().solid().keepsClear(if (stands) Space.l else Space.xl).padding(top = if (stands) Space.m else Space.l),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
  ) {
    OnGlass { Tap(if (stands) Glyphs.Down else Glyphs.Close, tr("Back"), tint = Over.text, onClick = onClose) }
    Spacer(Modifier.weight(1f))
    if (clock) ClockAndBattery()
    OnGlass {
      if (!kids && video?.hidden == false) Tap(Glyphs.Cast, tr("Play on a TV"), tint = Over.text) { context.startActivity(MainActivity.tv(context, video)) }
      if (!kids && float != null) Tap(Glyphs.Float, tr("Float"), tint = Over.text, onClick = float)
      Tap(Glyphs.Rotate, tr("Rotate"), tint = Over.text, onClick = onRotate)
    }
  }
}

/** The film, or the show, and below it the episode and the chapter. A tap on it shows all chapters. */
@Composable
internal fun Title(video: Video?, chapter: String?, large: Boolean, modifier: Modifier = Modifier, onChapter: () -> Unit) {
  val tidy = video?.tidy
  val episode = tidy?.isEpisode == true && tidy.title.isNotEmpty()
  val name = (if (episode) tidy?.title else video?.title).orEmpty()
  val where = listOfNotNull(tidy?.number?.takeIf { episode }, chapter).listed().ifEmpty { video?.folder.orEmpty() }
  Column(
    modifier.then(if (chapter != null) Modifier.gives(label = tr("All chapters"), onClick = onChapter) else Modifier).semantics(mergeDescendants = true) { },
    verticalArrangement = Arrangement.spacedBy(Space.xs),
  ) {
    if (large) {
      // The name of a file may be anything, and a long one in large letters would be a wall
      Text(name, color = Over.text, style = if (name.length > LONG) Type.title.atMost(1.3f) else Type.display.atMost(1.2f), maxLines = 2, overflow = TextOverflow.Ellipsis)
      if (where.isNotEmpty()) Text(where, color = colours.muted, style = Type.label.atMost(1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else {
      Text(name, color = Over.text, style = Type.title.atMost(1.3f).onVideo, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (where.isNotEmpty()) Text(where, color = Over.muted, style = Type.label.atMost(1.3f).onVideo, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

private const val LONG = 32

/** What one can do in the middle of a video, and at its sides the videos before and after. */
internal class Goings(val paused: Boolean, val ended: Boolean, val loaded: Boolean, val seconds: Int, val onPrevious: (() -> Unit)?, val onNext: (() -> Unit)?, val several: Boolean, val onSkip: (Int) -> Unit, val onToggle: () -> Unit) {
  /** While a video opens it is on its way to play. */
  private val rests get() = paused && loaded
  val icon: ImageVector get() = if (ended) Glyphs.Replay else if (rests) Glyphs.Play else Glyphs.Pause
  val name: String get() = if (ended) tr("Play again") else if (rests) tr("Play") else tr("Pause")
}

/** On a video that is [room] wide. */
@Composable
internal fun Orbs(goes: Goings, room: Dp) {
  val some = if (goes.several) 4 else 2
  fun gap(jump: Dp) = (room - Space.l * 2 - Size.orbLarge - jump * 2 - if (goes.several) Size.touch * 2 else Dp.Hairline) / some
  val jump = if (gap(Size.orb) < Space.s) Size.button else Size.orb
  val haptic = LocalHapticFeedback.current
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap(jump).coerceIn(Space.xs, Space.xxl))) {
    if (goes.several) Beside(Glyphs.Previous, tr("Previous video"), goes.onPrevious)
    Jump(Glyphs.back(goes.seconds), goes.seconds, tr("Back {0} seconds", goes.seconds), Modifier.size(jump).pane(), Size.iconLarge) { goes.onSkip(-1) }
    // Its place stays while the video opens
    if (goes.loaded) Box(
      Modifier.magnetic().gives {
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        goes.onToggle()
      }.size(Size.orbLarge).pane(),
      contentAlignment = Alignment.Center,
    ) { Icon(goes.icon, goes.name, Modifier.size(Size.iconPlay), tint = Over.text) } else Spacer(Modifier.size(Size.orbLarge))
    Jump(Glyphs.on(goes.seconds), goes.seconds, tr("On {0} seconds", goes.seconds), Modifier.size(jump).pane(), Size.iconLarge) { goes.onSkip(1) }
    if (goes.several) Beside(Glyphs.Next, tr("Next video"), goes.onNext)
  }
}

/** Its place stays when there is nothing before or after, so that the play button stays in the middle. */
@Composable
private fun Beside(icon: ImageVector, text: String, onClick: (() -> Unit)?) {
  if (onClick != null) OnGlass { Tap(icon, text, tint = Over.text, onClick = onClick) } else Spacer(Modifier.size(Size.touch))
}

/** The same below a picture, from one side to the other. */
@Composable
internal fun Keys(goes: Goings, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
  @Composable
  fun Other(icon: ImageVector, text: String, onClick: (() -> Unit)?) {
    Box(Modifier.size(Size.touch), contentAlignment = Alignment.Center) { if (onClick != null) Tap(icon, text, tint = Over.text, onClick = onClick) }
  }
  Other(Glyphs.Previous, tr("Previous video"), goes.onPrevious)
  Jump(Glyphs.back(goes.seconds), goes.seconds, tr("Back {0} seconds", goes.seconds), Modifier.size(Size.orb), Size.skip) { goes.onSkip(-1) }
  PlayButton(goes.icon, goes.name, size = Size.playUp, onClick = goes.onToggle)
  Jump(Glyphs.on(goes.seconds), goes.seconds, tr("On {0} seconds", goes.seconds), Modifier.size(Size.orb), Size.skip) { goes.onSkip(1) }
  Other(Glyphs.Next, tr("Next video"), goes.onNext)
}

@Composable
private fun Jump(icon: ImageVector, seconds: Int, text: String, modifier: Modifier, size: Dp, onClick: () -> Unit) {
  val haptic = LocalHapticFeedback.current
  Column(
    Modifier.magnetic().gives {
      haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
      onClick()
    }.then(modifier).semantics(mergeDescendants = true) { contentDescription = text },
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
  ) {
    // Most of them have the number in them
    val numbered = icon != Glyphs.Rewind && icon != Glyphs.Forward
    Icon(icon, null, Modifier.size(if (numbered) size else Size.icon), tint = Over.text)
    if (!numbered) Text(tr("{0} s", seconds), Modifier.clearAndSetSemantics { }, color = Over.text, style = Type.caption.atMost(1f).strong, maxLines = 1)
  }
}

/** A time that runs. Only it is made anew for each second, and from the beginning it has the room that the [longest] one needs. */
@Composable
internal fun Time(longest: String, atEnd: Boolean, modifier: Modifier = Modifier, ink: Color = Over.text, now: () -> String) {
  val ask by rememberUpdatedState(now)
  val text by remember { derivedStateOf { ask() } }
  val style = Type.label.atMost(1.3f).strong
  Box(modifier, contentAlignment = if (atEnd) Alignment.CenterEnd else Alignment.CenterStart) {
    Text(longest, Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics { }, style = style, maxLines = 1)
    Text(text, color = ink, style = style, maxLines = 1)
  }
}

/** The time at the end of a line. A tap turns what is left into the whole length, and back. */
@Composable
internal fun Whole(longest: String, modifier: Modifier = Modifier, ink: Color = Over.text, onSwitch: () -> Unit, now: () -> String) = Box(
  modifier.clip(Radius.play).clickable(onClickLabel = tr("Switch between remaining time and length"), role = Role.Button, onClick = onSwitch).heightIn(min = Size.touch), contentAlignment = Alignment.CenterEnd,
) { Time(longest, true, ink = ink, now = now) }

/**
 * At the bottom of a video: its name, the buttons, and the line in a piece of glass. Where the video is narrow they lie below each other. While
 * a finger looks for a place, the line is [alone].
 */
@Composable
internal fun Foot(narrow: Boolean, alone: Boolean, modifier: Modifier, title: @Composable (Modifier) -> Unit, tools: (@Composable RowScope.() -> Unit)?, line: @Composable RowScope.() -> Unit) {
  val there by animateFloatAsState(if (alone) 0f else 1f, tween(if (alone) Motion.QUICK else Motion.NORMAL), label = "others")
  Column(modifier.fillMaxWidth().solid().keepsClear(if (narrow) Space.l else Space.xl).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
    Row(Modifier.fillMaxWidth().graphicsLayer { alpha = there }, Arrangement.spacedBy(Space.l), Alignment.Bottom) {
      title(Modifier.weight(1f).padding(start = Space.xs))
      if (!narrow && tools != null) OnGlass(content = tools)
    }
    Row(Modifier.fillMaxWidth().height(Size.touch).pane().padding(horizontal = Space.l + Space.xs), Arrangement.spacedBy(Space.l), Alignment.CenterVertically, line)
    if (narrow && tools != null) OnGlass(Modifier.graphicsLayer { alpha = there }.fillMaxWidth(), Size.dock, Arrangement.SpaceAround, tools)
  }
}

/** Below the picture of a page. What is left of its height lies between the parts, and most of it above the last one. */
@Composable
internal fun Under(high: Dp, alone: Boolean, modifier: Modifier, title: @Composable () -> Unit, line: @Composable ColumnScope.() -> Unit, keys: @Composable () -> Unit, tools: (@Composable RowScope.() -> Unit)?) {
  val there by animateFloatAsState(if (alone) 0f else 1f, tween(if (alone) Motion.QUICK else Motion.NORMAL), label = "others")
  Box(modifier.fillMaxWidth().height(high).solid(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = Size.sheet).fillMaxWidth()) {
      Spacer(Modifier.weight(1f))
      Box(Modifier.fillMaxWidth().padding(horizontal = Space.xl).graphicsLayer { alpha = there }) { title() }
      Spacer(Modifier.weight(1f))
      Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), content = line)
      Spacer(Modifier.weight(1f))
      Box(Modifier.fillMaxWidth().padding(horizontal = Space.xl)) { keys() }
      Spacer(Modifier.weight(2f))
      if (tools != null) Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l).height(Size.dock).pane(colours.raised), Arrangement.SpaceAround, Alignment.CenterVertically, tools,
      )
      Spacer(Modifier.height(Space.l))
    }
  }
}

/** The times below the line of a page, closer to it than its fingertip's room would allow. */
@Composable
internal fun Ends(content: @Composable RowScope.() -> Unit) =
  Row(Modifier.fillMaxWidth().height(Space.xl).offset(y = -Space.s), Arrangement.SpaceBetween, Alignment.CenterVertically, content)

/** A favourite, where the list of them isn't a secret to keep. */
@Composable
internal fun Likes(video: Video?) {
  if (video == null || video.hidden) return
  val hearts by App.app.hearts.flow.collectAsState()
  Box(Modifier.pane(colours.raised)) { Heart(video.key in hearts, rest = Over.text) { App.app.heart(video) } }
}

/** One of the buttons at the bottom. [word] stands in place of the sign, such as the speed. */
@Composable
internal fun Act(icon: ImageVector, says: String, on: Boolean = false, word: String? = null, onClick: () -> Unit) {
  val ink = if (on) colours.accent else Over.text
  if (word == null) return Tap(icon, says, tint = ink, onClick = onClick)
  Box(
    Modifier.magnetic().size(Size.touch).clip(Radius.play).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = "$says, $word" },
    contentAlignment = Alignment.Center,
  ) { Text(word, Modifier.clearAndSetSemantics { }, color = ink, style = Type.label.atMost(1f).strong, maxLines = 1) }
}

/** What everybody looks for while watching, then what one picked in the settings, and the way to everything else. Where there is no room, those that one picked make way. */
@Composable
internal fun Tools(player: Player, doings: Doings, room: Dp, onOpen: (Panel) -> Unit, onTouch: () -> Unit) {
  val queue by player.queue.collectAsState()
  val most = (room / Size.touch).toInt() - if (queue.size > 1) 4 else 3
  Act(Glyphs.Subtitles, tr("Subtitles")) { onOpen(Panel.SUBTITLES) }
  Act(Glyphs.Sound, tr("Sound")) { onOpen(Panel.SOUND) }
  Shortcuts(player, doings, most.coerceIn(0, MOST_SHORTCUTS), onOpen, onTouch)
  if (queue.size > 1) Act(Glyphs.Queue, tr("Up next")) { onOpen(Panel.QUEUE) }
  Act(Glyphs.Options, tr("More")) { onOpen(Panel.MORE) }
}

@Composable
private fun Shortcuts(player: Player, doings: Doings, most: Int, onOpen: (Panel) -> Unit, onTouch: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsState()
  val video by player.video.collectAsState()
  val soundOnly by player.soundOnly.collectAsState()
  val speed by player.speed.collectAsState()
  val sleep by player.sleep.collectAsState()
  val loop by player.loop.collectAsState()
  val hearts by App.app.hearts.flow.collectAsState()
  settings.shortcuts
    .filter(SHORTCUTS::contains)
    .filter { it != Shortcut.SNAPSHOT || (video?.hidden != true && !soundOnly) }
    // The list of favourites isn't locked
    .filter { it != Shortcut.FAVOURITE || video?.hidden != true }
    .take(most).forEach { one ->
      val on = when (one) {
        Shortcut.SPEED -> speed != 1.0
        Shortcut.FILL -> doings.filled
        Shortcut.SOUND_ONLY -> soundOnly
        Shortcut.SLEEP -> sleep != null
        Shortcut.REPEAT -> loop != Player.Loop()
        Shortcut.PICTURE -> settings.picture != PictureLook()
        Shortcut.EQUALIZER -> settings.equalizer.any { it != 0 }
        Shortcut.FAVOURITE -> video?.key in hearts
        else -> false
      }
      Act(iconOf(one), nameOf(one), on, if (one == Shortcut.SPEED && on) times(speed) else null) {
        onTouch()
        when (one) {
          Shortcut.SPEED -> onOpen(Panel.SPEED)
          Shortcut.FILL -> doings.fill()
          Shortcut.LOCK -> doings.lock()
          Shortcut.ROTATE -> doings.rotate()
          Shortcut.FLOAT -> doings.float?.invoke()
          Shortcut.SNAPSHOT -> snapshot(player)
          Shortcut.SOUND_ONLY -> player.setSoundOnly(!soundOnly)
          Shortcut.SLEEP -> onOpen(Panel.SLEEP)
          Shortcut.REPEAT -> onOpen(Panel.REPEAT)
          Shortcut.BOOKMARKS -> onOpen(Panel.MARKS)
          Shortcut.PICTURE -> onOpen(Panel.COLOURS)
          Shortcut.EQUALIZER -> onOpen(Panel.EQUALIZER)
          Shortcut.FAVOURITE -> video?.let(App.app::heart)
        }
      }
    }
}

/** Something short on top of the video. */
@Composable
internal fun Brief(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) = Row(
  (if (onClick != null) modifier.gives(onClick = onClick) else modifier).pane().heightIn(min = Size.touch).padding(horizontal = Space.l + Space.xs, vertical = Space.s),
  Arrangement.spacedBy(Space.m), Alignment.CenterVertically, content,
)

/** What is shown for a moment because of a gesture. */
internal sealed interface Sign {
  data class Level(val icon: ImageVector, val part: Float) : Sign
  data class Skipped(val side: Int, val seconds: Int) : Sign
  data class Zoomed(val zoom: Float) : Sign
}

/** [now] is asked here, and not by the whole player: it changes with every step of a finger. */
@Composable
internal fun BoxScope.Signs(now: () -> Sign?, faster: Double?, helping: Boolean, paged: Boolean) {
  val sign = now()
  // Kept while it goes
  val last = remember { arrayOfNulls<Sign>(1) }
  if (sign != null) last[0] = sign
  val shown = last[0]
  val above = Modifier.align(Alignment.TopCenter).then(if (paged) Modifier.padding(top = Space.l) else Modifier.keepsClear(Space.l).padding(top = Space.l))
  val comes = appear + scaleIn(Motion.settle(), 0.9f)
  val goes = vanish + scaleOut(tween(Motion.QUICK), 0.95f)
  AnimatedVisibility(sign is Sign.Level || sign is Sign.Zoomed, above, comes, goes) {
    if (shown is Sign.Level) Brief {
      Icon(shown.icon, null, Modifier.size(Size.icon), tint = Over.text)
      val loud = colours.error
      Spacer(
        Modifier.width(Size.level).height(Size.lineUp).drawBehind {
          val round = CornerRadius(size.height / 2)
          fun far(part: Float) = Area((size.width * part.coerceIn(0f, 1f)).coerceAtLeast(size.height), size.height)
          drawRoundRect(Over.rest, cornerRadius = round)
          if (shown.part > 0f) drawRoundRect(Over.text, size = far(shown.part), cornerRadius = round)
          // Louder than the phone goes by itself
          if (shown.part > 1f) drawRoundRect(loud, size = far(shown.part - 1f), cornerRadius = round)
        },
      )
      Time("200", true) { "${(shown.part * 100).roundToInt()}" }
    } else if (shown is Sign.Zoomed) Brief {
      Icon(Glyphs.Fill, null, Modifier.size(Size.icon), tint = Over.text)
      Text(times((shown.zoom * 10).roundToInt() / 10.0), color = Over.text, style = Type.label.strong)
    }
  }
  listOf(-1, 1).forEach { side ->
    AnimatedVisibility(sign is Sign.Skipped && sign.side == side, Modifier.align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd).keepsClear(Size.touch), comes, goes) {
      if (shown is Sign.Skipped) Brief {
        Icon(if (side < 0) Glyphs.Rewind else Glyphs.Forward, null, Modifier.size(Size.icon), tint = Over.text)
        Text(tr("{0} s", shown.seconds), color = Over.text, style = Type.title)
      }
    }
  }
  val speed = remember { arrayOfNulls<Double>(1) }
  if (faster != null || helping) speed[0] = faster
  AnimatedVisibility(sign == null && (faster != null || helping), above, comes, goes) {
    Brief {
      val fast = speed[0]
      Icon(if (fast != null) Glyphs.Forward else Glyphs.Subtitles, null, Modifier.size(Size.icon), tint = Over.text)
      Text(if (fast != null) tr("{0} while you hold", times(fast)) else tr("Subtitles for this part"), color = Over.text, style = Type.label.strong)
    }
  }
}
