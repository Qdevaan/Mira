package com.mira.player.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.positionChanged
import com.mira.player.ui.Size
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What a finger on the video can mean. The amounts are parts of the screen's height or width. */
interface Touches {
  /** With a mouse it is a click, and that means what it does on a computer. */
  fun tap(mouse: Boolean)

  /** -1 on the left, 1 on the right, 0 in the middle. Again and again with each tap that follows quickly. */
  fun doubleTap(side: Int, mouse: Boolean)
  fun hold(on: Boolean)
  fun brighter(by: Float)
  fun louder(by: Float)
  fun move(by: Float)
  fun moved()
  fun zoom(by: Float, shift: Offset)
  fun lifted()

  /** It was the first of two fingers after all: whatever it has done until now wasn't meant. */
  fun undo()

  /** Larger than the screen: then one finger moves the picture, as it does with a photo. */
  val zoomed: Boolean

  /** A mouse moves over the video, turns its wheel, or asks for the menu. */
  fun hover()
  fun wheel(by: Float)
  fun menu()
}

private enum class Doing { NOTHING_YET, HOLDING, BRIGHTNESS, VOLUME, MOVING, PUSHING, ZOOMING, LEFT_ALONE }

private const val BETWEEN_TAPS_MS = 280L

/** Two fingers never land at the same moment. Only after this time one finger is one finger. */
private const val SECOND_FINGER_MS = 90L

/** So much more to the side than up or down has it to be to move through the video. */
private const val PLAINLY = 1.5f

/** Along these edges a swipe belongs to Android. */
private val EDGE = Size.edge

/** What a mouse does without a button. Only watches, except for the wheel. */
internal suspend fun PointerInputScope.mouse(on: () -> Touches) = awaitPointerEventScope {
  while (true) {
    val event = awaitPointerEvent()
    val one = event.changes.firstOrNull { it.type == PointerType.Mouse && !it.isConsumed } ?: continue
    when (event.type) {
      PointerEventType.Move -> if (!one.pressed) on().hover()
      PointerEventType.Scroll -> {
        on().wheel(-one.scrollDelta.y)
        one.consume()
      }
    }
  }
}

internal suspend fun PointerInputScope.videoTouches(on: () -> Touches) = coroutineScope {
  var lastTap = 0L
  var lastSide = 9
  var alone: Job? = null

  awaitEachGesture {
    val down = awaitFirstDown()
    // Another finger is busy with something else, such as the timeline
    if (currentEvent.changes.any { it.pressed && it.id != down.id && it.isConsumed }) return@awaitEachGesture
    val mouse = down.type == PointerType.Mouse
    if (mouse && currentEvent.buttons.isSecondaryPressed) {
      down.consume()
      return@awaitEachGesture on().menu()
    }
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

    fun decide(position: Offset): Doing {
      val aside = abs(position.x - start.x)
      val along = abs(position.y - start.y)
      return when {
        !inside -> Doing.LEFT_ALONE
        on().zoomed -> Doing.PUSHING
        // To the side takes more, because it goes somewhere else in the video
        aside > along * PLAINLY -> if (aside > slop * 2) Doing.MOVING else Doing.NOTHING_YET
        along <= aside -> Doing.NOTHING_YET
        start.x < size.width * 0.45f -> Doing.BRIGHTNESS
        start.x > size.width * 0.55f -> Doing.VOLUME
        else -> Doing.LEFT_ALONE
      }
    }

    while (true) {
      val event = awaitPointerEvent()
      val fingers = event.changes.filter { it.pressed }
      if (fingers.isEmpty()) break
      if (fingers.size >= 2) {
        // Two fingers always mean the size, whatever the first one had begun
        if (doing != Doing.ZOOMING) {
          holding.cancel()
          if (doing != Doing.NOTHING_YET) on().undo()
          doing = Doing.ZOOMING
        } else {
          val before = (fingers[0].previousPosition - fingers[1].previousPosition).getDistance()
          val now = (fingers[0].position - fingers[1].position).getDistance()
          val shift = (fingers[0].position + fingers[1].position - fingers[0].previousPosition - fingers[1].previousPosition) / 2f
          if (before > 0) on().zoom(now / before, Offset(shift.x / size.width, shift.y / size.height))
        }
        fingers.forEach { it.consume() }
        continue
      }
      val finger = fingers[0]
      val position = finger.position
      if (doing == Doing.NOTHING_YET && (position - start).getDistance() > slop) {
        holding.cancel()
        if (finger.uptimeMillis - down.uptimeMillis >= SECOND_FINGER_MS) doing = decide(position)
        // Without the way it took to be sure
        last = position
      }
      when (doing) {
        Doing.BRIGHTNESS -> on().brighter((last.y - position.y) / size.height)
        Doing.VOLUME -> on().louder((last.y - position.y) / size.height)
        Doing.MOVING -> on().move((position.x - last.x) / size.width)
        Doing.PUSHING -> on().zoom(1f, Offset((position.x - last.x) / size.width, (position.y - last.y) / size.height))
        else -> Unit
      }
      last = position
      if (finger.positionChanged()) finger.consume()
    }

    holding.cancel()
    when (doing) {
      Doing.HOLDING -> on().hold(false)
      Doing.MOVING -> on().moved()
      Doing.NOTHING_YET -> if ((last - start).getDistance() > slop) {
        // Flicked, and gone before it was clear that no second finger would come
        if (decide(last) == Doing.MOVING) {
          on().move((last.x - start.x) / size.width)
          on().moved()
        }
      } else {
        val now = System.currentTimeMillis()
        val side = if (start.x < size.width * 0.36f) -1 else if (start.x > size.width * 0.64f) 1 else 0
        if (now - lastTap < BETWEEN_TAPS_MS && side == lastSide) {
          alone?.cancel()
          on().doubleTap(side, mouse)
        } else {
          alone?.cancel()
          alone = launch {
            delay(BETWEEN_TAPS_MS)
            on().tap(mouse)
          }
        }
        lastTap = now
        lastSide = side
      }
      else -> on().lifted()
    }
  }
}
