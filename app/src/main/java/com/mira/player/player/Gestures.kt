package com.mira.player.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import com.mira.player.ui.Size
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What a finger on the video can mean. The amounts are parts of the screen's height or width. */
interface Touches {
  fun tap()

  /** -1 on the left, 1 on the right, 0 in the middle. Again and again with each tap that follows quickly. */
  fun doubleTap(side: Int)
  fun hold(on: Boolean)
  fun brighter(by: Float)
  fun louder(by: Float)
  fun move(by: Float)
  fun moved()
  fun zoom(by: Float, shift: Offset)
  fun lifted()
}

private enum class Doing { NOTHING_YET, HOLDING, BRIGHTNESS, VOLUME, MOVING, ZOOMING, LEFT_ALONE }

private const val BETWEEN_TAPS_MS = 280L

/** Along these edges a swipe belongs to Android. */
private val EDGE = Size.edge

internal suspend fun PointerInputScope.videoTouches(on: () -> Touches) = coroutineScope {
  var lastTap = 0L
  var lastSide = 9
  var alone: Job? = null

  awaitEachGesture {
    val down = awaitFirstDown()
    val start = down.position
    val slop = viewConfiguration.touchSlop * 1.3f
    val edge = EDGE.toPx()
    val inside = start.y > edge && start.y < size.height - edge && start.x > edge / 2 && start.x < size.width - edge / 2
    var doing = Doing.NOTHING_YET
    var last = start
    val holding = launch {
      delay(viewConfiguration.longPressTimeoutMillis)
      if (doing == Doing.NOTHING_YET) {
        doing = Doing.HOLDING
        on().hold(true)
      }
    }

    while (true) {
      val event = awaitPointerEvent()
      val fingers = event.changes.filter { it.pressed }
      if (fingers.isEmpty()) break
      if (fingers.size >= 2) {
        if (doing == Doing.NOTHING_YET || doing == Doing.ZOOMING) {
          holding.cancel()
          val before = (fingers[0].previousPosition - fingers[1].previousPosition).getDistance()
          val now = (fingers[0].position - fingers[1].position).getDistance()
          val shift = (fingers[0].position + fingers[1].position - fingers[0].previousPosition - fingers[1].previousPosition) / 2f
          // The second finger has only just come down
          if (doing == Doing.ZOOMING && before > 0) {
            on().zoom(now / before, Offset(shift.x / size.width, shift.y / size.height))
          }
          doing = Doing.ZOOMING
          fingers.forEach { it.consume() }
        }
        continue
      }
      val finger = fingers[0]
      val position = finger.position
      if (doing == Doing.NOTHING_YET && (position - start).getDistance() > slop) {
        holding.cancel()
        doing = when {
          !inside -> Doing.LEFT_ALONE
          abs(position.x - start.x) > abs(position.y - start.y) -> Doing.MOVING
          start.x < size.width * 0.45f -> Doing.BRIGHTNESS
          start.x > size.width * 0.55f -> Doing.VOLUME
          else -> Doing.LEFT_ALONE
        }
        // Without the way it took to be sure
        last = position
      }
      when (doing) {
        Doing.BRIGHTNESS -> on().brighter((last.y - position.y) / size.height)
        Doing.VOLUME -> on().louder((last.y - position.y) / size.height)
        Doing.MOVING -> on().move((position.x - last.x) / size.width)
        else -> Unit
      }
      last = position
      if (finger.positionChanged()) finger.consume()
    }

    holding.cancel()
    when (doing) {
      Doing.HOLDING -> on().hold(false)
      Doing.MOVING -> on().moved()
      Doing.NOTHING_YET -> {
        val now = System.currentTimeMillis()
        val side = if (start.x < size.width * 0.36f) -1 else if (start.x > size.width * 0.64f) 1 else 0
        if (now - lastTap < BETWEEN_TAPS_MS && side == lastSide) {
          alone?.cancel()
          on().doubleTap(side)
        } else {
          alone?.cancel()
          alone = launch {
            delay(BETWEEN_TAPS_MS)
            on().tap()
          }
        }
        lastTap = now
        lastSide = side
      }
      else -> on().lifted()
    }
  }
}
