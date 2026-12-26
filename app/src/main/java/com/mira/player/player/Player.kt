package com.mira.player.player

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.mira.player.App
import com.mira.player.data.Decoding
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Intro
import com.mira.player.data.Show
import com.mira.player.data.Shows
import com.mira.player.data.Skip
import com.mira.player.data.Skips
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Video
import com.mira.player.data.Voices
import com.mira.player.data.with
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.prop
import `is`.xyz.mpv.propFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

/** Plays one video at a time with mpv, and remembers how each was left. */
@OptIn(FlowPreview::class)
class Player(private val app: App) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mpv: MPV

  init {
    Utils.copyAssets(app)
    mpv = MPV(app, configDir = app.filesDir.path, cacheDir = app.cacheDir.path)
    setUp()
  }

  // What is played

  private val _video = MutableStateFlow<Video?>(null)
  val video: StateFlow<Video?> = _video.asStateFlow()

  /** What stands before and after it, in the order of the list it was picked from. */
  private val _queue = MutableStateFlow<List<Video>>(emptyList())
  val queue: StateFlow<List<Video>> = _queue.asStateFlow()

  val next: Video? get() = beside(1)
  val previous: Video? get() = beside(-1)

  private fun beside(step: Int): Video? {
    val now = _queue.value.indexOfFirst { it.address == _video.value?.address }
    return if (now < 0) null else _queue.value.getOrNull(now + step)
  }

  // How it goes

  private val _loaded = MutableStateFlow(false)
  val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

  /** Why it can't be played, in words for the one watching. */
  private val _trouble = MutableStateFlow<String?>(null)
  val trouble: StateFlow<String?> = _trouble.asStateFlow()

  private val _ended = MutableStateFlow(false)
  val ended: StateFlow<Boolean> = _ended.asStateFlow()

  val paused: StateFlow<Boolean> = mpv.propFlow<Boolean>("pause", true)
  val waiting: StateFlow<Boolean> = mpv.propFlow<Boolean>("paused-for-cache", false)
  val speed: StateFlow<Double> = mpv.propFlow<Double>("speed", 1.0)
  val positionMs: StateFlow<Long> = mpv.propFlow<Double>("time-pos").sample(200).map { ms(it) }
    .stateIn(scope, SharingStarted.Eagerly, 0L)
  val durationMs: StateFlow<Long> = mpv.propFlow<Double>("duration").map { ms(it) }.stateIn(scope, SharingStarted.Eagerly, 0L)

  /** Width by height, as it is seen: phones film upright by turning the picture. */
  val aspect: StateFlow<Double?> = combine(
    mpv.propFlow<Double>("video-params/aspect"),
    mpv.propFlow<Int>("video-params/rotate", 0),
  ) { aspect, turned -> aspect?.takeIf { it > 0.01 }?.let { if (turned % 180 == 90) 1 / it else it } }
    .stateIn(scope, SharingStarted.Eagerly, null)
  val tracks: StateFlow<List<Track>> = mpv.propFlow<MPVNode>("track-list").map { Track.of(it) }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())
  val chapters: StateFlow<List<Chapter>> = mpv.propFlow<MPVNode>("chapter-list").map { Chapter.of(it) }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())
  val decoder: StateFlow<String?> = mpv.propFlow<String>("hwdec-current")
  val subtitleDelay: StateFlow<Double> = mpv.propFlow<Double>("sub-delay", 0.0)

  /** Until when subtitles are on because one skipped back to understand something. */
  private val _helpUntilMs = MutableStateFlow<Long?>(null)
  val helpUntilMs: StateFlow<Long?> = _helpUntilMs.asStateFlow()

  /** It was left days ago, and one may not remember what happened. */
  data class Away(val days: Int, val atMs: Long)

  private val _away = MutableStateFlow<Away?>(null)
  val away: StateFlow<Away?> = _away.asStateFlow()

  /** Where one was, while the last minute before it is shown again. */
  private val _recapUntilMs = MutableStateFlow<Long?>(null)
  val recapUntilMs: StateFlow<Long?> = _recapUntilMs.asStateFlow()

  private val skips: StateFlow<List<Skip>> = combine(chapters, durationMs, _video, app.intros.flow) { chapters, duration, video, intros ->
    Skips.of(chapters.map { it.title to it.startMs }, duration, video?.tidy?.takeIf { it.isEpisode }?.let { intros[Show.keyOf(it.title)] })
  }.stateIn(scope, SharingStarted.Eagerly, emptyList())

  /** What plays now and may be skipped. */
  val skip: StateFlow<Skip?> = combine(skips, positionMs, _loaded) { all, position, loaded -> if (loaded) Skips.at(all, position) else null }
    .stateIn(scope, SharingStarted.Eagerly, null)

  /** Skipped by themselves once. Who goes back to one wants to see it. */
  private val skipped = HashSet<Skip>()

  val script = Script(app, scope)

  /** Subtitles that were added from a file. */
  private var subtitleFile: String? = null

  /** When the video was asked for, until its first picture is there. */
  private var askedAt = 0L

  /** Where one wants to be, for when the way there has to be tried again. */
  private var goingToMs = 0L
  private var chipWatch: Job? = null
  private var chipGaveUp = false
  private var previewing = false
  private var raised = false

  private var surface: Surface? = null
  private var waitingForSurface: (() -> Unit)? = null

  val preview = Preview(app, mpv)
  private val session = Session(app, this)

  private fun setUp() {
    mpv.setPropertyString("idle", "yes")
    mpv.setOptionString("profile", "fast")
    mpv.setOptionString("vo", "null")
    mpv.setOptionString("gpu-context", "android")
    mpv.setOptionString("opengl-es", "yes")
    mpv.setOptionString("force-window", "no")
    mpv.setOptionString("ao", "audiotrack,aaudio,opensles")
    mpv.setOptionString("msg-level", "all=warn")
    mpv.setOptionString("keep-open", "yes")
    mpv.setOptionString("tls-verify", "yes")
    mpv.setOptionString("tls-ca-file", app.filesDir.resolve("cacert.pem").path)
    mpv.setOptionString("demuxer-max-bytes", "64MiB")
    mpv.setOptionString("demuxer-max-back-bytes", "32MiB")
    // Grain can't be added by the phone's chip on every phone
    mpv.setOptionString("vd-lavc-film-grain", "cpu")
    mpv.setOptionString("audio-pitch-correction", "yes")
    // Subtitles with a name like the video's, next to it
    mpv.setOptionString("sub-auto", "fuzzy")
    mpv.setOptionString("sub-file-paths", "subs:Subs:subtitles:Subtitles")
    mpv.setOptionString("slang", Locale.getDefault().language)
    mpv.setOptionString("osd-level", "0")
  }

  init {
    mpv.eventFlow.onEach { (event, data) ->
      when (event) {
        MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> onLoaded()
        MPV.mpvEvent.MPV_EVENT_SEEK -> watchTheChip()
        MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
          chipWatch?.cancel()
          if (askedAt > 0) Log.i(TAG, "first picture after ${SystemClock.elapsedRealtime() - askedAt} ms")
          askedAt = 0
          // Not before: the first picture shouldn't have to share the phone with it
          if (!previewing) {
            previewing = true
            scope.launch {
              delay(700)
              _video.value?.takeIf { _loaded.value && previewing }?.let(preview::open)
            }
          }
        }
        MPV.mpvEvent.MPV_EVENT_END_FILE -> if (data["reason"]?.asString() == "error") onTrouble(data["file_error"]?.asString())
      }
    }.launchIn(scope)
    mpv.propFlow<Boolean>("eof-reached", false).onEach { if (it && _loaded.value) onEnd() }.launchIn(scope)
    positionMs.onEach { now ->
      val until = _helpUntilMs.value ?: return@onEach
      if (now > until + 1_000) endHelp()
    }.launchIn(scope)
    positionMs.onEach { now -> _recapUntilMs.value?.let { if (now >= it) _recapUntilMs.value = null } }.launchIn(scope)
    skip.onEach { if (it != null && app.settings.now.skipIntros && !it.isCredits && skipped.add(it)) skip(it) }.launchIn(scope)
    scope.launch {
      while (true) {
        delay(10_000)
        if (!paused.value) remember()
      }
    }
    app.settings.flow.map { it.decoding }.distinctUntilChanged().onEach(::setDecoding).launchIn(scope)
    app.settings.flow.map { it.voices to it.evenVolume }.distinctUntilChanged()
      .onEach { (voices, even) -> setSound(voices, even) }.launchIn(scope)
    // Subtitles in the bars would be under the light
    app.settings.flow.map { it.glow }.distinctUntilChanged().onEach { mpv.setPropertyBoolean("sub-use-margins", !it) }.launchIn(scope)
    app.settings.flow.map { it.subtitleLook }.distinctUntilChanged().onEach(::setLook).launchIn(scope)
  }

  // Opening

  fun play(video: Video, queue: List<Video> = listOf(video), fromStart: Boolean = false) {
    remember()
    askedAt = SystemClock.elapsedRealtime()
    _video.value = video
    _queue.value = queue
    _loaded.value = false
    _trouble.value = null
    _ended.value = false
    _helpUntilMs.value = null
    chipWatch?.cancel()
    previewing = false
    if (chipGaveUp) {
      chipGaveUp = false
      setDecoding(app.settings.now.decoding)
    }
    subtitleFile = null
    _recapUntilMs.value = null
    skipped.clear()
    script.forget()
    val seen = app.seen.now[video.key]
    _away.value = if (fromStart) null else seen?.let { awaySince(it, System.currentTimeMillis()) }
    val open = {
      val source = video.source(app)
      if (source == null) {
        onTrouble(null)
      } else {
        val start = if (fromStart || seen == null || seen.done) 0L else seen.positionMs
        goingToMs = start
        mpv.setPropertyString("start", if (start > 0) (start / 1000.0).toString() else "none")
        mpv.setPropertyString("vid", "auto")
        mpv.setPropertyString("aid", seen?.audio ?: "auto")
        // Added files are only there once the video is open
        mpv.setPropertyString("sid", if (seen?.subtitleFile != null) "no" else seen?.subtitles ?: "auto")
        mpv.setPropertyDouble("speed", seen?.speed ?: 1.0)
        mpv.setPropertyDouble("sub-delay", seen?.subtitleDelay ?: 0.0)
        mpv.setPropertyDouble("video-zoom", 0.0)
        mpv.setPropertyDouble("video-pan-x", 0.0)
        mpv.setPropertyDouble("video-pan-y", 0.0)
        mpv.setPropertyString("force-media-title", video.title)
        mpv.command("loadfile", source)
        mpv.setPropertyBoolean("pause", false)
        session.start()
      }
      Unit
    }
    if (surface != null) open() else waitingForSurface = open
  }

  private fun onLoaded() {
    val video = _video.value ?: return
    _loaded.value = true
    val seen = app.seen.now[video.key]
    seen?.subtitleFile?.let { addSubtitles(Uri.parse(it)) }
    session.show(video)
    val picture = mpv.getPropertyString("current-tracks/video/codec")
    val sound = mpv.getPropertyString("current-tracks/audio/codec")
    Log.i(TAG, "opened ${video.name}: picture $picture, sound $sound")
  }

  private fun onTrouble(reason: String?) {
    Log.w(TAG, "can't open ${_video.value?.name}: $reason")
    _trouble.value = when {
      _video.value?.uri?.scheme?.startsWith("http") == true -> "This link can't be played. Check the address and the connection."
      else -> "This file can't be played. It may be damaged, protected or no video at all."
    }
  }

  private fun onEnd() {
    remember(done = true)
    _ended.value = true
  }

  /** The next one, if it goes on where this one ends and that is wanted. */
  fun followUp(): Video? {
    if (!app.settings.now.playNext) return null
    val now = _video.value ?: return null
    return next?.takeIf { Shows.follows(now, it) }
  }

  fun playNext() {
    next?.let { play(it, _queue.value) }
  }

  fun playPrevious() {
    previous?.let { play(it, _queue.value) }
  }

  fun stop() {
    remember()
    waitingForSurface = null
    _video.value = null
    _loaded.value = false
    _ended.value = false
    mpv.command("stop")
    chipWatch?.cancel()
    preview.close()
    session.stop()
    script.forget()
    _away.value = null
    _recapUntilMs.value = null
  }

  // The picture

  fun attach(surface: Surface) {
    this.surface = surface
    mpv.attachSurface(surface)
    mpv.setOptionString("force-window", "yes")
    mpv.setPropertyString("vo", "gpu")
    if (_video.value != null && _loaded.value) mpv.setPropertyString("vid", "auto")
    waitingForSurface?.invoke()
    waitingForSurface = null
  }

  fun resize(width: Int, height: Int) {
    mpv.setPropertyString("android-surface-size", "${width}x$height")
  }

  fun detach() {
    if (surface == null) return
    surface = null
    // Without a picture to show there is nothing to decode it for
    if (_loaded.value) mpv.setPropertyString("vid", "no")
    mpv.setPropertyString("vo", "null")
    mpv.setPropertyString("force-window", "no")
    mpv.detachSurface()
  }

  /** [zoom] is how many times larger than fitting; the shift is in parts of the picture's size. */
  fun setZoom(zoom: Float, x: Float, y: Float) {
    mpv.setPropertyDouble("video-zoom", kotlin.math.log2(zoom.toDouble()))
    mpv.setPropertyDouble("video-pan-x", x.toDouble())
    mpv.setPropertyDouble("video-pan-y", y.toDouble())
  }

  // Moving about

  fun setPaused(paused: Boolean) {
    if (!paused && _ended.value) {
      _ended.value = false
      seekTo(0)
    }
    mpv.setPropertyBoolean("pause", paused)
    if (paused) remember()
  }

  fun toggle() = setPaused(!paused.value)

  fun seekTo(ms: Long) {
    if (!_loaded.value) return
    _ended.value = false
    val last = durationMs.value.takeIf { it > 0 } ?: Long.MAX_VALUE
    goingToMs = ms.coerceIn(0, last)
    mpv.command("seek", (goingToMs / 1000.0).toString(), "absolute+exact")
  }

  // Getting back into it

  fun replayLastMinute() {
    val away = _away.value ?: return
    _away.value = null
    seekTo(away.atMs - 60_000)
    _recapUntilMs.value = away.atMs
    setPaused(false)
  }

  fun endRecap() {
    val until = _recapUntilMs.value ?: return
    _recapUntilMs.value = null
    seekTo(until)
  }

  fun forgetAway() {
    _away.value = null
  }

  /** What comes after the credits is mostly the next episode. */
  fun skip(what: Skip) {
    val atTheEnd = durationMs.value - what.endMs < 10_000
    if (what.isCredits && atTheEnd && followUp() != null) playNext() else seekTo(what.endMs)
  }

  /** Marks in this episode where the intro is, for all of the show. */
  fun markIntro(how: (Intro) -> Intro?) {
    val show = _video.value?.tidy?.takeIf { it.isEpisode }?.let { Show.keyOf(it.title) } ?: return
    app.intros.change { all ->
      val new = how(all[show] ?: Intro())
      if (new == null) all - show else all + (show to new)
    }
  }

  fun readScript() {
    _video.value?.let { script.read(it, tracks.value, subtitleFile?.let(Uri::parse)) }
  }

  /** Skipping back often means: what did they say? */
  fun skip(seconds: Int) {
    if (!_loaded.value) return
    val from = positionMs.value
    if (seconds < 0 && app.settings.now.helpWhenSkippingBack) help(from)
    _ended.value = false
    goingToMs = (from + seconds * 1000L).coerceAtLeast(0)
    mpv.command("seek", seconds.toString(), "relative+exact")
  }

  fun setSpeed(speed: Double) {
    mpv.setPropertyDouble("speed", speed)
  }

  // Sound and subtitles

  fun chooseAudio(id: Int?) {
    mpv.setPropertyString("aid", id?.toString() ?: "no")
  }

  fun chooseSubtitles(id: Int?) {
    _helpUntilMs.value = null
    subtitleFile = null
    mpv.setPropertyString("sid", id?.toString() ?: "no")
  }

  fun addSubtitles(uri: Uri) {
    val source = uri.source(app) ?: return
    _helpUntilMs.value = null
    if (mpv.command("sub-add", source, "select") >= 0) subtitleFile = uri.toString()
  }

  fun setSubtitleDelay(seconds: Double) {
    mpv.setPropertyDouble("sub-delay", seconds)
  }

  /** Shows a line of the subtitles, to see how they look. */
  fun findSubtitles() {
    if (mpv.getPropertyString("sub-text").isNullOrBlank()) mpv.command("sub-seek", "1")
  }

  val subtitlesOn: Boolean get() = tracks.value.any { it.kind == TrackKind.SUBTITLES && it.selected }

  private fun help(untilMs: Long) {
    if (_helpUntilMs.value != null) return
    if (subtitlesOn) return
    val track = Track.helper(tracks.value, Locale.getDefault().language) ?: return
    mpv.setPropertyString("sid", track.id.toString())
    _helpUntilMs.value = untilMs
  }

  private fun endHelp() {
    _helpUntilMs.value = null
    mpv.setPropertyString("sid", "no")
  }

  private fun setSound(voices: Voices, even: Boolean) {
    mpv.setPropertyString("af", Sound.filters(voices, even))
  }

  private fun setDecoding(how: Decoding) {
    // The engine goes over to software by itself where the chip can't
    mpv.setPropertyString("hwdec-codecs", if (how == Decoding.HARDWARE) "all" else "h264,vc1,hevc,vp8,vp9,av1,mpeg2video")
    mpv.setPropertyString("hwdec", if (how == Decoding.SOFTWARE) "no" else "mediacodec,mediacodec-copy")
  }

  /** Some chips neither show a picture nor say that they can't. Then software takes over, for this video. */
  private fun watchTheChip() {
    chipWatch?.cancel()
    chipWatch = scope.launch {
      delay(6_000)
      val local = _video.value?.uri?.scheme.let { it == "content" || it == "file" }
      if (!local || surface == null || chipGaveUp || app.settings.now.decoding != Decoding.AUTO) return@launch
      Log.w(TAG, "the video chip got stuck with ${_video.value?.name}, software goes on")
      chipGaveUp = true
      mpv.setPropertyString("hwdec", "no")
      mpv.command("seek", (goingToMs / 1000.0).toString(), "absolute+exact")
    }
  }

  /** Subtitles make room for the buttons. */
  fun raiseSubtitles(on: Boolean) {
    if (raised == on) return
    raised = on
    setLook(app.settings.now.subtitleLook)
  }

  private fun setLook(look: SubtitleLook) {
    mpv.setPropertyDouble("sub-scale", look.scale)
    mpv.setPropertyInt("sub-pos", if (raised) minOf(look.position, 78) else look.position)
    mpv.setPropertyString("sub-color", if (look.yellow) "#FFFFE14D" else "#FFFFFFFF")
    mpv.setPropertyString("sub-border-style", if (look.box) "background-box" else "outline-and-shadow")
    mpv.setPropertyString("sub-back-color", if (look.box) "#B0000000" else "#00000000")
    mpv.setPropertyBoolean("sub-bold", look.bold)
  }

  // Remembering

  fun remember(done: Boolean = false) {
    val video = _video.value ?: return
    if (!_loaded.value) return
    val position = ms(mpv.prop["time-pos"])
    val duration = durationMs.value.takeIf { it > 0 } ?: video.durationMs
    val helping = _helpUntilMs.value != null
    val finished = done || _ended.value || Seen.isDone(position, duration)
    app.seen.change { all ->
      all.with(
        video.key,
        Seen(
          positionMs = if (finished) 0 else position,
          durationMs = duration,
          at = System.currentTimeMillis(),
          done = finished,
          audio = mpv.getPropertyString("aid")?.takeIf { it != "auto" },
          subtitles = if (helping) "no" else mpv.getPropertyString("sid")?.takeIf { it != "auto" },
          subtitleFile = subtitleFile,
          speed = speed.value,
          subtitleDelay = subtitleDelay.value,
        ),
      )
    }
  }

  /** For the page of details. */
  fun details(): List<Pair<String, String>> {
    val video = _video.value ?: return emptyList()
    val hardware = decoder.value?.takeIf { it != "no" && it.isNotEmpty() }
    return listOfNotNull(
      "File" to video.name,
      video.path?.let { "Folder" to it.substringBeforeLast('/') },
      mpv.getPropertyString("file-format")?.let { "Kind" to it },
      mpv.getPropertyInt("video-params/w")?.let { "Size" to "$it × ${mpv.getPropertyInt("video-params/h")}" },
      mpv.getPropertyString("video-codec")?.let { "Picture" to it },
      mpv.getPropertyDouble("container-fps")?.let { "Pictures a second" to "%.2f".format(it) },
      mpv.getPropertyString("audio-codec")?.let { "Sound" to it },
      "Decoded by" to if (hardware != null) "the phone's video chip ($hardware)" else "software",
    )
  }

  private fun ms(seconds: Double?): Long = ((seconds ?: 0.0) * 1000).toLong().coerceAtLeast(0)

  fun settings(change: (Settings) -> Settings) = app.settings.change(change)

  companion object {
    private const val TAG = "Mira"
    private const val DAY = 24 * 60 * 60 * 1000L

    /** Two days are enough to forget. In the first minute and a half there is nothing to forget yet. */
    fun awaySince(seen: Seen, now: Long): Away? {
      val days = ((now - seen.at) / DAY).toInt()
      return if (seen.done || seen.at <= 0 || seen.positionMs < 90_000 || days < 2) null else Away(days, seen.positionMs)
    }
  }
}
