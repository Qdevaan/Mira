package com.mira.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Something short that Mira says in passing, with at most one thing one can do about it. */
@Immutable
class Notice(val text: String, val icon: ImageVector, val action: String?, val onAction: () -> Unit)

/** Mira's own words in Mira's own look, and not those grey ones of Android. Only the last one counts. */
object Notices {
  private val _now = MutableStateFlow<Notice?>(null)
  val now = _now.asStateFlow()

  fun say(text: String, icon: ImageVector = Glyphs.Check, action: String? = null, onAction: () -> Unit = {}) {
    _now.value = Notice(text, icon, action, onAction)
  }

  /** Something that didn't work. */
  fun wrong(text: String) = say(text, Glyphs.Error)

  fun forget(one: Notice) {
    _now.compareAndSet(one, null)
  }
}

private const val BRIEF_MS = 3_000L
private const val LONGER_MS = 6_000L

/** For each letter, so that there is time to read all of it. */
private const val READING_MS = 60L

/** Where they come up, and what they stand on: glass on a page, and something darker on a video. They go by themselves, or with a pull. */
@Composable
internal fun NoticePlace(modifier: Modifier, ground: @Composable () -> Modifier) {
  val notice by Notices.now.collectAsStateWithLifecycle()
  val helped = LocalAccessibilityManager.current
  LaunchedEffect(notice) {
    val one = notice ?: return@LaunchedEffect
    val usual = maxOf(if (one.action != null) LONGER_MS else BRIEF_MS, one.text.length * READING_MS)
    delay(helped?.calculateRecommendedTimeoutMillis(usual, containsIcons = true, containsText = true, containsControls = one.action != null) ?: usual)
    Notices.forget(one)
  }
  AnimatedContent(
    notice, modifier, contentAlignment = Alignment.BottomCenter, label = "notice",
    transitionSpec = {
      (slideInVertically(Motion.settle()) { it } + fadeIn(tween(Motion.NORMAL))) togetherWith (slideOutVertically(Motion.settle()) { it / 2 } + fadeOut(tween(Motion.QUICK))) using SizeTransform(clip = false)
    },
  ) { one ->
    if (one != null) Row(
      ground().widthIn(max = Size.dockWide).heightIn(min = Size.touch).pointerInput(one) {
        var far = 0f
        detectVerticalDragGestures(onDragStart = { far = 0f }) { _, by ->
          far += by
          if (far > Space.l.toPx()) Notices.forget(one)
        }
      }.semantics { liveRegion = LiveRegionMode.Polite }.padding(start = Space.l, end = if (one.action != null) Space.xs else Space.l + Space.xs),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
      Icon(one.icon, null, Modifier.size(Size.iconSmall), tint = colours.text)
      Text(one.text, Modifier.weight(1f, fill = false).padding(vertical = Space.m), color = colours.text, style = Type.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
      if (one.action != null) Quiet(one.action, ink = colours.word) {
        Notices.forget(one)
        one.onAction()
      }
    }
  }
}
