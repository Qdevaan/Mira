package com.mira.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.mira.player.tr
import kotlinx.coroutines.launch

/** Lets a sheet go down first, and does then what one asked for. */
typealias Leave = (() -> Unit) -> Unit

/**
 * Comes from below and lies on the page, with a little of it left on each side. It goes with a pull, a tap beside it, the way back, or its
 * round button. [foot] stays where it is while the rest scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClose: () -> Unit, foot: (@Composable (Leave) -> Unit)? = null, content: @Composable ColumnScope.(Leave) -> Unit) {
  val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  val leave: Leave = { then -> scope.launch { state.hide() }.invokeOnCompletion { then() } }
  ModalBottomSheet(
    onClose, sheetState = state, sheetMaxWidth = Size.sheet, shape = RectangleShape, containerColor = Color.Transparent, contentColor = colours.text, tonalElevation = Dp.Hairline, scrimColor = Over.shade,
    dragHandle = null, contentWindowInsets = { WindowInsets.safeDrawing },
  ) {
    Column(Modifier.padding(Space.s).fillMaxWidth().clip(Radius.sheet).background(colours.background)) {
      Grip()
      Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = Space.m, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = Space.s).semantics { heading() }, style = Type.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Round(Glyphs.Close, tr("Close"), ground = colours.raised) { leave(onClose) }
      }
      CompositionLocalProvider(LocalEdge provides Space.m) {
        content(leave)
        if (foot != null) Box(Modifier.fillMaxWidth().padding(start = Space.m, end = Space.m, top = Space.m)) { foot(leave) }
      }
      Spacer(Modifier.height(Space.m))
    }
  }
}

/** Says that one can pull here. */
@Composable
internal fun Grip() = Box(Modifier.fillMaxWidth().padding(top = Space.m, bottom = Space.xs), contentAlignment = Alignment.Center) {
  Box(Modifier.size(Size.grip, Size.progress).background(colours.muted, Radius.play))
}
