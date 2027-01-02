package com.mira.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.data.Settings
import com.mira.player.tr


/** One thing that a finger can do on a part of the video. */
private class Move(val icon: ImageVector, val name: String, val on: Boolean, val turn: (Settings) -> Settings)

/**
 * The screen of the player with what each part of it does, on the film one watched last. A tap turns a gesture on or off, right where it is
 * made. [onChange] is null where it only explains, as over a video. Left is left here too, where one reads from the right.
 */
@Composable
internal fun GestureSketch(settings: Settings, modifier: Modifier = Modifier, onChange: (((Settings) -> Settings) -> Unit)? = null) {
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Zones(settings, modifier, onChange) }
}

@Composable
private fun Zones(settings: Settings, modifier: Modifier, onChange: (((Settings) -> Settings) -> Unit)?) {
  val brighter = Move(Glyphs.Brightness, tr("Up and down: brightness"), settings.swipeLevels) { it.copy(swipeLevels = !it.swipeLevels) }
  val louder = Move(Glyphs.Volume, tr("Up and down: volume"), settings.swipeLevels) { it.copy(swipeLevels = !it.swipeLevels) }
  // On two lines, the first says what the finger does and the second what comes of it
  val skips = tr("Double tap: {0} s", settings.skipSeconds).split(": ").joinToString(": ") { it.replace(' ', '\u00A0') }
  fun skip(on: Boolean) = Move(if (on) Glyphs.Forward else Glyphs.Rewind, skips, settings.doubleTap) { it.copy(doubleTap = !it.doubleTap) }
  val film by Film.shown.collectAsStateWithLifecycle()
  Box(modifier.fillMaxWidth().clip(Radius.control).background(Over.ground)) {
    if (onChange != null) film?.let { Still(it, Modifier.matchParentSize(), cut = Cut.TALL, corner = Corner.control) }
    Column(Modifier.fillMaxWidth().background(Over.bar).padding(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
      Row(Modifier.fillMaxWidth().height(Size.sketch), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Zone(listOf(if (settings.swapSides) louder else brighter, skip(false)), onChange)
        Zone(
          listOf(
            Move(Glyphs.Fill, tr("Two fingers: zoom"), settings.pinch) { it.copy(pinch = !it.pinch) },
            Move(Glyphs.Speed, tr("Hold: {0}", times(settings.holdSpeed.takeIf { it > 0 } ?: 2.0)), settings.holdSpeed > 0) { it.copy(holdSpeed = if (it.holdSpeed > 0) 0.0 else 2.0) },
          ),
          onChange,
        )
        Zone(listOf(if (settings.swapSides) brighter else louder, skip(true)), onChange)
      }
      Row(Modifier.fillMaxWidth().height(Size.rowTall)) {
        Zone(listOf(Move(Glyphs.Swipe, tr("Left and right: move through the video"), settings.swipeSeek) { it.copy(swipeSeek = !it.swipeSeek) }), onChange)
      }
    }
  }
}

@Composable
private fun RowScope.Zone(moves: List<Move>, onChange: (((Settings) -> Settings) -> Unit)?) {
  Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
    moves.forEach { move ->
      val ground by animateColorAsState(if (move.on) Over.rim else Over.button, tween(Motion.QUICK), label = "zone")
      Column(
        Modifier.weight(1f).fillMaxWidth().clip(Radius.art).background(ground)
          .then(if (onChange != null) Modifier.toggleable(move.on, interactionSource = null, indication = Gives, role = Role.Switch) { onChange(move.turn) } else Modifier).padding(Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically),
      ) {
        val ink = if (move.on) Over.text else Over.muted.copy(alpha = OFF)
        Icon(move.icon, null, Modifier.size(Size.icon), tint = ink)
        Text(move.name, color = ink, style = Type.caption.atMost(1.15f).even, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/** Still readable, but plainly not on. */
private const val OFF = 0.66f
