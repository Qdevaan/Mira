package com.mira.player.player

import android.net.Uri
import android.os.Process
import android.util.Log
import com.mira.player.App
import com.mira.player.data.Kept
import com.mira.player.data.Spoken
import com.mira.player.data.Trouble
import com.mira.player.data.Video
import com.mira.player.loading.Fetch
import com.mira.player.loading.Part
import com.mira.player.loading.Place
import com.mira.player.tr
import `is`.xyz.mpv.MPV
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Subtitles from what is said in a video. All of it happens on the phone: the sound is taken from the video piece by piece, a little ahead
 * of where one watches, and written down. What was written once is kept, and goes on by itself the next time.
 */
class Hearing(private val app: App, private val player: Player, private val scope: CoroutineScope) {
  /** What does the listening. It is fetched once, when it is first wanted. The checksum tells whether it is what it should be. */
  enum class Model(val file: String, val bytes: Long, val sha256: String) {
    QUICK("ggml-base-q5_1.bin", 59_707_625, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"),
    EXACT("ggml-small-q5_1.bin", 190_085_487, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb"),
  }

  sealed interface State {
    /** Of what does the listening, from 0 to 1. */
    data class Fetching(val part: Float) : State
    data object Begins : State

    /** There are lines until [untilMs]. [rests] while it is far enough ahead. */
    data class Writes(val untilMs: Long, val rests: Boolean) : State
    data object Done : State
    data class Failed(val why: String) : State
  }

  private val _state = MutableStateFlow<State?>(null)
  val state = _state.asStateFlow()

  private var job: Job? = null

  /** There is more in the file than what is shown, because other subtitles were chosen meanwhile. */
  @Volatile private var stale = false

  /** What was stopped by hand doesn't begin again by itself. */
  private var stopped: String? = null

  private var goesOn = false

  /** From now on, subtitles that aren't whole yet are written on when they are chosen. */
  fun goOn() {
    if (goesOn) return
    goesOn = true
    player.video.map { it?.address }.distinctUntilChanged().onEach {
      halt()
      stopped = null
    }.launchIn(scope)
    // Where the last time ended. When the tracks change meanwhile, such as when software takes over from the chip, it waits anew
    scope.launch {
      combine(player.tracks, player.loaded) { tracks, loaded -> tracks.firstOrNull { loaded && it.kind == TrackKind.SUBTITLES && it.selected }?.file }
        .distinctUntilChanged().collectLatest { file ->
          val folder = file?.let(::File)?.takeIf(::isOurs)?.parentFile ?: return@collectLatest
          val video = player.video.value ?: return@collectLatest
          if (stale) {
            stale = false
            player.showLines(folder.resolve(LINES), video, choose = false)
          }
          if (job?.isActive == true || stopped == folder.path) return@collectLatest
          val spoken = withContext(Dispatchers.IO) { read(folder) } ?: return@collectLatest
          // First the video has to get going
          delay(5_000)
          if (player.video.value?.address != video.address || job?.isActive == true || stopped == folder.path) return@collectLatest
          if (!spoken.isWhole(video.length()) && has(model(spoken.how))) start(spoken.how, byHand = false)
        }
    }
  }

  fun has(model: Model) = file(model).length() == model.bytes

  fun start(how: Spoken.How, byHand: Boolean = true) {
    val video = player.video.value ?: return
    val before = job
    before?.cancel()
    stopped = null
    _state.value = State.Begins
    job = scope.launch(Dispatchers.IO) {
      before?.join()
      try {
        val model = file(model(how))
        if (!has(model(how))) fetch(model(how), model)
        _state.value = State.Begins
        write(video, how, model, byHand)
        _state.value = State.Done
      } catch (halted: CancellationException) {
        throw halted
      } catch (broken: Exception) {
        Log.w(TAG, "can't write down what is said", broken)
        _state.value = State.Failed((broken as? IOException)?.let(Fetch::why) ?: tr("Something went wrong."))
      }
    }
  }

  fun stop() {
    val video = player.video.value
    val folder = video?.let { player.tracks.value.firstOrNull { it.kind == TrackKind.SUBTITLES && it.selected }?.file }?.let(::File)?.takeIf(::isOurs)?.parentFile
    halt()
    stopped = folder?.path
  }

  private fun halt() {
    job?.cancel()
    job = null
    stale = false
    _state.value = null
  }

  // What was written

  private fun folder(video: Video, how: Spoken.How): File {
    val name = MessageDigest.getInstance("SHA-256").digest("${video.key}|$how".toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    return root(app).resolve(name)
  }

  private fun read(folder: File): Spoken? = runCatching { Kept.JSON.decodeFromString(Spoken.serializer(), folder.resolve(NOTES).readText()) }.getOrNull()

  private fun keep(folder: File, spoken: Spoken) {
    folder.mkdirs()
    for ((name, text) in listOf(NOTES to Kept.JSON.encodeToString(Spoken.serializer(), spoken), LINES to spoken.srt())) {
      val new = folder.resolve("$name.new")
      new.writeText(text)
      if (!new.renameTo(folder.resolve(name))) throw IOException("can't write ${folder.resolve(name)}")
    }
  }

  // The work

  private fun Video.length() = player.durationMs.value.takeIf { it > 0 } ?: durationMs

  private suspend fun write(video: Video, how: Spoken.How, model: File, byHand: Boolean) = coroutineScope {
    val length = video.length()
    if (length <= 0) throw Trouble(tr("This video has no end, so nothing can be written down."))
    val folder = folder(video, how)
    var spoken = (read(folder) ?: Spoken(how)).copy(video = video.key.takeIf { !video.hidden })
    var choose = byHand
    suspend fun show() {
      stale = !player.showLines(folder.resolve(LINES), video, choose)
      choose = false
    }
    if (byHand && spoken.lines.isNotEmpty()) show()
    if (spoken.isWhole(length)) return@coroutineScope
    val sound = Pieces(app, video)
    val ears = Ears.Pair(model)
    // Neither can be interrupted, only told to end
    val halt = launch(Dispatchers.Default) {
      try {
        awaitCancellation()
      } finally {
        ears.stop()
      }
    }
    try {
      if (!ears.works) throw Trouble(tr("There isn't enough memory for this. Close other apps and try again."))
      while (true) {
        val at = player.positionMs.value
        val whole = app.settings.now.hearAll
        val next = spoken.next(at, length, whole)
        if (next == null) {
          if (spoken.isWhole(length)) break
          _state.value = State.Writes(spoken.until(at) ?: at, rests = true)
          delay(1_000)
          continue
        }
        _state.value = if (spoken.parts.isEmpty()) State.Begins else State.Writes(spoken.until(at) ?: at, rests = false)
        val samples = sound.take(next.fromMs, next.toMs)
        currentCoroutineContext().ensureActive()
        val heard = if (Spoken.isSilent(samples)) Ears.Heard(null, emptyList()) else hear(ears, samples, spoken)
        currentCoroutineContext().ensureActive()
        if (heard == null) throw Trouble(tr("Something went wrong."))
        val said = Spoken.tidy(Spoken.tight(heard.lines.map { Spoken.Said(next.fromMs + it.fromMs, next.fromMs + it.toMs, it.text) }, next.fromMs, samples))
        val (lines, until) = Spoken.whole(said, next.fromMs, next.toMs, last = next.toMs >= length || spoken.parts.any { it.fromMs == next.toMs })
        // A few words may be a song in another language
        spoken = spoken.with(next.fromMs, until, lines, heard.language.takeIf { lines.size >= 3 })
        keep(folder, spoken)
        currentCoroutineContext().ensureActive()
        if (lines.isNotEmpty()) show()
      }
    } finally {
      halt.cancel()
      ears.close()
      sound.close()
      // The words of private videos aren't kept where others could read them
      if (video.hidden) folder.deleteRecursively()
    }
  }

  private fun hear(ears: Ears.Pair, samples: ShortArray, spoken: Spoken): Ears.Heard? {
    val own = Process.getThreadPriority(Process.myTid())
    // The video goes first. What it starts to help is as patient
    Process.setThreadPriority(PATIENT)
    try {
      val language = spoken.how.language.ifEmpty { spoken.language }
      // These don't put spaces between words, so there is nowhere to break a line
      return ears.hear(samples, language, spoken.how.english, most = if (!spoken.how.english && language in setOf("zh", "ja", "th", "yue", "my", "lo", "km")) 0 else LETTERS)
    } finally {
      Process.setThreadPriority(own)
    }
  }

  // What does the listening

  private fun file(model: Model) = app.filesDir.resolve("ears/${model.file}")

  private suspend fun fetch(model: Model, into: File) {
    _state.value = State.Fetching(0f)
    into.parentFile!!.mkdirs()
    val part = File(into.path + ".part")
    if (part.length() > model.bytes) part.delete()
    if (into.parentFile!!.usableSpace < model.bytes - part.length() + SPARE) throw Trouble(tr("There isn't enough space on the phone."))
    Fetch(1).run(listOf(Part(0, "$FROM/${model.file}", 0, model.bytes - 1))) {
      object : Place {
        private val out = FileOutputStream(part, true)
        override var held = part.length()

        override fun write(bytes: ByteArray, count: Int) {
          out.write(bytes, 0, count)
          held += count
          _state.value = State.Fetching(held.toFloat() / model.bytes)
        }

        override fun done() = Unit
        override fun close() = out.close()
      }
    }
    val digest = MessageDigest.getInstance("SHA-256")
    part.inputStream().use { stream ->
      val buffer = ByteArray(1 shl 16)
      while (true) digest.update(buffer, 0, stream.read(buffer).takeIf { it >= 0 } ?: break)
    }
    if (digest.digest().joinToString("") { "%02x".format(it) } != model.sha256) {
      part.delete()
      throw Trouble(tr("What arrived isn't what it should be, so it was thrown away. Try again later."))
    }
    if (!part.renameTo(into)) throw IOException("can't write $into")
  }

  companion object {
    private const val TAG = "Mira"
    private const val NOTES = "notes.json"
    private const val LINES = "lines.srt"

    /** So many fit into two lines. */
    private const val LETTERS = 80

    private const val PATIENT = 4
    private const val SPARE = 100L * 1024 * 1024

    /** Always the same version of it. */
    private const val FROM = "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1"

    fun model(how: Spoken.How) = if (how.exact) Model.EXACT else Model.QUICK

    private fun root(app: App) = app.filesDir.resolve("heard")

    /** All that was written down so far, by the videos it belongs to. Not on the main thread. */
    fun all(app: App): Map<String, List<Spoken.Said>> = root(app).listFiles().orEmpty()
      .mapNotNull { folder -> runCatching { Kept.JSON.decodeFromString(Spoken.serializer(), folder.resolve(NOTES).readText()) }.getOrNull() }
      .filter { it.video != null && it.lines.isNotEmpty() }.associate { it.video!! to it.lines }

    fun isOurs(file: File) = file.name == LINES && file.parentFile?.parentFile?.name == "heard"
  }
}

/** Pieces of a video's sound, as the ears want it: one channel, 16000 times a second. A second engine reads them, faster than one could listen. */
private class Pieces(private val app: App, private val video: Video) : AutoCloseable {
  private val folder = app.cacheDir.resolve("pieces").apply { mkdirs() }
  private val file = folder.resolve("piece.pcm")

  private val mpv = MPV(app, configDir = folder.path, cacheDir = folder.path).apply {
    withoutExtras()
    setOptionString("msg-level", "all=error")
    setPropertyString("idle", "yes")
    setPropertyBoolean("pause", false)
    setOptionString("vid", "no")
    setOptionString("sid", "no")
    setOptionString("sub-auto", "no")
    setOptionString("audio-display", "no")
    setOptionString("vo", "null")
    setOptionString("ao", "pcm")
    setOptionString("ao-pcm-file", file.path)
    setOptionString("ao-pcm-waveheader", "no")
    setOptionString("audio-format", "s16")
    setOptionString("audio-samplerate", "16000")
    setOptionString("audio-channels", "mono")
    setOptionString("gapless-audio", "no")
    setOptionString("keep-open", "no")
    setOptionString("tls-verify", "yes")
    setOptionString("tls-ca-file", app.filesDir.resolve("cacert.pem").path)
    setOptionString("demuxer-max-bytes", "16MiB")
    setOptionString("demuxer-max-back-bytes", "1MiB")
  }

  suspend fun take(fromMs: Long, toMs: Long): ShortArray {
    file.delete()
    val source = video.source(app, closeAfter = true) ?: throw Trouble(tr("This video can't be opened."))
    // The language that one listens to. What comes from a file of its own isn't in the video
    val track = App.app.player.tracks.value.firstOrNull { it.kind == TrackKind.AUDIO && it.selected && it.file == null }?.id
    mpv.setPropertyString("aid", track?.toString() ?: "auto")
    mpv.setPropertyString("start", (fromMs / 1000.0).toString())
    mpv.setPropertyString("length", ((toMs - fromMs) / 1000.0).toString())
    val end = withTimeoutOrNull(WAIT_MS) {
      mpv.eventFlow.onSubscription { mpv.command("loadfile", source) }.first { it.first == MPV.mpvEvent.MPV_EVENT_END_FILE }
    } ?: throw Trouble(tr("The sound of this video can't be read."))
    if (end.second["reason"]?.asString() == "error") throw Trouble(tr("The sound of this video can't be read."))
    // The last of it may still be on its way into the file
    var size = -1L
    while (file.length() != size) {
      size = file.length()
      delay(40)
    }
    if (size <= 0) return ShortArray(0)
    val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    return ShortArray(bytes.remaining()).also(bytes::get).also { file.delete() }
  }

  override fun close() {
    mpv.close()
    folder.deleteRecursively()
  }

  private companion object {
    const val WAIT_MS = 60_000L
  }
}
