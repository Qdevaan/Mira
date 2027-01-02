package com.mira.player.player

import android.util.Log
import com.mira.player.App
import com.mira.player.data.Near
import com.mira.player.data.Seen
import com.mira.player.data.Tv
import com.mira.player.data.Video
import com.mira.player.data.Web
import com.mira.player.data.with
import com.mira.player.tr
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Plays a video on a television. The picture and the sound are there, and the phone is the remote control and hands over the file. */
class OnTv(private val app: App, private val scope: CoroutineScope) {
  class Showing(val tv: Tv, val video: Video)

  private val _showing = MutableStateFlow<Showing?>(null)
  val showing = _showing.asStateFlow()
  private val _paused = MutableStateFlow(false)
  val paused = _paused.asStateFlow()

  /** The TV is getting ready. */
  private val _waiting = MutableStateFlow(false)
  val waiting = _waiting.asStateFlow()
  private val _positionMs = MutableStateFlow(0L)
  val positionMs = _positionMs.asStateFlow()
  private val _durationMs = MutableStateFlow(0L)
  val durationMs = _durationMs.asStateFlow()

  /** From 0 to 100. Null if the TV doesn't say. */
  private val _loudness = MutableStateFlow<Int?>(null)
  val loudness = _loudness.asStateFlow()

  /** Why it ended, if nobody wanted it to. */
  private val _trouble = MutableStateFlow<String?>(null)
  val trouble = _trouble.asStateFlow()

  /** The video that one looks for a TV for. */
  val asked = MutableStateFlow<Video?>(null)

  /** Whether the page for it should come up, wherever one is. */
  val wanted = MutableStateFlow(false)

  fun ask(video: Video?) {
    asked.value = video
    _trouble.value = null
    wanted.value = true
  }

  // Looking for them

  private val _found = MutableStateFlow<List<Tv>>(emptyList())
  val found = _found.asStateFlow()
  private val _looking = MutableStateFlow(false)
  val looking = _looking.asStateFlow()

  /** The phone is in no network that a TV could be in as well. */
  private val _alone = MutableStateFlow(false)
  val alone = _alone.asStateFlow()
  private var search: Job? = null
  private var looks = 0

  /** Everywhere in the network, or only at one address. */
  fun look(to: String? = null) {
    search?.cancel()
    _looking.value = true
    val mine = ++looks
    search = scope.launch(Dispatchers.IO) {
      try {
        val found: (java.net.URL) -> Unit = { address ->
          launch {
            runCatching { Tv.at(address) }.onFailure { Log.i(TAG, "somebody at $address doesn't say who they are: $it") }.getOrNull()?.let { tv ->
              _found.value = (_found.value.filter { it.id != tv.id } + tv).sortedBy { it.name.lowercase() }
            }
          }
        }
        val host = Near.host()
        _alone.value = host == null
        if (to != null) Tv.call(null, to, onAnswer = found) else if (host != null) Tv.call(host, onAnswer = found)
      } catch (e: IOException) {
        Log.i(TAG, "nobody can be asked: $e")
      } finally {
        if (mine == looks) _looking.value = false
      }
    }
  }

  // Playing there

  private val near = Near(app)

  /** One after the other: a TV that gets two questions at once often answers none. */
  private val line = Dispatchers.IO.limitedParallelism(1)
  private var watching: Job? = null

  /** What the TV says right after one went somewhere is still about the old place. */
  @Volatile private var deafUntil = 0L

  fun show(tv: Tv, video: Video, fromMs: Long) {
    watching?.cancel()
    _trouble.value = null
    _paused.value = false
    _waiting.value = true
    _positionMs.value = fromMs
    _durationMs.value = video.durationMs
    _loudness.value = null
    _showing.value = Showing(tv, video)
    TvService.start(app)
    watching = scope.launch(line) {
      try {
        val address = if (Web.isWeb(video.address)) video.address else near.give(video)?.file ?: throw IOException("no network")
        // Some refuse a new one while the old one is still there
        runCatching { tv.stop() }
        tv.open(address, video.title, Near.kindOf(video.name), video.size)
        tv.play()
        Log.i(TAG, "${video.named} is on the TV")
        _loudness.value = tv.loudness()
        follow(tv, fromMs)
        remember()
        leave(null)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Tv.Refused) {
        Log.w(TAG, "the TV doesn't want ${video.named}", e)
        leave(tr("The TV can't play this video."))
      } catch (e: Exception) {
        Log.w(TAG, "the TV is gone", e)
        leave(tr("The TV no longer answers."))
      }
    }
  }

  /** Until it is over there. */
  private suspend fun follow(tv: Tv, fromMs: Long) {
    var goTo = fromMs.takeIf { it > 0 }
    var begun = false
    var lost = 0
    var waited = 0
    var turn = 0
    while (true) {
      delay(1_000)
      val now = try {
        tv.now().also { lost = 0 }
      } catch (e: IOException) {
        if (++lost >= LOST) throw e
        continue
      }
      now.durationMs?.let { _durationMs.value = it }
      when (now.state) {
        Tv.State.STOPPED -> if (begun) return else if (++waited > PATIENCE) throw Tv.Refused(0, "it doesn't begin")
        Tv.State.WAITS -> _waiting.value = true
        Tv.State.PLAYS, Tv.State.RESTS -> {
          begun = true
          _waiting.value = false
          // Only now they know where that is
          goTo?.let { to -> runCatching { tv.seek(to) }.onFailure { Log.i(TAG, "the TV can't begin in the middle: $it") } }
          if (goTo != null) deafen()
          goTo = null
          if (System.nanoTime() < deafUntil) continue
          _paused.value = now.state == Tv.State.RESTS
          now.positionMs?.let { _positionMs.value = it }
        }
      }
      if (begun && ++turn % 5 == 0) remember()
    }
  }

  private fun deafen() {
    deafUntil = System.nanoTime() + 2_000_000_000
  }

  /** Where one is, for the next time, wherever that will be. */
  private fun remember() {
    val video = _showing.value?.video?.takeIf { !it.hidden } ?: return
    val duration = _durationMs.value
    val position = _positionMs.value
    if (duration <= 0) return
    val done = Seen.isDone(position, duration)
    app.seen.change { all -> all.with(video.key, (all[video.key] ?: Seen()).copy(positionMs = if (done) 0 else position, durationMs = duration, at = System.currentTimeMillis(), done = done)) }
  }

  private fun leave(why: String?) {
    _trouble.value = why
    _showing.value = null
    near.end()
  }

  private fun tell(what: (Tv) -> Unit) {
    val tv = _showing.value?.tv ?: return
    scope.launch(line) { runCatching { what(tv) }.onFailure { Log.i(TAG, "the TV doesn't do that: $it") } }
  }

  fun toggle() {
    val rest = !_paused.value
    _paused.value = rest
    deafen()
    tell { if (rest) it.pause() else it.play() }
  }

  fun seekTo(ms: Long) {
    val to = ms.coerceIn(0, _durationMs.value.coerceAtLeast(0))
    _positionMs.value = to
    deafen()
    tell { it.seek(to) }
  }

  fun skip(seconds: Int) = seekTo(_positionMs.value + seconds * 1000L)

  private var louder: Job? = null

  fun setLoudness(new: Int) {
    val tv = _showing.value?.tv ?: return
    _loudness.value = new
    // Only where the finger comes to rest, or nearly
    louder?.cancel()
    louder = scope.launch(line) {
      delay(120)
      runCatching { tv.setLoudness(new) }
    }
  }

  fun stop() {
    val tv = _showing.value?.tv ?: return
    remember()
    watching?.cancel()
    scope.launch(line) { runCatching { tv.stop() } }
    leave(null)
  }

  private companion object {
    const val TAG = "Mira"

    /** So often it may not answer, a second apart. */
    const val LOST = 8

    /** So many seconds it may take to begin. */
    const val PATIENCE = 25
  }
}
