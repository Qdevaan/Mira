package com.mira.player.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.mira.player.App
import com.mira.player.data.Video
import com.mira.player.tr
import com.mira.player.ui.Thumbs
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What a video is called outside of the app, and its picture. */
class Card(val title: String, val about: String = "", val durationMs: Long = 0, val picture: Bitmap? = null) {
  companion object {
    /** Of a private one nothing is told. */
    fun of(video: Video?, picture: Bitmap? = null): Card = when {
      video == null -> Card("Mira")
      video.hidden -> Card(tr("Private video"), durationMs = video.durationMs)
      else -> Card(video.tidy.bare, if (video.tidy.isEpisode && video.tidy.title.isNotEmpty()) video.tidy.number else video.tidy.year?.toString() ?: video.folder, video.durationMs, picture)
    }
  }
}

/** The player's manners towards the rest of the phone: headset buttons, calls, other apps that make sound. */
class Session(private val app: App, private val player: Player) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val sound = app.getSystemService(AudioManager::class.java)
  private var started = false
  private var goOnAfterwards = false

  /** Waits for the one who was called away. */
  private var back: Job? = null

  private val _card = MutableStateFlow(Card.of(null))

  /** For all that shows it outside of the app: the lock screen, the bar at the top, a watch, a car. */
  val card: StateFlow<Card> = _card.asStateFlow()

  private val session = MediaSession(app, "Mira").apply {
    setCallback(
      object : MediaSession.Callback() {
        override fun onPlay() = player.setPaused(false)
        override fun onPause() = player.setPaused(true)
        override fun onStop() = player.setPaused(true)
        override fun onSeekTo(position: Long) = player.seekTo(position)
        override fun onFastForward() = player.skip(app.settings.now.skipSeconds)
        override fun onRewind() = player.skip(-app.settings.now.skipSeconds)
        override fun onSkipToNext() = if (player.next != null) player.playNext() else player.skip(app.settings.now.skipSeconds)
        override fun onSkipToPrevious() = if (player.previous != null) player.playPrevious() else player.skip(-app.settings.now.skipSeconds)
      },
      Handler(Looper.getMainLooper()),
    )
  }

  val token: MediaSession.Token get() = session.sessionToken

  private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
    .setAudioAttributes(
      AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build(),
    )
    .setOnAudioFocusChangeListener(
      { change ->
        back?.cancel()
        when (change) {
          AudioManager.AUDIOFOCUS_LOSS -> {
            goOnAfterwards = false
            player.setPaused(true)
          }
          AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
            goOnAfterwards = goOnAfterwards || !player.paused.value
            player.setPaused(true)
          }
          AudioManager.AUDIOFOCUS_GAIN -> if (goOnAfterwards) back = scope.launch {
            // A call may take the whole screen, and the video comes back a moment after it. If it doesn't, one went somewhere else,
            // and nothing may be heard of what nobody sees
            val there = withTimeoutOrNull(BACK_MS) { combine(app.inFront, player.soundOnly) { front, only -> front || only }.first { it } }
            goOnAfterwards = false
            if (there != null) player.setPaused(false)
          }
        }
      },
      Handler(Looper.getMainLooper()),
    )
    .build()

  /** The headset was pulled out. */
  private val unplugged = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = player.setPaused(true)
  }

  private var now: PlaybackState? = null
  private var told: PlaybackState? = null

  init {
    // What can't be played doesn't play, whatever the engine thinks of it
    val rests = combine(player.paused, player.trouble) { paused, trouble -> paused || trouble != null }
    combine(rests, player.waiting, player.positionMs, player.going, player.ahead) { paused, late, reached, speed, ahead ->
      // Android's clock must not go on while the network is behind, and not before there is something to see or hear
      val waiting = late || ahead != null
      val position = ahead?.atMs ?: reached
      PlaybackState.Builder()
        .setActions(
          PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS,
        )
        .setState(if (paused) PlaybackState.STATE_PAUSED else if (waiting) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PLAYING, position, if (paused || waiting) 0f else speed.toFloat())
        .build()
    }.onEach {
      now = it
      if (started && isNews(it)) tell(it)
    }.launchIn(scope)
    player.paused.onEach { paused ->
      if (!started || paused) return@onEach
      goOnAfterwards = false
      sound.requestAudioFocus(focus)
    }.launchIn(scope)
    scope.launch {
      player.video.collectLatest { video ->
        _card.value = Card.of(video)
        if (video == null || video.hidden) return@collectLatest
        // Until there is something to see, the video has the phone for itself. And for what comes over a network, no second way there is opened
        player.started.first { it }
        if (video.streamed && Thumbs.now(video) == null) return@collectLatest
        Thumbs.soft(app, video)?.let { _card.value = Card.of(video, it) }
      }
    }
    combine(card, player.loaded, player.durationMs) { card, loaded, long -> card to if (loaded && long > 0) long else card.durationMs }.distinctUntilChanged().onEach { (card, long) ->
      session.setMetadata(
        MediaMetadata.Builder()
          .putString(MediaMetadata.METADATA_KEY_TITLE, card.title)
          .putString(MediaMetadata.METADATA_KEY_ARTIST, card.about)
          .putLong(MediaMetadata.METADATA_KEY_DURATION, long)
          .putBitmap(MediaMetadata.METADATA_KEY_ART, card.picture)
          .build(),
      )
    }.launchIn(scope)
  }

  private fun tell(state: PlaybackState) {
    told = state
    session.setPlaybackState(state)
  }

  /** Android counts on by itself while it plays. To be told every step of it would only cost power, here and in everything that listens. */
  private fun isNews(state: PlaybackState): Boolean {
    val last = told ?: return true
    if (last.state != state.state || last.playbackSpeed != state.playbackSpeed) return true
    val expected = last.position + ((state.lastPositionUpdateTime - last.lastPositionUpdateTime) * last.playbackSpeed).toLong()
    return abs(state.position - expected) > if (state.playbackSpeed == 0f) 0 else OFF_BY_MS
  }

  fun start() {
    if (started) return
    started = true
    sound.requestAudioFocus(focus)
    app.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    session.isActive = true
    now?.let(::tell)
  }

  fun stop() {
    if (!started) return
    started = false
    back?.cancel()
    goOnAfterwards = false
    sound.abandonAudioFocusRequest(focus)
    app.unregisterReceiver(unplugged)
    session.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_NONE, 0, 0f).build())
    told = null
    session.isActive = false
  }

  private companion object {
    const val OFF_BY_MS = 500L

    /** So long after a call one may need to be back at the video. */
    const val BACK_MS = 5_000L
  }
}
