package com.mira.player.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch

/** Lets a sheet go down first, and does then what one asked for. */
typealias Leave = (() -> Unit) -> Unit

/**
 * Comes from below, as wide as the screen and down to its edge. It goes with a pull, a tap beside it, or the way back. [title] is empty where
 * the first thing in it says what it is about. [foot] stays where it is while the rest scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClose: () -> Unit, foot: (@Composable (Leave) -> Unit)? = null, content: @Composable ColumnScope.(Leave) -> Unit) {
  val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  val leave: Leave = { then -> scope.launch { state.hide() }.invokeOnCompletion { then() } }
  val palette = colours
  ModalBottomSheet(
    onClose, sheetState = state, sheetMaxWidth = Size.sheet, shape = RectangleShape, containerColor = Color.Transparent, contentColor = palette.text, tonalElevation = Dp.Hairline, scrimColor = Over.shade,
    dragHandle = null, contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) },
  ) {
    Seamless()
    Column(
      Modifier.fillMaxWidth().fluid().risen().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
    ) {
      Grip()
      if (title.isNotEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = Size.touch).padding(horizontal = Space.l).padding(bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
      }
      CompositionLocalProvider(LocalEdge provides Space.l, LocalFlat provides true) {
        content(leave)
        if (foot != null) Box(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.m)) { foot(leave) }
      }
      Spacer(Modifier.height(Space.l))
    }
  }
}

/** Android lays a shade of its own behind the three buttons at the bottom. In a sheet that would be a seam. */
@Composable
private fun Seamless() {
  val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
  if (Build.VERSION.SDK_INT >= 29) SideEffect { window.isNavigationBarContrastEnforced = false }
}

/** What comes up from the lower edge: round above, and with the light on that edge only. */
@Composable
internal fun Modifier.risen(ground: Color = colours.sheet): Modifier {
  val bright = colours.bright
  return clip(Radius.sheet).background(ground).drawWithContent {
    drawContent()
    val hair = Size.hair.toPx()
    val round = Corner.sheet.toPx()
    clipRect(bottom = round) { drawRoundRect(Fade.ends(bright, round), Offset(hair / 2, hair / 2), Area(size.width - hair, size.height + round), CornerRadius(round - hair / 2), alpha = 0.5f, style = Stroke(hair)) }
  }
}

/** Says that one can pull here. */
@Composable
internal fun Grip() = Box(Modifier.fillMaxWidth().padding(top = Space.s, bottom = Space.m), contentAlignment = Alignment.Center) {
  Spacer(Modifier.size(Size.grip, Size.progress).background(colours.faint, Radius.play))
}
