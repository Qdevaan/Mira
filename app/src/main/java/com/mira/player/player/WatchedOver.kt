package com.mira.player.player

import com.mira.player.App
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Counts how long children have watched today, and ends it when the time is over. */
class WatchedOver(app: App, scope: CoroutineScope) {
  /** Null without a limit, and while no children are watching. */
  private val _leftMs = MutableStateFlow<Long?>(null)
  val leftMs = _leftMs.asStateFlow()

  init {
    scope.launch {
      app.settings.flow.map { it.kids.on }.distinctUntilChanged().collectLatest { on ->
        if (!on) _leftMs.value = null
        while (on) {
          val left = app.settings.now.kids.leftMs(today())
          _leftMs.value = left
          val player = app.running.value
          val watching = player != null && player.video.value != null && player.loaded.value && !player.paused.value
          if (watching && left == 0L) player?.setPaused(true)
          delay(STEP_MS)
          if (watching && left != 0L) app.settings.change { it.copy(kids = it.kids.watched(today(), STEP_MS)) }
        }
      }
    }
  }

  private companion object {
    const val STEP_MS = 5_000L

    fun today() = LocalDate.now().toEpochDay()
  }
}
