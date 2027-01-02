package com.mira.player.player

import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.prop
import `is`.xyz.mpv.propFlow
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import com.mira.player.Anew
import com.mira.player.App
import com.mira.player.data.Comfort
import com.mira.player.data.Decoding
import com.mira.player.data.Edge
import com.mira.player.data.Ink
import com.mira.player.data.Intro
import com.mira.player.data.Library
import com.mira.player.data.Lines
import com.mira.player.data.Mark
import com.mira.player.data.Names
import com.mira.player.data.Places
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Sharper
import com.mira.player.data.Show
import com.mira.player.data.Shown
import com.mira.player.data.Shows
import com.mira.player.data.Skip
import com.mira.player.data.Skips
import com.mira.player.data.Spot
import com.mira.player.data.SubtitleLook
import com.mira.player.data.Video
import com.mira.player.data.with
import com.mira.player.listed
import com.mira.player.tr
import com.mira.player.ui.Thumbs
import com.mira.player.ui.size
import java.io.File
import java.io.FileNotFoundException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Plays one video at a time with mpv, and remembers how each was left. */
@OptIn(FlowPreview::class)
class Player(private val app: App) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val mpv: MPV
  private val work: Work?

  /**
   * Everything that is asked of the engine is asked here, one after the other. It may answer late, and while it draws it may itself wait for
   * the screen. If the screen waited for it as well, both would wait forever.
   */
  private val engine = Executors.newSingleThreadExecutor { Thread(it, "engine") }
  private val line = engine.asCoroutineDispatcher()
  private val pulse = Pulse(
    scope,
    simple = {
      Log.w(TAG, "the engine takes long to answer")
      mpv.getPropertyInt("pid")
    },
    busyMs = { work?.ms() },
    onSilence = ::onSilence,
  )

  private fun ask(what: MPV.() -> Unit) {
    pulse.asked()
    engine.execute {
      runCatching { mpv.what() }.onFailure { Log.w(TAG, "the engine was asked in vain", it) }
      pulse.answered()
    }
  }

  /** The same, for what one waits for. */
  private suspend fun <T> answer(what: MPV.() -> T): T {
    pulse.asked()
    return try {
      withContext(line) { mpv.what() }
    } finally {
      pulse.answered()
    }
  }

  init {
    Utils.copyAssets(app)
    val (made, thread) = Work.of("core") { MPV(app, configDir = app.filesDir.path, cacheDir = app.cacheDir.path) }
    mpv = made
    work = thread
    if (thread == null) Log.w(TAG, "nobody knows in which thread the engine works")
    setUp()
  }

  // What is played

  private val _video = MutableStateFlow<Video?>(null)
  val video: StateFlow<Video?> = _video.asStateFlow()

  /** What stands before and after it, in the order of the list it was picked from. */
  private val _queue = MutableStateFlow<List<Video>>(emptyList())
  val queue: StateFlow<List<Video>> = _queue.asStateFlow()

  /** Whether that order has been mixed up, and the order it had before. */
  private val _mixed = MutableStateFlow(false)
  val mixed: StateFlow<Boolean> = _mixed.asStateFlow()
  private var ordered: List<Video>? = null

  /** Goes on with whatever comes next, and not only with the next episode. Only for the list one is in. */
  private val _onward = MutableStateFlow(false)
  val onward: StateFlow<Boolean> = _onward.asStateFlow()

  fun goOnward(on: Boolean) {
    _onward.value = on
  }

  /** What plays now stays where one is, and all others come after it in an order nobody knows. */
  fun mix(on: Boolean) {
    val now = _video.value ?: return
    if (on == _mixed.value) return
    val all = _queue.value
    _queue.value = if (on) all.filter { it.address == now.address } + all.filter { it.address != now.address }.shuffled() else ordered ?: all
    ordered = all.takeIf { on }
    _mixed.value = on
  }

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

  /** Android keeps this file from the app, until one allows all files. */
  private val _barred = MutableStateFlow(false)
  val barred: StateFlow<Boolean> = _barred.asStateFlow()

  /** The engine was told what kind of file it is, because it didn't find out by itself. */
  private var helped = false

  /** Whether its first picture has been there. */
  private val _started = MutableStateFlow(false)
  val started: StateFlow<Boolean> = _started.asStateFlow()

  /** Where a video is about to go on, and how long it is, as far as the phone knows that before the first picture is there. */
  data class Ahead(val atMs: Long, val ofMs: Long)

  private val _ahead = MutableStateFlow<Ahead?>(null)
  val ahead: StateFlow<Ahead?> = _ahead.asStateFlow()

  private val _ended = MutableStateFlow(false)
  val ended: StateFlow<Boolean> = _ended.asStateFlow()

  val paused: StateFlow<Boolean> = mpv.propFlow<Boolean>("pause", true)
  val waiting: StateFlow<Boolean> = mpv.propFlow<Boolean>("paused-for-cache", false)

  /** As it was chosen. Where nobody speaks it may go faster. */
  private val _speed = MutableStateFlow(1.0)
  val speed: StateFlow<Double> = _speed.asStateFlow()

  /** Faster for as long as a finger is held. That isn't what one chose, so nothing remembers it. */
  private val hurried = MutableStateFlow<Double?>(null)

  /** As fast as it goes right now. */
  val going: StateFlow<Double> = combine(_speed, hurried) { chosen, held -> held ?: chosen }.stateIn(scope, SharingStarted.Eagerly, 1.0)
  val positionMs: StateFlow<Long> = mpv.propFlow<Double>("time-pos").atMostEvery(200).map { ms(it) }
    .stateIn(scope, SharingStarted.Eagerly, 0L)
  val durationMs: StateFlow<Long> = mpv.propFlow<Double>("duration").map { ms(it) }.stateIn(scope, SharingStarted.Eagerly, 0L)

  /** Until where a video is already here. Null for what lies on the phone. */
  val loadedMs: StateFlow<Long?> = combine(mpv.propFlow<Double>("demuxer-cache-time").atMostEvery(500), _video) { until, video ->
    if (video?.streamed == true) ms(until) else null
  }.stateIn(scope, SharingStarted.Eagerly, null)

  /** What was cut off of the picture, as "width x height + x + y". */
  private val _crop = MutableStateFlow<String?>(null)
  val crop: StateFlow<String?> = _crop.asStateFlow()

  /** Width by height, as it is seen: phones film upright by turning the picture. */
  val aspect: StateFlow<Double?> = combine(
    mpv.propFlow<Double>("video-params/aspect"),
    mpv.propFlow<Int>("video-params/rotate", 0),
    mpv.propFlow<Double>("video-out-params/aspect"),
    _crop,
  ) { whole, turned, cut, crop ->
    val aspect = if (crop != null) cut ?: whole else whole
    aspect?.takeIf { it > 0.01 }?.let { if (turned % 180 == 90) 1 / it else it }
  }
    .stateIn(scope, SharingStarted.Eagerly, null)
  val tracks: StateFlow<List<Track>> = mpv.propFlow<MPVNode>("track-list").map { Track.of(it) }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())

  /** Whether it is music, or something else without a picture. */
  val pictureless: StateFlow<Boolean> = combine(tracks, _loaded) { all, loaded -> loaded && all.any { it.kind == TrackKind.AUDIO } && all.none { it.kind == TrackKind.VIDEO && !it.still } }
    .stateIn(scope, SharingStarted.Eagerly, false)
  val chapters: StateFlow<List<Chapter>> = mpv.propFlow<MPVNode>("chapter-list").map { Chapter.of(it) }
    .stateIn(scope, SharingStarted.Eagerly, emptyList())
  val decoder: StateFlow<String?> = mpv.propFlow<String>("hwdec-current")
  val subtitleDelay: StateFlow<Double> = mpv.propFlow<Double>("sub-delay", 0.0)
  val subtitleSpeed: StateFlow<Double> = mpv.propFlow<Double>("sub-speed", 1.0)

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

  /** Files that were added by hand, by the name the engine has for them. */
  private val added = ConcurrentHashMap<String, String>()
  private var subtitleLetters: String?
    get() = _letters.value
    set(value) { _letters.value = value }
  private val _letters = MutableStateFlow<String?>(null)
  val letters: StateFlow<String?> = _letters.asStateFlow()

  /** The same for sound. */
  private var soundFile: String? = null

  /** Where the subtitles come from that lay next to a video on a PC, by what the engine calls them. */
  private val beside = ConcurrentHashMap<String, Uri>()

  /** When the video was asked for, until its first picture is there. */
  private var askedAt = 0L
  private var startMs = 0L

  /** What took how long until then, for the log. */
  private val steps = CopyOnWriteArrayList<String>()

  private fun step(name: String) {
    if (askedAt > 0) steps += "$name ${SystemClock.elapsedRealtime() - askedAt}"
  }

  /** Where one wants to be, for when the way there has to be tried again. */
  @Volatile private var goingToMs = 0L
  private var chipWatch: Job? = null

  /** Software does all of this video, whatever the chip could do. */
  @Volatile private var chipGaveUp = false

  /** What the engine was given last, and where it was to begin. Once it hangs, that may be another one than [video]. */
  private class Given(val video: Video, val fromMs: Long, @Volatile var started: Boolean = false)

  @Volatile private var given: Given? = null

  /** The engine hangs for good. What one wanted to see can only go [on] after all of the app has begun anew. */
  class Silence(val on: Video?)

  private val _silence = MutableStateFlow<Silence?>(null)
  val silence: StateFlow<Silence?> = _silence.asStateFlow()

  /** The same of the second one, which makes the small pictures. The video goes on without them. */
  private val blind = MutableStateFlow(false)

  /** The picture comes back after one only listened. */
  private var returning = false

  /** One only listens because there is nothing to see. */
  private var onlySound = false
  private var previewing = false
  private var highest = 100
  /** What the engine was told about styled subtitles. */
  private var lastStyle: String? = null
  private var lastSides: String? = null
  private var lastSpeech: Boolean? = null

  /** For this video only: [aspect] is such as "4:3", [stretched] fills the screen whatever that does to faces. */
  data class Shape(val aspect: String? = null, val stretched: Boolean = false, val turned: Int = 0, val mirrored: Boolean = false)

  private val _shape = MutableStateFlow(Shape())
  val shape: StateFlow<Shape> = _shape.asStateFlow()

  /** What was put in the place of a file, and which file that is. */
  private val replaced = ConcurrentHashMap<String, Replaced>()

  private class Replaced(val source: String, val number: Int?)

  private val checked: MutableSet<String> = ConcurrentHashMap.newKeySet()

  @Volatile private var surface: Surface? = null

  /** The screen it plays for. An old one, which Android cleans away late, has no say any more. */
  private var owner: Any? = null
  private var waitingForSurface: (() -> Unit)? = null

  // Louder than loud, without a picture, until one sleeps

  /** 1 is normal, 2 sounds twice as loud. */
  private val _boost = MutableStateFlow(1f)
  val boost: StateFlow<Float> = _boost.asStateFlow()

  private val _soundOnly = MutableStateFlow(false)
  val soundOnly: StateFlow<Boolean> = _soundOnly.asStateFlow()

  /** [atMs] is in ms since the phone was started. Null means at the end of the video. */
  data class Sleep(val atMs: Long?)

  private val _sleep = MutableStateFlow<Sleep?>(null)
  val sleep: StateFlow<Sleep?> = _sleep.asStateFlow()

  /** The timer has stopped the video. Nothing goes on by itself until somebody does something. */
  private var asleep = false
  private var sleeping: Job? = null

  /** The part that is played again and again. */
  data class Loop(val fromMs: Long? = null, val toMs: Long? = null, val whole: Boolean = false)

  private val _loop = MutableStateFlow(Loop())
  val loop: StateFlow<Loop> = _loop.asStateFlow()

  /** How many pictures a second the screen gets from the video, at the speed it has. 0 while it stands still, and where there are none. */
  val pace: StateFlow<Double> = combine(mpv.propFlow<Double>("container-fps"), going, paused, pictureless) { own, speed, paused, none -> if (own == null || own < 1 || paused || none) 0.0 else own * speed }
    .stateIn(scope, SharingStarted.Eagerly, 0.0)

  // As bright as the screen can

  /** In nits. Null if the screen has no HDR. */
  private val peak by lazy { Light.peak(app) }
  val canShine: Boolean get() = peak != null

  private val gamma = mpv.propFlow<String>("video-params/gamma")

  /** Whether the video is HDR, however it is shown. */
  val hdr: StateFlow<Boolean> = gamma.map { Light.isHdr(it) }.stateIn(scope, SharingStarted.Eagerly, false)

  /** Whether it is shown as such. */
  private val _shines = MutableStateFlow(false)
  val shines: StateFlow<Boolean> = _shines.asStateFlow()

  /** For the log. */
  private var decodedBy: String? = null

  /** This phone promised more than it can do. */
  @Volatile private var tooBright = false

  /** Changes whenever Android may have forgotten that the pictures are HDR. */
  private val told = MutableStateFlow(0)

  /** Whether the sound goes through the air. */
  val bluetooth: StateFlow<Boolean> = app.bluetooth().stateIn(scope, SharingStarted.Eagerly, false)

  val preview = Preview(app, mpv) { video ->
    Log.e(TAG, "the engine for the small pictures hangs with ${video?.named}")
    if (video != null) app.seen.change { all -> all.with(video.key, (all[video.key] ?: Seen(durationMs = video.durationMs)).copy(soft = true)) }
    blind.value = true
  }
  private val session = Session(app, this)
  val sessionToken get() = session.token
  val card get() = session.card

  private fun setUp() {
    mpv.setPropertyString("idle", "yes")
    mpv.withoutExtras()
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
    mpv.setOptionString("sub-fonts-dir", LetterFiles.folder(app).path)
    mpv.setOptionString("osd-level", "0")
    mpv.setOptionString("volume-max", "150")
    mpv.setOptionString("screenshot-jpeg-quality", "95")
    // Bright scenes keep their detail on a screen that isn't as bright
    mpv.setOptionString("hdr-compute-peak", "auto")
    mpv.setOptionString("tone-mapping", "auto")
  }

  init {
    mpv.eventFlow.onEach { (event, data) ->
      when (event) {
        MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> onLoaded()
        MPV.mpvEvent.MPV_EVENT_SEEK -> watchTheChip()
        MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
          chipWatch?.cancel()
          returning = false
          if (askedAt > 0) {
            startMs = SystemClock.elapsedRealtime() - askedAt
            Log.i(TAG, "first picture after $startMs ms (${steps.joinToString()})")
          }
          askedAt = 0
          _started.value = true
          given?.started = true
          // Its place is told a moment after its first picture
          if (_ahead.value != null) scope.launch {
            withTimeoutOrNull(500) { positionMs.first { it > 0 } }
            _ahead.value = null
          }
          ask {
            if (_shines.value) seeWhetherItShines()
            val how = getPropertyString("hwdec-current")
            if (how != decodedBy) Log.i(TAG, "decoded by $how")
            decodedBy = how
          }
          // From now on the place is kept, so that the next video needn't make it again
          ask { if (this@Player.surface != null) setPropertyString("force-window", "yes") }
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
    mpv.propFlow<Boolean>("eof-reached", false).onEach { if (it && _loaded.value) seeWhyItEnds() }.launchIn(scope)
    pictureless.onEach { only ->
      if (only && !_soundOnly.value) {
        onlySound = true
        setSoundOnly(true)
      }
    }.launchIn(scope)
    positionMs.onEach { now ->
      val until = _helpUntilMs.value ?: return@onEach
      if (now > until + 1_000) endHelp()
    }.launchIn(scope)
    positionMs.onEach { now -> _recapUntilMs.value?.let { if (now >= it) _recapUntilMs.value = null } }.launchIn(scope)
    skip.onEach { if (it != null && app.settings.now.skipIntros && !it.isCredits && skipped.add(it)) skip(it) }.launchIn(scope)
    scope.launch {
      while (true) {
        // Without a video there is nothing to look after, and the phone can rest
        _video.first { it != null }
        delay(10_000)
        // Something at least has to be asked now and then. Otherwise nobody notices that it hangs
        ask { getPropertyInt("pid") }
        if (!paused.value) remember()
      }
    }
    // An engine that hangs keeps the phone busy. So the app ends as soon as nobody looks or listens any more
    scope.launch {
      combine(_silence, blind, app.inFront, paused, _soundOnly) { silence, blind, front, paused, only -> !front && (silence != null || (blind && (paused || !only))) }.distinctUntilChanged().collectLatest { needless ->
        if (!needless) return@collectLatest
        // By then Android has kept what was on the screen
        delay(1_000)
        Log.w(TAG, "ends, because an engine hangs")
        Anew.end()
      }
    }
    app.settings.flow.map { it.decoding to it.deinterlace }.distinctUntilChanged().onEach { setDecoding(it.first) }.launchIn(scope)
    app.settings.flow.map { it.deinterlace }.distinctUntilChanged().onEach { on -> ask { put("deinterlace", if (on) "yes" else "no") } }.launchIn(scope)
    app.settings.flow.map { it.smooth }.distinctUntilChanged().drop(if (app.settings.now.smooth) 0 else 1).onEach(::setSmooth).launchIn(scope)
    app.settings.flow.map { Sound.filters(it.voices, it.evenVolume, it.skipSilence, Sound.Taste(it.equalizer, it.mono, it.balance, it.headphones)) }.distinctUntilChanged()
      // While a finger moves a slider, not every step of it
      .conflate().onEach { filters ->
        ask { put("af", filters) }
        delay(80)
      }.launchIn(scope)
    app.settings.flow.map { Triple(it.soundLanguage, it.textLanguage, it.shown) }.distinctUntilChanged().onEach { (sound, text, shown) ->
      ask {
        put("alang", sound.orEmpty())
        put("slang", text ?: Locale.getDefault().language)
        put("subs-with-matching-audio", if (shown == Shown.ON) "yes" else "forced")
      }
    }.launchIn(scope)
    combine(tracks, _loaded) { tracks, loaded -> if (loaded) tracks else emptyList() }.onEach(::makeLegible).launchIn(scope)
    app.settings.flow.map { it.skipSilence }.distinctUntilChanged().onEach(::listen).launchIn(scope)
    combine(app.settings.flow.map { it.learn }.distinctUntilChanged(), tracks) { learn, tracks -> learn && tracks.any { it.kind == TrackKind.SUBTITLES } }
      .onEach { if (it && _loaded.value) readScript() }.launchIn(scope)
    // Subtitles in the bars would be under the light
    app.settings.flow.map { !it.glow && it.subtitleLook.inBars }.distinctUntilChanged().onEach { inBars ->
      ask {
        put("sub-use-margins", if (inBars) "yes" else "no")
        put("sub-ass-force-margins", if (inBars) "yes" else "no")
      }
    }.launchIn(scope)
    app.settings.flow.map { it.subtitleLook to it.comfort }.distinctUntilChanged().onEach { setLook(it.first) }.launchIn(scope)
    tracks.map { all -> all.any { it.second } }.distinctUntilChanged().drop(1).onEach { setLook(app.settings.now.subtitleLook) }.launchIn(scope)
    // Styled subtitles measure in a unit of their own
    tracks.map { all -> all.firstOrNull { it.kind == TrackKind.SUBTITLES && it.selected }?.id }.distinctUntilChanged().filterNotNull()
      .onEach { app.settings.now.subtitleLook.let { look -> if (look.everywhere) setLook(look) } }.launchIn(scope)
    combine(app.settings.flow.map { Triple(it.sharper, it.comfort, it.picture) }.distinctUntilChanged(), _shape.map { it.mirrored }.distinctUntilChanged()) { (sharper, comfort, look), mirrored ->
      Triple(sharper, comfort, Shaders.look(look, mirrored))
    }.conflate().onEach { (sharper, comfort, look) ->
      setPicture(sharper, comfort, look)
      delay(80)
    }.launchIn(scope)
    combine(gamma, app.settings.flow.map(::wantsHdr).distinctUntilChanged(), _loaded) { gamma, wanted, loaded -> if (loaded && gamma != null) wanted && Light.isHdr(gamma) else null }
      .filterNotNull().onEach { ask { shine(it) } }.launchIn(scope)
    scope.launch(Dispatchers.Default) {
      combine(_shines, told) { on, _ -> on }.collectLatest { on ->
        var times = 0
        while (on) {
          // Without a place for the pictures there is nothing to tell. The next one begins this anew
          val place = surface ?: break
          // Making a new window for the pictures forgets it, and nobody tells when that happens
          if (Light.tell(place)) Log.i(TAG, "shown as HDR")
          delay(if (times++ < 60) 30 else 500)
        }
      }
    }
    app.settings.flow.map { it.cutBars }.distinctUntilChanged().onEach { if (!it) cut(null) }.launchIn(scope)
    combine(app.settings.flow, bluetooth) { settings, air -> if (air) settings.bluetoothDelayMs else settings.soundDelayMs }.distinctUntilChanged()
      .onEach { ms -> ask { setPropertyDouble("audio-delay", ms / 1000.0) } }.launchIn(scope)
  }

  // Opening

  /** [atMs] is a place one has looked for. Without it, a video goes on where it was left. */
  fun play(video: Video, queue: List<Video> = listOf(video), fromStart: Boolean = false, atMs: Long? = null) {
    if (_silence.value != null) return playAnew(video, atMs ?: if (fromStart) 0L else null)
    remember()
    keepSight()
    steps.clear()
    askedAt = SystemClock.elapsedRealtime()
    _started.value = false
    _ahead.value = ahead(video, atMs, fromStart)
    _video.value = video
    if (queue !== _queue.value) {
      _queue.value = queue
      _mixed.value = false
      _onward.value = false
      ordered = null
    }
    if (queue.size == 1 && video.tidy.isEpisode && !video.hidden) findTheOthers(video, queue)
    _loaded.value = false
    _trouble.value = null
    _barred.value = false
    helped = false
    returning = false
    _anchor.value = null
    _ended.value = false
    asleep = false
    lostAtMs = null
    _helpUntilMs.value = null
    if (onlySound) {
      onlySound = false
      setSoundOnly(false)
    }
    chipWatch?.cancel()
    previewing = false
    val soft = app.seen.now[video.key]?.soft == true
    if (chipGaveUp != soft) {
      chipGaveUp = soft
      setDecoding(app.settings.now.decoding)
    }
    subtitleFile = null
    added.clear()
    subtitleLetters = null
    soundFile = null
    beside.clear()
    _recapUntilMs.value = null
    skipped.clear()
    script.forget()
    _away.value = null
    _loop.value = Loop()
    _crop.value = null
    replaced.clear()
    checked.clear()
    val reshaped = _shape.value != Shape()
    _shape.value = Shape()
    val soundOnly = _soundOnly.value
    val open = {
      ask {
        // Here, because how the one before was left is only written down by now
        val seen = app.seen.now[video.key]
        _away.value = if (fromStart || atMs != null || !app.settings.now.goOn) null else seen?.let { awaySince(it, System.currentTimeMillis()) }
        val source = video.source(app) ?: return@ask onTrouble(null)
        val settings = app.settings.now
        val begins = ahead(video, atMs, fromStart)
        if (_video.value === video) _ahead.value = begins
        val start = begins.atMs
        goingToMs = start
        setPropertyString("start", if (start > 0) (start / 1000.0).toString() else "none")
        setPropertyString("vid", if (soundOnly) "no" else "auto")
        setPropertyString("aid", seen?.audio ?: "auto")
        setPropertyString("secondary-sid", seen?.secondSubtitles ?: "no")
        setPropertyString("ab-loop-a", "no")
        setPropertyString("ab-loop-b", "no")
        setPropertyString("loop-file", "no")
        setPropertyString("video-crop", "")
        // Added files are only there once the video is open
        setPropertyString("sid", if (seen?.subtitleFile != null) "no" else seen?.subtitles ?: if (settings.shown == Shown.OFF) "no" else "auto")
        setPropertyString("sub-speed", (seen?.subtitleSpeed ?: 1.0).toString())
        _speed.value = settings.lectures[Places.keyOf(video)] ?: seen?.speed ?: settings.startSpeed
        if (reshaped) shape(Shape())
        setPropertyDouble("speed", hurried.value ?: _speed.value)
        setPropertyDouble("sub-delay", seen?.subtitleDelay ?: 0.0)
        setPropertyDouble("video-zoom", 0.0)
        setPropertyDouble("video-pan-x", 0.0)
        setPropertyDouble("video-pan-y", 0.0)
        setPropertyString("force-media-title", video.title)
        // What is known already needn't change once the first picture is there. If it is wrong after all, it does then
        val shining = video.hdr || seen?.hdr == true || (seen == null && Names.isHdr(video.name))
        shine(shining && wantsHdr(app.settings.now))
        setPropertyString("cache", if (video.far) "yes" else "auto")
        setPropertyString("demuxer-lavf-format", "")
        given = Given(video, start)
        command("loadfile", source)
        step("asked")
        setPropertyBoolean("pause", false)
        scope.launch { if (_video.value === video) this@Player.session.start() }
      }
    }
    if (surface != null || soundOnly) open() else waitingForSurface = open
  }

  /** An episode that was opened from outside the app goes on with the next one all the same. */
  private fun findTheOthers(video: Video, alone: List<Video>) = scope.launch {
    val all = withTimeoutOrNull(30_000) { app.library.videos.filterNotNull().first() } ?: return@launch
    val show = withContext(Dispatchers.Default) {
      Shows.of(all.filter { it.tidy.isEpisode && Show.keyOf(it.tidy.title) == Show.keyOf(video.tidy.title) && Places.of(it, app.settings.now.places) == Spot.MAIN }).firstOrNull()
    }
    // Another app may have its own address for it
    val episodes = show?.episodes?.map { if (it.key == video.key) video else it } ?: return@launch
    if (_video.value === video && _queue.value === alone && video in episodes) _queue.value = episodes
  }

  /** The engine hangs, so nothing can be opened with it any more. */
  private fun playAnew(video: Video, atMs: Long?) {
    if (atMs != null) app.seen.keep { all -> all.with(video.key, (all[video.key] ?: Seen(durationMs = video.durationMs)).copy(positionMs = atMs, done = false)) }
    Anew.begin(app, video.takeIf { !it.hidden })
  }

  /** See Pulse.kt. What it hangs with is done by software from now on, and goes on where it was. */
  private suspend fun onSilence() = withContext(Dispatchers.Main.immediate) {
    val stuck = given
    Log.e(TAG, "the engine hangs with ${stuck?.video?.named}")
    val before = stuck?.let { app.seen.now[it.video.key] ?: Seen(durationMs = it.video.durationMs) }
    if (stuck != null && before != null) {
      val at = if (stuck.started) positionMs.value else stuck.fromMs
      app.seen.keep { all -> all.with(stuck.video.key, before.copy(positionMs = at, at = System.currentTimeMillis(), done = false, soft = true)) }
    }
    // If it did so without the chip too, it would do it again and again
    val hopeless = before?.soft == true
    _silence.value = Silence(_video.value?.takeIf { !it.hidden && !(hopeless && it.key == stuck?.video?.key) })
  }

  /** At a place one has looked for, where it was left, or at its beginning. */
  private fun ahead(video: Video, atMs: Long?, fromStart: Boolean): Ahead {
    val seen = app.seen.now[video.key]
    return Ahead(atMs ?: if (fromStart || seen == null || seen.done || !app.settings.now.goOn) 0L else seen.positionMs, video.durationMs.takeIf { it > 0 } ?: seen?.durationMs ?: 0)
  }

  private fun onLoaded() {
    val video = _video.value ?: return
    step("open")
    _loaded.value = true
    val seen = app.seen.now[video.key]
    seen?.subtitleFile?.let { addSubtitles(Uri.parse(it), seen.letters, byHand = false) }
    seen?.soundFile?.let { addSound(Uri.parse(it), byHand = false) }
    if (video.far) addFromPc(video, seen)
    if (!_soundOnly.value) watchTheChip()
    ask {
      Log.i(TAG, "opened ${video.named}: picture ${getPropertyString("current-tracks/video/codec")}, sound ${getPropertyString("current-tracks/audio/codec")}")
    }
  }

  private fun onTrouble(reason: String?) {
    val video = _video.value
    // Sound without a frame around it is hard to tell from noise. Its name says what it is
    val kind = video?.takeIf { !it.streamed && reason != null && !helped }?.let { Bare.kindOf(it.name) }
    if (kind != null) {
      helped = true
      return ask {
        if (_video.value !== video) return@ask
        Log.i(TAG, "opens it as $kind")
        setPropertyString("demuxer-lavf-format", kind)
        command("loadfile", video.source(app) ?: return@ask)
        setPropertyBoolean("pause", false)
      }
    }
    val gone = video != null && isGone(video)
    Log.w(TAG, "can't open ${video?.named}: ${if (gone) "it is gone" else reason}")
    _barred.value = video != null && !gone && !video.streamed && Build.VERSION.SDK_INT >= 30 && !Library.mayReadAllFiles() && video.bits(app)?.use { true } != true
    _trouble.value = when {
      gone -> tr("This video is no longer on your phone.")
      _video.value?.far == true -> tr("This video can't be read from your PC. Is it on, and on the same Wi-Fi?")
      _video.value?.web == true -> tr("This link can't be played. Check the address and the connection.")
      else -> tr("This file can't be played. It may be damaged, protected or no video at all.")
    }
  }

  /** Deleted or moved by another app in the meantime. Only known of what Android would let Mira see. */
  private fun isGone(video: Video): Boolean = when {
    video.streamed || video.hidden -> false
    video.loose -> Library.mayReadAllFiles() && video.path?.let { File(it).exists() } == false
    video.uri.authority == MediaStore.AUTHORITY && Library.mayRead(app) -> runCatching { app.contentResolver.openFileDescriptor(video.uri, "r")?.close() }.exceptionOrNull() is FileNotFoundException
    else -> false
  }

  /** What comes over the air also ends when the connection does. That is no reason to call it watched. */
  private fun seeWhyItEnds() {
    val video = _video.value ?: return
    if (!video.streamed) return onEnd()
    ask {
      val duration = ms(prop["duration"])
      val left = duration - ms(prop["time-pos"])
      scope.launch {
        if (_video.value !== video || !_loaded.value) return@launch
        if (left > maxOf(15_000, duration / 20)) onLost(video) else onEnd()
      }
    }
  }

  private fun onLost(video: Video) {
    Log.w(TAG, "the connection ended in the middle of ${video.named}")
    remember()
    lostAtMs = positionMs.value
    _loaded.value = false
    ask { command("stop") }
    _trouble.value = if (video.far) tr("Your PC no longer answers. Is it on, and on the same Wi-Fi?") else tr("The connection was lost.")
  }

  /** Where it was when the connection ended. */
  private var lostAtMs: Long? = null

  /** Once more, from where it was, also for those who begin every video at its beginning. */
  fun again() {
    _video.value?.let { play(it, _queue.value, atMs = lostAtMs) }
  }

  private fun onEnd() {
    remember(done = true)
    // Before anybody learns of the end, or else the screen would ask what comes next
    if (_sleep.value?.let { it.atMs == null } == true) asleep = true
    val following = followUp()
    _ended.value = true
    if (asleep) {
      _sleep.value = null
      setPaused(true)
    } else if (surface == null && _soundOnly.value && following != null) {
      // Nobody is there to ask
      playNext()
    }
  }

  /** The next one, if it goes on where this one ends and that is wanted. */
  fun followUp(): Video? {
    if (asleep || _sleep.value?.let { it.atMs == null } == true) return null
    if (_onward.value) return next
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

  fun belongsTo(screen: Any) {
    owner = screen
  }

  fun stopFor(screen: Any) {
    if (owner !== screen) return
    owner = null
    stop()
    // The next video must not be drawn on a screen that is about to go
    leave()
  }

  fun isFor(screen: Any) = owner === screen

  fun stop() {
    remember()
    // That takes a moment, in which nobody wants to hear anything any more
    ask { setPropertyBoolean("pause", true) }
    keepSight()
    setSoundOnly(false)
    sleepIn(null)
    hurried.value = null
    waitingForSurface = null
    _video.value = null
    _loaded.value = false
    _ended.value = false
    _ahead.value = null
    ask {
      setPropertyString("force-window", "no")
      command("stop")
    }
    chipWatch?.cancel()
    preview.close()
    session.stop()
    script.forget()
    _away.value = null
    _recapUntilMs.value = null
  }

  // The picture

  fun attach(surface: Surface) {
    step("screen")
    val another = this.surface != null
    this.surface = surface
    // Also if it was left before the video was open
    val again = _video.value != null && waitingForSurface == null && !_soundOnly.value
    Log.i(TAG, "a place for the picture${if (another) ", instead of another one" else ""}${if (again) ", and it goes on" else ""}")
    ask {
      if (another) leaveSurface()
      attachSurface(surface)
      // Drawn on only once there is a picture. Until the window is seen, Android would let it wait for every empty one
      setPropertyString("vo", "gpu")
      if (again) setPropertyString("vid", "auto")
      step("engine")
      told.value++
    }
    waitingForSurface?.invoke()
    waitingForSurface = null
  }

  private var redraw: Job? = null

  fun resize(width: Int, height: Int) {
    ask {
      setPropertyString("android-surface-size", "${width}x$height")
      told.value++
    }
    // While it plays the next pictures fit by themselves. One that stands still has to be drawn again, and more than once: Android hands out
    // the place for the next picture in advance, still in the old size
    redraw?.cancel()
    if (!paused.value || !_started.value) return
    redraw = scope.launch {
      for (step in 1..REDRAWS) {
        delay(if (step == 1) 200 else 90)
        ask { setPropertyDouble("panscan", if (step % 2 == 1) 0.001 else 0.0) }
      }
    }
  }

  private fun MPV.leaveSurface() {
    setPropertyString("force-window", "no")
    setPropertyString("vo", "null")
    detachSurface()
  }

  private fun leave() {
    if (surface == null) return
    step("screen gone")
    surface = null
    ask {
      // Without a picture to show there is nothing to decode it for
      setPropertyString("vid", "no")
      leaveSurface()
    }
  }

  fun detach(old: Surface) {
    Log.i(TAG, "the place for the picture goes${if (surface !== old) ", but there is a newer one" else ""}")
    if (surface === old) leave()
    val done = CountDownLatch(1)
    ask { done.countDown() }
    // Android takes the surface away as soon as this returns. Mostly that is a moment, and never may it be long
    done.await(800, TimeUnit.MILLISECONDS)
  }

  /** [zoom] is how many times larger than fitting; the shift is in parts of the picture's size. */
  fun setZoom(zoom: Float, x: Float, y: Float) = ask {
    setPropertyDouble("video-zoom", kotlin.math.log2(zoom.toDouble()))
    setPropertyDouble("video-pan-x", x.toDouble())
    setPropertyDouble("video-pan-y", y.toDouble())
  }

  /** Where the picture is when there is room above and below: -1 is at the top, 0 in the middle. */
  fun lift(to: Float) = ask { setPropertyDouble("video-align-y", to.toDouble()) }

  // Its shape

  fun shape(how: (Shape) -> Shape) {
    val new = how(_shape.value)
    _shape.value = new
    // Bars that were found are somewhere else now
    cut(null)
    ask { shape(new) }
  }

  private fun MPV.shape(new: Shape) {
    put("video-aspect-override", new.aspect ?: "-1")
    put("keepaspect", if (new.stretched) "no" else "yes")
    put("video-rotate", "${new.turned}")
  }

  /** Tells the log if the engine doesn't take something. Everything here is meant to work. */
  private fun MPV.put(name: String, value: String) {
    if (setPropertyString(name, value) < 0) Log.e(TAG, "the engine refuses $name=$value")
  }

  /** Mixes two pictures where the screen shows one between them. */
  private fun setSmooth(on: Boolean) = ask {
    @Suppress("DEPRECATION")
    val times = runCatching { app.getSystemService(android.view.WindowManager::class.java).defaultDisplay.refreshRate }.getOrDefault(60f)
    put("override-display-fps", if (on) times.toString() else "0")
    put("tscale", "oversample")
    put("interpolation", if (on) "yes" else "no")
    put("video-sync", if (on) "display-resample" else "audio")
  }

  // How the picture looks

  /** Less glare and full brightness don't go together. */
  private fun wantsHdr(settings: Settings) = settings.hdr && settings.comfort == Comfort.OFF && !tooBright && canShine

  private fun MPV.shine(on: Boolean) {
    if (_shines.value == on) return
    _shines.value = on
    Log.i(TAG, if (on) "HDR up to $peak nits" else "no HDR")
    // Its window is made for so many colours, so it needs another one. Without giving up the picture meanwhile, the engine would look
    // for the video chip while there is no window, not find it, and stay with software
    val seen = surface != null
    if (seen) {
      setPropertyString("vid", "no")
      setPropertyString("force-window", "no")
      setPropertyString("vo", "null")
    }
    setPropertyString("egl-output-format", if (on && Light.tenBits) "rgb10_a2" else "auto")
    setPropertyString("dither", if (on) "fruit" else "no")
    colours(on)
    if (seen) {
      setPropertyString("vo", "gpu")
      if (!_soundOnly.value) setPropertyString("vid", "auto")
      if (_started.value) {
        setPropertyString("force-window", "yes")
        // A video that stands still would stay black
        command("seek", "0", "relative+exact")
      }
    }
    told.value++
  }

  private fun MPV.colours(hdr: Boolean) {
    setPropertyString("target-trc", if (hdr) "pq" else "auto")
    setPropertyString("target-prim", if (hdr) "bt.2020" else "auto")
    setPropertyString("target-peak", if (hdr) peak.toString() else "auto")
  }

  /** Should the phone not make such a window after all, a normal picture is better than none. */
  private fun MPV.seeWhetherItShines() {
    if (surface == null || _soundOnly.value || getPropertyString("current-vo") == "gpu") return
    Log.w(TAG, "HDR doesn't work on this phone")
    tooBright = true
    shine(false)
    setPropertyString("vid", "auto")
  }

  private fun setPicture(sharper: Sharper, comfort: Comfort, look: String?) = ask {
    setPropertyString("scale", if (sharper == Sharper.OFF) "bilinear" else "ewa_lanczossharp")
    setPropertyString("cscale", if (sharper == Sharper.OFF) "bilinear" else "spline36")
    setPropertyBoolean("deband", sharper != Sharper.OFF)
    put("glsl-shaders", listOfNotNull(Shaders.paths(app, Shaders.names(sharper, comfort)).ifEmpty { null }, look?.let { Shaders.file(app, it) }).joinToString(":"))
  }

  /** Cuts the black bars off that are part of the video. */
  fun cut(bars: Bars?) {
    if (bars == null) {
      if (_crop.value != null) ask { setPropertyString("video-crop", "") }
      _crop.value = null
      return
    }
    val video = _video.value
    ask {
      // What is turned would be cut at the wrong sides
      if ((getPropertyInt("video-params/rotate") ?: 0) != 0) return@ask
      val crop = bars.crop(getPropertyInt("video-params/w") ?: return@ask, getPropertyInt("video-params/h") ?: return@ask) ?: return@ask
      Log.i(TAG, "without the black bars: $crop")
      setPropertyString("video-crop", crop)
      scope.launch { if (_video.value === video) _crop.value = crop }
    }
  }

  /** One picture on or back. */
  fun nudge(on: Boolean) {
    if (_loaded.value) ask { command(if (on) "frame-step" else "frame-back-step") }
  }

  /** Puts what is seen now into the gallery. */
  fun savePicture(done: (Boolean) -> Unit) {
    val video = _video.value ?: return
    val name = Pictures.nameFor(video.title, positionMs.value)
    val file = app.cacheDir.resolve("picture.jpg")
    ask {
      val saved = runCatching {
        check(picture(file, "subtitles")) { "the engine gave no picture" }
        Pictures.add(app, file, name)
      }.onFailure { Log.w(TAG, "the picture can't be saved", it) }.isSuccess
      file.delete()
      scope.launch { done(saved) }
    }
  }

  /** What is seen now, as a file. Whoever opens it takes it for a normal picture, so it is made as one, also where the video is brighter. */
  private fun MPV.picture(to: File, with: String): Boolean {
    to.delete()
    if (_shines.value) colours(hdr = false)
    val taken = command("screenshot-to-file", to.path, with) >= 0
    if (_shines.value) colours(hdr = true)
    return taken && to.length() > 0
  }

  /** Which one was kept last, and at which second. */
  private var kept: Pair<String, Long>? = null

  /** Of a link, nothing is on the phone. What one saw of it last becomes its picture among the recent ones, so that one knows it again. */
  private fun keepSight() {
    val video = _video.value?.takeIf { it.web && !it.hidden } ?: return
    if (!_started.value || surface == null || _soundOnly.value || pictureless.value) return
    if (app.links.now.none { it.address == video.address }) return
    val now = video.key to positionMs.value / 1000
    if (now == kept) return
    kept = now
    ask {
      val file = File.createTempFile("sight", ".jpg", app.cacheDir)
      val taken = picture(file, "video")
      scope.launch(Dispatchers.IO) {
        if (taken) runCatching { Thumbs.saw(video, file) }.onFailure { Log.w(TAG, "no picture of it is kept", it) }
        file.delete()
      }
    }
  }

  // Again and again

  /** Marks where the part begins, then where it ends. The third time it is forgotten. */
  fun markLoop() {
    val now = positionMs.value
    val before = _loop.value
    _loop.value = when {
      before.fromMs == null -> Loop(now)
      before.toMs == null && now - before.fromMs >= 300 -> before.copy(toMs = now)
      else -> Loop()
    }
    applyLoop()
    if (_loop.value.toMs != null) _loop.value.fromMs?.let(::seekTo)
  }

  fun loop(fromMs: Long, toMs: Long) {
    _loop.value = Loop(fromMs, toMs)
    applyLoop()
    seekTo(fromMs)
  }

  fun loopWhole(on: Boolean) {
    _loop.value = Loop(whole = on)
    applyLoop()
  }

  private fun applyLoop() {
    val loop = _loop.value
    fun time(ms: Long?) = if (ms == null || loop.toMs == null) "no" else (ms / 1000.0).toString()
    ask {
      setPropertyString("ab-loop-a", time(loop.fromMs))
      setPropertyString("ab-loop-b", time(loop.toMs))
      setPropertyString("loop-file", if (loop.whole) "inf" else "no")
    }
  }

  // Louder, or without a picture

  fun setBoost(value: Float) {
    _boost.value = value.coerceIn(1f, Sound.MOST)
    setVolume(1f)
  }

  private fun setVolume(fade: Float) {
    val volume = Sound.volume(_boost.value, fade)
    ask { setPropertyDouble("volume", volume) }
  }

  /** The sound goes on when the screen is off, and nothing is decoded that nobody sees. */
  fun setSoundOnly(on: Boolean) {
    if (_soundOnly.value == on) return
    _soundOnly.value = on
    chipWatch?.cancel()
    // Without a screen, the picture comes back with the next one
    val back = !on && surface != null && _loaded.value
    returning = back
    if (on || surface != null) {
      ask {
        setPropertyString("vid", if (on) "no" else "auto")
        // At once where the sound is, and not only at the next picture that stands for itself
        if (back) command("seek", "0", "relative+exact")
      }
    }
    if (back) watchTheChip()
    Background.set(app, on)
  }

  // Until one sleeps

  /** Null for not at all. */
  fun sleepIn(minutes: Int?) {
    sleeping?.cancel()
    setVolume(1f)
    if (minutes == null) {
      _sleep.value = null
      return
    }
    val at = SystemClock.elapsedRealtime() + minutes * 60_000L
    _sleep.value = Sleep(at)
    sleeping = scope.launch {
      delay(at - SystemClock.elapsedRealtime() - FADE_MS)
      // Quieter and quieter, so that the silence wakes nobody
      for (step in 40 downTo 1) {
        setVolume(step / 40f)
        delay(FADE_MS / 40)
      }
      asleep = true
      setPaused(true)
      _sleep.value = null
      setVolume(1f)
    }
  }

  fun sleepAtTheEnd() {
    sleepIn(null)
    _sleep.value = Sleep(null)
  }

  // Moving about

  fun setPaused(paused: Boolean) {
    if (!paused) {
      asleep = false
      // While the phone slept too, the timer stood still. The evening it was meant for is over
      if (_sleep.value?.atMs?.let { it < SystemClock.elapsedRealtime() } == true) sleepIn(null)
    }
    if (!paused && _ended.value) {
      _ended.value = false
      seekTo(0)
    }
    ask { setPropertyBoolean("pause", paused) }
    if (!paused) return
    remember()
    keepSight()
  }

  /** Once the connection was lost, to go on means to try again. */
  fun toggle() = if (_trouble.value != null && _video.value?.streamed == true) again() else setPaused(!paused.value)

  fun seekTo(ms: Long) {
    if (!_loaded.value) return
    _ended.value = false
    val last = durationMs.value.takeIf { it > 0 } ?: Long.MAX_VALUE
    goingToMs = ms.coerceIn(0, last)
    val to = goingToMs
    _ahead.update { it?.copy(atMs = to) }
    ask { command("seek", (to / 1000.0).toString(), "absolute+exact") }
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
    _video.value?.let { script.read(it, tracks.value) { file -> beside[file] ?: subtitleFile?.let(Uri::parse) } }
  }

  /** Skipping back often means: what did they say? */
  fun skip(seconds: Int) {
    if (!_loaded.value) return
    val from = positionMs.value
    if (seconds < 0 && app.settings.now.helpWhenSkippingBack) help(from)
    _ended.value = false
    goingToMs = (from + seconds * 1000L).coerceAtLeast(0)
    ask { command("seek", seconds.toString(), "relative+exact") }
  }

  /** A little faster or slower for a moment, without that being what one chose. Null is as it was chosen. */
  fun nudge(speed: Double?) {
    val to = speed ?: going.value
    if (nudged == speed) return
    nudged = speed
    ask { setPropertyDouble("speed", to) }
  }

  private var nudged: Double? = null

  /** While a finger is held. Null once it is lifted. */
  fun hurry(speed: Double?) {
    if (hurried.value == speed) return
    hurried.value = speed
    ask { setPropertyDouble("speed", speed ?: _speed.value) }
  }

  fun setSpeed(speed: Double) {
    _speed.value = speed
    ask { setPropertyDouble("speed", speed) }
    // One speed for all lectures in a folder
    val folder = _video.value?.let(Places::keyOf) ?: return
    if (folder in app.settings.now.lectures) app.settings.change { it.copy(lectures = it.lectures + (folder to speed)) }
  }

  // Line by line

  private val lines get() = (script.state.value as? Script.State.Read)?.lines.orEmpty()
  private val linesLater get() = (subtitleDelay.value * 1000).toLong()

  /** The line that is said at this time, or was said last. */
  fun lineAt(positionMs: Long) = lines.getOrNull(Lines.at(lines, positionMs - linesLater))

  /** To the next line, or the one before. */
  fun line(step: Int) {
    val all = lines
    if (all.isEmpty()) return ask { command("sub-seek", step.toString()) }
    val here = Lines.at(all, positionMs.value - linesLater + 50)
    val to = all.getOrNull((here + step).coerceAtLeast(0)) ?: return
    val repeating = _loop.value.toMs != null
    if (repeating) loop(to.startMs + linesLater, to.endMs + linesLater) else seekTo(to.startMs + linesLater)
  }

  /** Again and again, until it is understood. */
  fun repeatLine() {
    if (_loop.value.toMs != null) {
      _loop.value = Loop()
      return applyLoop()
    }
    val line = lineAt(positionMs.value) ?: return
    // A little more than the subtitles' time, which often cuts off the last word
    loop(line.startMs + linesLater, line.endMs + linesLater + 200)
    setPaused(false)
  }

  fun showSubtitles(on: Boolean) = ask { setPropertyBoolean("sub-visibility", on) }

  // Where nobody speaks

  private var listening: Job? = null

  private fun listen(on: Boolean) {
    listening?.cancel()
    if (!on) return ask { setPropertyDouble("speed", _speed.value) }
    listening = scope.launch {
      val quiet = Quiet()
      var fast = false
      while (true) {
        delay(60)
        // Not a glance as long as nothing can be heard
        if (paused.value || !_loaded.value) combine(paused, _loaded) { still, there -> !still && there }.first { it }
        ask {
          val level = Quiet.level(getPropertyString("af-metadata/${Sound.EAR}/by-key/lavfi.astats.Overall.RMS_level")) ?: return@ask
          val now = quiet.hears(level, SystemClock.elapsedRealtime())
          if (now != fast) {
            fast = now
            val usual = hurried.value ?: _speed.value
            setPropertyDouble("speed", if (now) maxOf(usual, 1.0) * IN_SILENCE else usual)
          }
        }
      }
    }
  }

  // Places to come back to

  fun mark(atMs: Long, note: String = "") {
    val key = _video.value?.key ?: return
    app.marks.change { all -> all + (key to all[key].orEmpty().with(Mark(atMs, note))) }
  }

  fun unmark(mark: Mark) {
    val key = _video.value?.key ?: return
    app.marks.change { all -> all + (key to all[key].orEmpty() - mark) }
  }

  /** Makes a video of its own out of the part that is repeated. */
  fun cutClip(done: (Boolean) -> Unit) {
    val video = _video.value ?: return
    val from = _loop.value.fromMs ?: return
    val to = _loop.value.toMs ?: return
    scope.launch {
      val name = Names.clip(video.title, from, to) + ".mp4"
      val fine = withContext(Dispatchers.IO) {
        runCatching { Clips.cut(app, video, from, to, name) }.onFailure { Log.w(TAG, "the clip can't be cut", it) }.isSuccess
      }
      done(fine)
    }
  }

  // Sound and subtitles

  // What is chosen is remembered at once: nothing else is while a video is paused, and Android may end the app at any time

  private fun addedAs(kind: TrackKind, id: Int?): String? = tracks.value.firstOrNull { it.kind == kind && it.id == id }?.file?.let { added[it] }

  fun chooseAudio(id: Int?) {
    soundFile = addedAs(TrackKind.AUDIO, id)
    ask { setPropertyString("aid", id?.toString() ?: "no") }
    remember()
  }

  fun chooseSubtitles(id: Int?) {
    _helpUntilMs.value = null
    subtitleFile = addedAs(TrackKind.SUBTITLES, id)
    ask { setPropertyString("sid", id?.toString() ?: "no") }
    remember()
  }

  /** In another language, above. Null for none. */
  fun chooseSecond(id: Int?) {
    ask { setPropertyString("secondary-sid", id?.toString() ?: "no") }
    remember()
  }

  /** [letters] is the encoding, if it was picked by hand. While a video opens, it isn't at its place yet, so nothing is [byHand]. */
  fun addSubtitles(uri: Uri, letters: String? = null, byHand: Boolean = true) {
    _helpUntilMs.value = null
    val video = _video.value
    ask {
      val source = uri.source(app) ?: return@ask
      val legible = legible(source, uri, letters)
      if (command("sub-add", legible ?: source, "select") >= 0) scope.launch {
        if (_video.value !== video) return@launch
        subtitleFile = uri.toString()
        added[legible ?: source] = uri.toString()
        subtitleLetters = letters
        if (byHand) remember()
      }
    }
  }

  /** Subtitles that grow while one watches. They are read again when there is more in them, if they are still chosen or [choose] says so. False if not. */
  suspend fun showLines(file: File, video: Video, choose: Boolean): Boolean = withContext(Dispatchers.Main.immediate) {
    if (_video.value?.address != video.address) return@withContext false
    val track = tracks.value.firstOrNull { it.kind == TrackKind.SUBTITLES && it.file == file.path }
    if (track == null) {
      if (choose) addSubtitles(Uri.fromFile(file))
      return@withContext choose
    }
    // This also chooses it
    if (track.selected || choose) ask { command("sub-reload", track.id.toString()) }
    track.selected || choose
  }

  /** Sound from a file of its own, such as another language. */
  fun addSound(uri: Uri, byHand: Boolean = true) {
    val video = _video.value
    ask {
      val source = uri.source(app) ?: return@ask
      if (command("audio-add", source, "select") >= 0) scope.launch {
        if (_video.value !== video) return@launch
        soundFile = uri.toString()
        added[source] = uri.toString()
        if (byHand) remember()
      }
    }
  }

  // Letters from before there was UTF-8, which the engine doesn't know

  /** A copy that the engine can read, or null if it can read the file itself. */
  private fun legible(source: String, uri: Uri?, letters: String?): String? = runCatching {
    checked += source
    val file = File(source)
    val bytes = (if (file.canRead()) file.readBytes() else uri?.bytes(app)) ?: return null
    // Pictures of letters, or something else that isn't text
    if (bytes.size > 8 * 1024 * 1024 || bytes.take(1000).count { it == 0.toByte() } > 5 || (letters == null && Lines.isPlain(bytes))) return null
    val name = (uri?.lastPathSegment ?: source).substringAfterLast('/').ifEmpty { "subtitles.srt" }
    val copy = app.cacheDir.resolve("letters/${letters ?: "found"}-${source.hashCode().toUInt()}").apply { mkdirs() }.resolve(name)
    copy.writeText(Lines.decode(bytes, letters))
    checked += copy.path
    Log.i(TAG, "letters of subtitles made readable")
    copy.path
  }.onFailure { Log.w(TAG, "can't look at the letters of the subtitles", it) }.getOrNull()

  /** Files next to the video, which the engine found by itself. */
  private fun makeLegible(tracks: List<Track>) {
    val video = _video.value ?: return
    val new = tracks.filter { it.kind == TrackKind.SUBTITLES && it.isText && it.file != null && it.file !in checked }
    if (new.isEmpty()) return
    checked += new.mapNotNull { it.file }
    ask {
      for (track in new) {
        val source = track.file ?: continue
        val copy = legible(source, beside[source], null) ?: continue
        if (_video.value !== video) return@ask
        replace(track, copy, source)
      }
    }
  }

  private fun MPV.replace(track: Track, copy: String, source: String) {
    replaced[copy] = Replaced(source, track.id)
    beside[source]?.let { beside[copy] = it }
    // The list may be from before the engine chose
    val chosen = track.selected || getPropertyString("sid") == track.id.toString()
    if (command("sub-add", copy, if (chosen) "select" else "auto", track.title.orEmpty(), track.language.orEmpty()) >= 0) command("sub-remove", track.id.toString())
  }

  /** The encoding by hand, for when what is shown makes no sense. Null lets the app find it. */
  fun setLetters(letters: String?) {
    val track = tracks.value.firstOrNull { it.kind == TrackKind.SUBTITLES && it.selected } ?: return
    val file = track.file ?: return
    val added = subtitleFile?.let(Uri::parse)
    val source = replaced[file]?.source ?: file
    subtitleLetters = letters
    ask {
      val copy = legible(source, beside[source] ?: added, letters) ?: source
      replace(track, copy, source)
      replaced[copy] = Replaced(source, replaced[file]?.number ?: track.id)
    }
  }

  fun setSubtitleSpeed(times: Double) = ask { put("sub-speed", times.toString()) }

  /** On the phone the engine finds the subtitles next to a video by itself. On a PC it can't look. */
  private fun addFromPc(video: Video, seen: Seen?) {
    scope.launch(Dispatchers.IO) {
      val files = app.pcs.beside(video)
      if (files.isEmpty()) return@launch
      ask {
        files.forEachIndexed { i, uri ->
          if (_video.value !== video) return@ask
          val source = uri.source(app) ?: return@forEachIndexed
          beside[source] = uri
          val first = i == 0 && seen?.subtitles == null && seen?.subtitleFile == null
          command("sub-add", source, if (first) "select" else "auto", uri.lastPathSegment.orEmpty())
        }
        // Remembered by its number, which only now means anything
        seen?.subtitles?.let { if (seen.subtitleFile == null) setPropertyString("sid", it) }
      }
    }
  }

  fun setSubtitleDelay(seconds: Double) = ask { setPropertyDouble("sub-delay", seconds) }

  /** Where the subtitles fitted, for those that drift away from the video. */
  private val _anchor = MutableStateFlow<Drift.Anchor?>(null)
  val anchor: StateFlow<Drift.Anchor?> = _anchor.asStateFlow()

  /** They fit here. The second time, at another place, it is known how fast they have to go. False if the two are too close together. */
  fun fitsHere(): Boolean {
    val here = Drift.Anchor(positionMs.value / 1000.0, subtitleDelay.value, subtitleSpeed.value)
    val first = _anchor.value
    if (first == null) {
      _anchor.value = here
      return true
    }
    val (speed, delay) = Drift.between(first, here) ?: return false
    _anchor.value = null
    setSubtitleSpeed(speed)
    setSubtitleDelay(delay)
    return true
  }

  fun forgetAnchor() {
    _anchor.value = null
  }

  /** Shows a line of the subtitles, to see how they look. */
  fun findSubtitles() = ask { if (getPropertyString("sub-text").isNullOrBlank()) command("sub-seek", "1") }

  val subtitlesOn: Boolean get() = tracks.value.any { it.kind == TrackKind.SUBTITLES && it.selected }

  private fun help(untilMs: Long) {
    if (_helpUntilMs.value != null) return
    if (subtitlesOn) return
    val track = Track.helper(tracks.value, Locale.getDefault().language) ?: return
    ask { setPropertyString("sid", track.id.toString()) }
    _helpUntilMs.value = untilMs
  }

  private fun endHelp() {
    _helpUntilMs.value = null
    ask { setPropertyString("sid", "no") }
  }

  private fun setDecoding(how: Decoding) {
    val software = how == Decoding.SOFTWARE || (how == Decoding.AUTO && chipGaveUp)
    ask {
      // The engine goes over to software by itself where the chip can't
      setPropertyString("hwdec-codecs", if (how == Decoding.HARDWARE) "all" else "h264,vc1,hevc,vp8,vp9,av1,mpeg2video")
      // What is to be changed has to come back from the chip
      setPropertyString("hwdec", if (software) "no" else if (app.settings.now.deinterlace) "mediacodec-copy" else "mediacodec,mediacodec-copy")
    }
  }

  /** Up to which second of the video its decoder has read. */
  private fun MPV.readTo(): Double? =
    getPropertyNode("demuxer-cache-state")?.get("ts-per-stream")?.asArray()?.firstOrNull { it["type"]?.asString() == "video" }?.get("reader-pts")?.asDouble()

  /** Some chips neither show a picture nor say that they can't. Then software takes over, for this video. */
  private fun watchTheChip() {
    chipWatch?.cancel()
    val back = returning
    chipWatch = scope.launch {
      // Where the file is open already, there is something to show at once, or never
      delay(if (back) 1_000 else 5_000)
      var before: Double? = null
      while (true) {
        val now = answer { readTo() }
        // From the last whole picture before it to the one that is wanted there can be hundreds of others. As long as it comes nearer, nothing is stuck
        val comes = now != null && now != before && now * 1000 < goingToMs + BEYOND_MS
        // What is far away may only be late
        val late = _video.value?.streamed == true && (!_loaded.value || waiting.value)
        if (!comes && !late) break
        before = now
        delay(1_000)
      }
      if (surface == null || _soundOnly.value || chipGaveUp || app.settings.now.decoding != Decoding.AUTO) return@launch
      // Where one can't go back in a stream, a picture that comes back has to wait for the next whole one
      if (back && answer { getPropertyBoolean("seekable") } == false) return@launch
      Log.w(TAG, "the video chip got stuck with ${_video.value?.named}, software goes on")
      chipGaveUp = true
      val to = goingToMs
      ask {
        setPropertyString("hwdec", "no")
        command("seek", (to / 1000.0).toString(), "absolute+exact")
      }
    }
  }

  /** Subtitles make room for what lies over the video: they end at [highest] percent of its height, or above. */
  fun raiseSubtitles(highest: Int) {
    if (this.highest == highest) return
    this.highest = highest
    setLook(app.settings.now.subtitleLook)
  }

  /** Some things are only looked at when a track begins. */
  private fun MPV.again(what: String) {
    val now = getPropertyString(what)?.takeIf { it != "no" && it != "auto" } ?: return
    setPropertyString(what, "no")
    setPropertyString(what, now)
  }

  private fun setLook(look: SubtitleLook) {
    val raised = highest < 100
    // Two languages share the edge that they grow from, so each gets a place for its lower end: one of them at the top,
    // as far from the edge as the other, and below the title while that is there
    val two = tracks.value.any { it.second }
    val upper = ((if (raised) 15 else 0) + 12 * look.scale).roundToInt().coerceAtMost(50)
    val hangs = look.atTop && !two
    val comfort = app.settings.now.comfort
    ask {
      setPropertyDouble("sub-scale", look.scale)
      setPropertyDouble("secondary-sub-scale", look.scale)
      setPropertyInt("sub-pos", if (hangs) 100 else if (look.atTop) upper else minOf(look.position, highest))
      setPropertyInt("secondary-sub-pos", if (look.atTop) highest else upper)
      put("sub-align-y", if (hangs) "top" else "bottom")
      put("sub-margin-y", if (hangs && raised) "130" else "34")
      // White letters would be the brightest thing on the screen
      put("sub-color", if (look.colour == Ink.WHITE && comfort != Comfort.OFF) "#FFE8CFA8" else SubtitleInks.of(look.colour))
      put("sub-border-style", if (look.border == Edge.BOX) "background-box" else "outline-and-shadow")
      put("sub-back-color", if (look.border == Edge.BOX) "#B0000000" else "#FF000000")
      put("sub-outline-size", when (look.border) { Edge.OUTLINE, Edge.BOX -> "1.65"; Edge.SHADOW, Edge.NONE -> "0" })
      put("sub-shadow-offset", when (look.border) { Edge.SHADOW -> "3"; Edge.BOX -> "4"; else -> "0" })
      setPropertyBoolean("sub-bold", look.bold)
      put("sub-font", LetterFiles.nameOf(look.letters))
      // 960 is the whole width of what the engine measures in, and there is one at each side
      put("sub-margin-x", "${maxOf(19, 480 * (100 - look.width) / 100)}")
      if (look.everywhere) getPropertyString("sub-ass-extradata")?.let { lastSides = Track.sides(it, look.width) }
      val style = listOfNotNull(if (look.wrap) "WrapStyle=0" else "WrapStyle=2", lastSides.takeIf { look.everywhere }).joinToString(",")
      put("sub-ass-style-overrides", style)
      put("sub-ass-override", if (look.everywhere) "force" else "scale")
      put("sub-filter-sdh", if (look.onlySpeech) "yes" else "no")
      put("sub-filter-sdh-harder", if (look.onlySpeech) "yes" else "no")
      val other = (lastStyle != null && lastStyle != style) || (lastSpeech != null && lastSpeech != look.onlySpeech)
      lastStyle = style
      lastSpeech = look.onlySpeech
      if (other) again("sid")
    }
  }

  // Remembering

  fun remember(done: Boolean = false) {
    val video = _video.value ?: return
    if (!_loaded.value) return
    val duration = durationMs.value.takeIf { it > 0 } ?: video.durationMs
    val helping = _helpUntilMs.value != null
    val ended = done || _ended.value
    val file = subtitleFile
    val letters = subtitleLetters
    val sound = soundFile
    ask {
      val position = ms(prop["time-pos"])
      val finished = ended || Seen.isDone(position, duration)
      val seen = Seen(
        positionMs = if (finished) 0 else position,
        durationMs = duration,
        at = System.currentTimeMillis(),
        done = finished,
        // Its number means nothing before the file is added again
        audio = if (sound != null) null else getPropertyString("aid")?.takeIf { it != "auto" },
        subtitles = if (helping) "no" else getPropertyString("sid")?.takeIf { it != "auto" }?.let(::numberInVideo),
        subtitleFile = file,
        letters = letters,
        soundFile = sound,
        subtitleSpeed = getPropertyDouble("sub-speed") ?: 1.0,
        secondSubtitles = getPropertyString("secondary-sid")?.takeIf { it != "no" && it != "auto" },
        speed = _speed.value,
        hdr = Light.isHdr(getPropertyString("video-params/gamma")) || (_soundOnly.value && app.seen.now[video.key]?.hdr == true),
        subtitleDelay = getPropertyDouble("sub-delay") ?: 0.0,
        soft = app.seen.now[video.key]?.soft == true,
      )
      app.seen.change { all -> all.with(video.key, seen) }
    }
  }

  /** A track that was put in the place of another goes by the number of that one, which is there when the video opens. */
  private fun numberInVideo(id: String): String =
    tracks.value.firstOrNull { it.kind == TrackKind.SUBTITLES && "${it.id}" == id }?.file?.let { replaced[it]?.number }?.toString() ?: id

  /** All that the engine itself can decode and open: the names of codecs, and of kinds of files. */
  suspend fun abilities(): Pair<List<String>, List<String>> = answer {
    val codecs = mpv.getPropertyNode("decoder-list")?.asArray().orEmpty().mapNotNull { it["codec"]?.asString() }.distinct().sorted()
    val files = mpv.getPropertyNode("demuxer-lavf-list")?.asArray().orEmpty().mapNotNull { it.asString() }.distinct().sorted()
    codecs.chunked(120).forEach { Log.i(TAG, "can decode ${it.joinToString(",")}") }
    codecs to files
  }

  /** For the page of details. */
  suspend fun details(): List<Pair<String, String>> = answer {
    val video = _video.value ?: return@answer emptyList()
    val hardware = decoder.value?.takeIf { it != "no" && it.isNotEmpty() }
    listOfNotNull(
      tr("File") to video.name,
      video.path?.takeIf { !video.hidden }?.let { tr("Folder") to it.substringBeforeLast('/') },
      Called.file(mpv.getPropertyString("file-format"), video.name)?.let { tr("Type") to it },
      video.size.takeIf { it > 0 }?.let { tr("Size") to size(it) },
      mpv.getPropertyInt("video-params/w")?.let { tr("Resolution") to "$it × ${mpv.getPropertyInt("video-params/h")}" },
      mpv.getPropertyDouble("container-fps")?.let { tr("Frame rate") to Called.rate(it) },
      Called.codec(mpv.getPropertyString("current-tracks/video/codec"))?.let { tr("Video") to it },
      if (hdr.value) tr("Brightness") to (if (_shines.value) tr("HDR, up to {0} nits", peak) else tr("HDR, adjusted to a normal screen")) else null,
      Called.codec(mpv.getPropertyString("current-tracks/audio/codec"))?.let { codec ->
        val channels = Called.channels(mpv.getPropertyInt("audio-params/channel-count"))
        tr("Sound") to listOfNotNull(codec, channels, mpv.getPropertyInt("audio-params/samplerate")?.let(Called::pitch)).listed()
      },
      if (pictureless.value) null else tr("Decoded by") to if (hardware != null) tr("Your phone's video chip") else tr("Software"),
      (startMs / 1000.0).takeIf { it > 0 }?.let { tr("Opened in") to tr("{0} s", String.format(Locale.ROOT, "%.2f", it)) },
    )
  }

  private fun ms(seconds: Double?): Long = ((seconds ?: 0.0) * 1000).toLong().coerceAtLeast(0)

  fun settings(change: (Settings) -> Settings) = app.settings.change(change)

  companion object {
    private const val TAG = "Mira"
    private const val DAY = 24 * 60 * 60 * 1000L
    private const val FADE_MS = 12_000L
    private const val IN_SILENCE = 4.0

    /** So far beyond the wanted place a chip may have read without showing anything. */
    private const val BEYOND_MS = 5_000L

    /** An even number, so that the picture is as large as before. */
    private const val REDRAWS = 6

    /** Two days are enough to forget. In the first minute and a half there is nothing to forget yet. */
    fun awaySince(seen: Seen, now: Long): Away? {
      val days = ((now - seen.at) / DAY).toInt()
      return if (seen.done || seen.at <= 0 || seen.positionMs < 90_000 || days < 2) null else Away(days, seen.positionMs)
    }
  }
}

/** Never more often than this, and never late with the last one. Unlike "sample" it sleeps while nothing comes, instead of looking again and again. */
private fun <T> Flow<T>.atMostEvery(ms: Long): Flow<T> = conflate().transform {
  emit(it)
  delay(ms)
}

/** The engine brings menus and a console for a computer. Mira has its own, and each of these is a thread that waits for nothing. */
internal fun MPV.withoutExtras() {
  listOf(
    "osc", "ytdl", "load-stats-overlay", "load-console", "load-auto-profiles", "load-select", "load-positioning", "load-commands", "load-context-menu", "clipboard-enable",
  ).forEach { setOptionString(it, "no") }
}
