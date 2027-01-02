package com.mira.player.loading

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.os.SystemClock
import android.util.Log
import com.mira.player.BuildConfig
import com.mira.player.data.Codec
import com.mira.player.data.FileKind
import com.mira.player.data.IsPage
import com.mira.player.data.Kept
import com.mira.player.data.Line
import com.mira.player.data.Lines
import com.mira.player.data.Links
import com.mira.player.data.Loadable
import com.mira.player.data.Loose
import com.mira.player.data.Names
import com.mira.player.data.Offering
import com.mira.player.data.Offerings
import com.mira.player.data.Online
import com.mira.player.data.Piece
import com.mira.player.data.Refused
import com.mira.player.data.Rendition
import com.mira.player.data.Seen
import com.mira.player.data.Settings
import com.mira.player.data.Trouble
import com.mira.player.data.Web
import com.mira.player.data.WebFile
import com.mira.player.data.bits
import com.mira.player.tr
import com.mira.player.ui.size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

enum class Stage { WAITING, LOADING, JOINING, PAUSED, DONE, FAILED }

@Serializable
data class Download(
  val id: String,
  val address: String,
  /** Without what kind of file it is. */
  val name: String,
  val at: Long,
  /** The ids of what one chose. No picture means only the sound. */
  val picture: String? = null,
  val sounds: List<String> = emptyList(),
  val subtitles: List<String> = emptyList(),
  /** The language to look for subtitles in, at OpenSubtitles.com. */
  val online: String? = null,
  /** Such as "1080p". */
  val label: String = "",
  val stage: Stage = Stage.WAITING,
  /** In bytes. Of a stream only about, and 0 if nobody knows. */
  val size: Long = 0,
  val held: Long = 0,
  val part: Float = 0f,
  val trouble: String? = null,
  /** The finished file. */
  val saved: String? = null,
  /** Only for a single file: where it is written to, and how much of each part is there. */
  val single: Boolean = false,
  val sound: Boolean = false,
  val place: String? = null,
  /** What the server calls this state of the file. */
  val tag: String? = null,
  val parts: List<Long> = emptyList(),
  /** One said that this one needn't wait for Wi-Fi. */
  val anywhere: Boolean = false,
  /** The web page it came from, and whose post that is. */
  val page: String? = null,
  val by: String? = null,
  /** Only until it is finished: the files that belong together. */
  val loose: List<Loose> = emptyList(),
  val seconds: Double = 0.0,
  /** Null for what older versions downloaded. Then it is a video, or [sound]. */
  val kind: FileKind? = null,
  /** One of many that were added at once. What there is to be had is only looked up when it is its turn. */
  val blind: Boolean = false,
  /** The folder that one picked for it. */
  val into: String? = null,
  /** What the app's own browser called itself when this was begun there. */
  val browser: String? = null,
  /** The address of a picture of it. */
  val still: String? = null,
  /** Not before this time, in ms since 1970. */
  val due: Long = 0,
  /** For those that were moved in the queue. The others go by [at]. */
  val turn: Long = 0,
  /** Doesn't wait for the others. */
  val now: Boolean = false,
) {
  val what: FileKind get() = kind ?: if (sound) FileKind.SOUND else FileKind.VIDEO
  val order: Long get() = if (turn != 0L) turn else at
}

/** Gets videos from the internet, a few at a time, each over several connections. */
class Downloads(private val context: Context, private val settings: Kept<Settings>, private val seen: Kept<Map<String, Seen>>, private val scope: CoroutineScope) {
  private val kept = Kept(context.filesDir.resolve("downloads.json"), ListSerializer(Download.serializer()), emptyList(), scope)

  /** The last one first. */
  val all = kept.flow

  /** What is going on, in bytes per second. [past] is how fast it was in the last half minute, twice a second. */
  data class Now(val id: String, val held: Long, val size: Long, val part: Float, val speed: Long, val connections: Int, val past: List<Long> = emptyList())

  /** By their ids. */
  private val _now = MutableStateFlow<Map<String, Now>>(emptyMap())
  val now = _now.asStateFlow()

  /** Whether anything is going on. */
  private val _busy = MutableStateFlow(false)
  val busy = _busy.asStateFlow()

  private val wake = Channel<Unit>(Channel.CONFLATED)
  private val running: MutableMap<String, Job> = ConcurrentHashMap()

  /** Whether each byte may cost something, as with mobile data. */
  private val _metered = MutableStateFlow(false)
  val metered = _metered.asStateFlow()

  /** Whether there is a network at all. */
  private val _online = MutableStateFlow(true)
  val online = _online.asStateFlow()
  private val network = context.getSystemService(ConnectivityManager::class.java)
  private val pace = Pace { settings.now.speedLimit * 1024L }

  init {
    // Whatever was going on when the app was closed goes on
    kept.change { all -> all.map { if (it.stage == Stage.LOADING || it.stage == Stage.JOINING) it.copy(stage = Stage.WAITING) else it } }
    scope.launch {
      for (go in wake) {
        while (true) {
          val waiting = kept.now.filter { it.stage == Stage.WAITING && it.id !in running && it.due <= System.currentTimeMillis() }
          // What is only being put together doesn't keep the next one waiting
          val loads = kept.now.count { it.id in running && it.stage != Stage.JOINING }
          val next = if (_online.value) Queue.next(waiting.filter(::mayLoad), settings.now.downloads.coerceIn(1, MOST_AT_ONCE) - loads) else emptyList()
          next.forEach(::begin)
          if (running.isNotEmpty()) {
            // One is finished, or there is another one
            wake.receive()
          } else {
            // What was going on a moment ago goes on by itself once the tunnel ends
            if (_online.value || waiting.isEmpty() || !_busy.value) break
            withTimeoutOrNull(TUNNEL_MS) { wake.receive() } ?: break
          }
        }
        _busy.value = false
        Later.plan(context, this@Downloads)
      }
    }
    runCatching {
      _metered.value = network.isActiveNetworkMetered
      _online.value = network.activeNetwork != null
      network.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        private var last: Network? = null

        override fun onAvailable(which: Network) {
          if (last != null && last != which) Web.anew()
          last = which
        }

        override fun onCapabilitiesChanged(which: Network, can: NetworkCapabilities) = seeNetwork(true, !can.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        override fun onLost(which: Network) = seeNetwork(false, _metered.value)
      })
    }.onFailure { Log.w("Mira", "Android doesn't tell about the network", it) }
  }

  private fun begin(one: Download) {
    _busy.value = true
    if (running.isEmpty()) Loading.start(context)
    val job = scope.launch(start = CoroutineStart.LAZY) { work(one) }
    running[one.id] = job
    job.invokeOnCompletion {
      running.remove(one.id, job)
      _now.update { it - one.id }
      wake.trySend(Unit)
    }
    job.start()
    // Paused in the moment before it began
    if (kept.now.none { it.id == one.id && it.stage != Stage.PAUSED }) job.cancel()
  }

  fun mayLoad(one: Download) = !_metered.value || one.anywhere || settings.now.loadAnywhere

  /** From Wi-Fi to mobile data, what nobody allowed waits. */
  private fun seeNetwork(online: Boolean, metered: Boolean) {
    val back = online && !_online.value
    val changed = _metered.value != metered
    _online.value = online
    _metered.value = metered
    if (changed && metered) {
      kept.now.filter { it.stage == Stage.LOADING && !mayLoad(it) }.forEach { one ->
        change(one.id) { if (it.stage == Stage.LOADING) it.copy(stage = Stage.WAITING) else it }
        running[one.id]?.cancel()
      }
    }
    if (back || changed && !metered) start()
  }

  /** Waits for the network, if there is none. */
  private suspend fun back(): Boolean {
    if (Fetch.isOnline()) return false
    return withTimeoutOrNull(TUNNEL_MS) { while (!Fetch.isOnline()) delay(1_000) } != null
  }

  /** Without waiting for Wi-Fi. */
  fun goAnyway(id: String) {
    change(id) { it.copy(anywhere = true) }
    goOn(id)
  }

  /** At once, however many there are already, and whatever time it was meant for. */
  fun goNow(id: String) {
    change(id) { it.copy(now = true, due = 0) }
    goOn(id)
  }

  /** The next one. */
  fun goFirst(id: String) {
    change(id) { one -> one.copy(turn = (kept.now.filter { it.stage != Stage.DONE }.minOfOrNull { it.order } ?: one.order) - 1) }
    start()
  }

  /** Goes on with what is waiting. */
  fun start() {
    if (kept.now.any { it.stage == Stage.WAITING }) wake.trySend(Unit)
  }

  fun add(offering: Offering, name: String, picture: Rendition?, sounds: List<Rendition>, subtitles: List<Rendition>, online: String?, anywhere: Boolean, into: String? = null, due: Long = 0) {
    val at = System.currentTimeMillis()
    // Of a file one may want the sound alone
    val file = offering.file?.takeIf { sounds.isEmpty() }
    val one = chosen(
      Download(at.toString(36), offering.address, Offerings.clean(name), at, online = online, anywhere = anywhere, page = offering.page, by = offering.by, into = into, browser = offering.browser, still = offering.still, due = due),
      offering, file, picture, sounds, subtitles,
    )
    // The same file from a new address, because the old one ran out. What is there of it already needn't come again
    val old = file?.let { kept.now.firstOrNull { old -> Queue.isSame(old, one) } }
    if (old != null) {
      change(old.id) { it.copy(address = one.address, page = one.page, browser = one.browser, anywhere = it.anywhere || one.anywhere, stage = Stage.WAITING, trouble = null, due = due) }
    } else {
      kept.change { listOf(one) + it }
    }
    start()
    if (due > at) Later.plan(context, this)
  }

  /** Many at once. Each is looked at when it is its turn, and then gets the quality that one usually takes. */
  fun addAll(all: List<Loadable>, page: String?, anywhere: Boolean, due: Long = 0) {
    val at = System.currentTimeMillis()
    // The first of them begins first, and the last one is at the top
    val new = all.mapIndexed { n, one ->
      Download(
        (at + n).toString(36), one.address, Offerings.clean(one.name), at + n, label = one.ending.uppercase(), single = true, kind = one.kind, sound = one.kind == FileKind.SOUND,
        anywhere = anywhere, page = page, browser = page?.let { Web.browserOf(one.address) }, blind = true, due = due,
      )
    }
    kept.change { new.reversed() + it }
    start()
    if (due > at) Later.plan(context, this)
  }

  private fun chosen(one: Download, offering: Offering, file: WebFile?, picture: Rendition?, sounds: List<Rendition>, subtitles: List<Rendition>) = one.copy(
    picture = picture?.id, sounds = sounds.map { it.id }, subtitles = subtitles.map { it.id },
    label = if (file != null) file.extension.uppercase() else picture?.label ?: tr("Sound"), size = offering.size(picture, sounds).coerceAtLeast(0),
    single = file != null, sound = file?.sound ?: (picture == null), kind = file?.kind ?: if (picture == null) FileKind.SOUND else FileKind.VIDEO,
    loose = offering.loose.takeIf { file == null }.orEmpty(), seconds = offering.seconds, blind = false,
  )

  private fun joining(id: String) {
    change(id) { if (it.stage == Stage.LOADING) it.copy(stage = Stage.JOINING) else it }
    wake.trySend(Unit)
  }

  private fun change(id: String, how: (Download) -> Download) = kept.change { all -> all.map { if (it.id == id) how(it) else it } }

  fun pause(id: String, why: String? = null) {
    change(id) { if (it.stage in GOING) it.copy(stage = Stage.PAUSED, trouble = why) else it }
    running[id]?.cancel()
  }

  fun pauseAll(why: String?) = kept.now.filter { it.stage in GOING }.forEach { pause(it.id, why) }

  fun goOn(id: String) {
    change(id) { if (it.stage == Stage.PAUSED || it.stage == Stage.FAILED) it.copy(stage = Stage.WAITING, trouble = null) else it }
    start()
  }

  /** All that were paused. What failed needs a look of its own. */
  fun goOnAll() = kept.now.filter { it.stage == Stage.PAUSED }.forEach { goOn(it.id) }

  /** What was finished once. The files stay where they are. */
  fun forget() = kept.change { all -> all.filter { it.stage != Stage.DONE } }

  /** What is finished stays on the phone, unless one wants it gone [too]. */
  fun remove(id: String, too: Boolean = false) {
    val one = kept.now.firstOrNull { it.id == id } ?: return
    val job = running[id]
    kept.change { all -> all.filter { it.id != id } }
    scope.launch {
      job?.cancelAndJoin()
      folder(id).deleteRecursively()
      if (too) one.saved?.let { Saving.discard(context, Uri.parse(it)) }
      if (one.stage != Stage.DONE) one.place?.let { Saving.discard(context, Uri.parse(it)) }
    }
  }

  private fun folder(id: String): File = (context.getExternalFilesDir(null) ?: context.filesDir).resolve("downloads/$id")

  /** What there is at an address that nobody looked at yet. */
  private fun look(one: Download): Download {
    val offering = Offerings.of(one.address, Build.VERSION.SDK_INT >= 34)
    val picture = offering.usualPicture(settings.now.quality)
    val sounds = if (offering.file != null) emptyList() else offering.usualSounds(picture, Locale.getDefault().language)
    val name = if (one.name == Offerings.clean(Links.nameOf(one.address)) || one.name.isEmpty()) offering.name else one.name
    change(one.id) { chosen(it, offering, offering.file, picture, sounds, emptyList()).let { now -> now.copy(name = name, into = now.into ?: settings.now.folders[now.what.name]) } }
    return kept.now.firstOrNull { it.id == one.id } ?: one
  }

  private suspend fun work(new: Download) {
    change(new.id) { if (it.stage == Stage.WAITING) it.copy(stage = Stage.LOADING, trouble = null) else it }
    if (kept.now.none { it.id == new.id && it.stage == Stage.LOADING }) return
    new.page?.let { page -> (new.loose.map { it.address } + new.address).forEach { Web.belongs(it, page, new.browser) } }
    val id = new.id
    try {
      val one = if (new.blind) look(new) else new
      currentCoroutineContext().ensureActive()
      val (saved, name) = if (one.single) single(one) else stream(one)
      val none = online(one, saved, name)
      change(one.id) { it.copy(stage = Stage.DONE, saved = saved.toString(), part = 1f, trouble = none, place = null, parts = emptyList(), loose = emptyList(), at = System.currentTimeMillis()) }
      Loading.tell(context, kept.now.firstOrNull { it.id == one.id } ?: return)
    } catch (stopped: CancellationException) {
      throw stopped
    } catch (failed: Exception) {
      currentCoroutineContext().ensureActive()
      Log.w("Mira", "a download failed", failed)
      // Without a network it waits for one
      if (failed is IOException && failed !is Trouble && failed !is Refused && !Fetch.isOnline()) {
        _online.value = false
        change(id) { it.copy(stage = Stage.WAITING) }
      } else {
        // A page isn't a file, but it can be opened
        change(id) { it.copy(stage = Stage.FAILED, trouble = Fetch.why(failed), now = false, page = if (failed is IsPage) it.address else it.page) }
      }
    }
  }

  private fun room(id: String, wanted: Long) {
    // What the others still need isn't free either
    val others = kept.now.filter { it.id != id && it.id in running }.sumOf { (it.size - it.held).coerceAtLeast(0) }
    val free = (StatFs((context.getExternalFilesDir(null) ?: context.filesDir).path).availableBytes - others).coerceAtLeast(0)
    if (wanted + SPARE > free) tight(wanted, free)
  }

  private fun tight(wanted: Long, free: Long): Nothing = throw Trouble(tr("There isn't enough room on your phone. This needs {0}, and {1} are free.", size(wanted + SPARE), size(free)))

  /** Tells twice a second how far it is, until it is stopped. Remembers it every few seconds, too. */
  private suspend fun watch(one: Download, fetch: Fetch?, size: Long, held: () -> Long, part: () -> Float, keep: (Download) -> Download) {
    var before = held()
    var at = SystemClock.elapsedRealtime()
    var speed = 0.0
    var round = 0
    val past = ArrayDeque<Long>()
    while (currentCoroutineContext().isActive) {
      delay(500)
      val now = held()
      val time = SystemClock.elapsedRealtime()
      val fast = (now - before) * 1000.0 / (time - at).coerceAtLeast(1)
      speed = if (round == 0) fast else speed * 0.8 + fast * 0.2
      before = now
      at = time
      past += speed.toLong()
      if (past.size > PAST) past.removeFirst()
      if (one.id in running) _now.update { it + (one.id to Now(one.id, now, size, part(), speed.toLong(), fetch?.now ?: 0, past.toList())) }
      if (++round % 6 == 0) change(one.id) { keep(it.copy(held = now, part = part())) }
    }
  }

  // A file as it is

  private suspend fun single(one: Download): Pair<Uri, String> {
    val file = Offerings.sizeOf(one.address)
    val extension = one.label.lowercase()
    val each = maxOf(MIN_PART, file.size / MOST_PARTS + 1)
    val count = if (file.parts) ((file.size + each - 1) / each).toInt() else 1
    var place = one.place?.let(Uri::parse)
    var held = one.parts
    var open = place?.let { runCatching { Saving.open(context, it) }.getOrNull() }
    // Without parts nothing can be gone on with, and what Android threw away in the meantime is gone
    if (open == null || held.size != count || !file.parts || one.size != file.size || one.tag != file.tag) {
      open?.close()
      place?.let { Saving.discard(context, it) }
      if (file.size > 0 && one.into == null) room(one.id, file.size)
      place = Saving.make(context, one.name, extension, one.what, one.into)
      held = List(count) { 0L }
      open = Saving.open(context, place)
      // On a memory card there may be less, or more
      if (one.into != null) Saving.room(open)?.let { free ->
        if (file.size + SPARE > free) {
          open.close()
          Saving.discard(context, place)
          tight(file.size, free)
        }
      }
      change(one.id) { it.copy(place = place.toString(), parts = held, size = file.size.coerceAtLeast(0), tag = file.tag, held = 0, part = 0f) }
    }
    val target = place!!
    val parts = AtomicLongArray(held.toLongArray())
    fun sum() = (0 until count).sumOf { parts.get(it) }
    fun part() = if (file.size > 0) sum().toFloat() / file.size else 0f
    fun keep(now: Download) = now.copy(held = sum(), part = part(), parts = List(count) { parts.get(it) })
    val channel = FileOutputStream(open.fileDescriptor).channel
    try {
      loading(one, List(count) { n -> if (file.parts) Part(n, one.address, n * each, minOf((n + 1) * each, file.size) - 1, file.tag) else Part(0, one.address) }, file.size, ::sum, ::part, ::keep) { part ->
        if (!file.parts) {
          // It can't be asked to go on somewhere
          parts.set(0, 0)
          channel.truncate(0)
        }
        InPlace(channel, part.from, { parts.get(part.index) }) { parts.addAndGet(part.index, it) }
      }
      channel.force(false)
    } finally {
      change(one.id, ::keep)
      channel.close()
      open.close()
    }
    if (file.size > 0 && sum() != file.size) throw IOException("the file is ${sum()} instead of ${file.size}")
    // Android looks at the whole file before it hands it out. By now it doesn't matter any more what the network does
    joining(one.id)
    return target to Saving.finish(context, target)
  }

  private class InPlace(private val channel: FileChannel, private val from: Long, private val now: () -> Long, private val add: (Long) -> Unit) : Place {
    override val held get() = now()

    override fun write(bytes: ByteArray, count: Int) {
      val buffer = ByteBuffer.wrap(bytes, 0, count)
      val at = from + held
      while (buffer.hasRemaining()) channel.write(buffer, at + buffer.position())
      add(count.toLong())
    }

    override fun done() = Unit
    override fun close() = Unit
  }

  private suspend fun loading(one: Download, parts: List<Part>, size: Long, held: () -> Long, part: () -> Float, keep: (Download) -> Download, place: (Part) -> Place) = coroutineScope {
    val fetch = Fetch(settings.now.connections, pace = pace, back = ::back)
    val watching = launch { watch(one, fetch, size, held, part, keep) }
    try {
      fetch.run(parts, place)
    } finally {
      watching.cancel()
    }
    Log.i("Mira", "loaded over up to ${settings.now.connections} connections, ${fetch.most} at once")
  }

  // A stream

  /** Everything of one rendition. */
  private class Track(val pieces: List<Piece>, val files: List<File>, val kind: Char)

  private suspend fun stream(one: Download): Pair<Uri, String> {
    val newPhone = Build.VERSION.SDK_INT >= 34
    val offering = if (one.loose.isNotEmpty()) Offerings.loose(one.address, one.name, one.loose, one.seconds, newPhone) else Offerings.of(one.address, newPhone)
    val picture = one.picture?.let { id -> offering.pictures.firstOrNull { it.id == id } ?: offering.pictures.firstOrNull { it.label == one.label } ?: throw Trouble(tr("This quality isn't there any more.")) }
    val sounds = offering.sounds.filter { it.id in one.sounds }
    if (picture == null && sounds.isEmpty()) throw Trouble(tr("This sound isn't there any more."))
    val subtitles = offering.subtitles.filter { it.id in one.subtitles }
    val folder = folder(one.id).apply { mkdirs() }

    val names = ArrayList<String>()
    fun track(kind: Char, of: Rendition): Track {
      val pieces = of.pieces!!.invoke().flatMap { piece ->
        // A long file as a whole goes faster in parts
        if (kind == SUBTITLES || piece.length >= 0 || piece.seconds < 60) return@flatMap listOf(piece)
        val file = Offerings.sizeOf(piece.address)
        if (file.parts && file.size > Offerings.PIECE) Offerings.split(piece, file.size) else listOf(piece)
      }
      if (pieces.isEmpty()) throw Trouble(tr("This stream is empty."))
      val name = "$kind${names.count { it.startsWith(kind) }}"
      names += name
      // Other pieces than the last time would not fit to those that are here
      val mark = folder.resolve("$name.count")
      if (mark.exists() && mark.readText() != "${of.id} ${pieces.size}") folder.listFiles { file -> file.name.startsWith("$name-") }?.forEach { it.delete() }
      mark.writeText("${of.id} ${pieces.size}")
      return Track(pieces, List(pieces.size) { folder.resolve("$name-$it") }, kind)
    }
    val picked = listOfNotNull(picture?.let { track(PICTURE, it) }) + sounds.filter { it.pieces != null }.map { track(SOUND, it) } + subtitles.map { track(SUBTITLES, it) }

    val all = picked.flatMap { track -> track.pieces.zip(track.files) { piece, file -> Triple(piece, file, track.kind) } }
    val held = AtomicLong(all.sumOf { it.second.length() })
    val size = offering.size(picture, sounds)
    // Both the pieces and the finished file have to fit
    room(one.id, size * 2 - held.get())
    val whole = all.sumOf { if (it.third == SUBTITLES) 0.0 else it.first.seconds }.coerceAtLeast(1.0)
    val seconds = AtomicLong(all.sumOf { if (it.second.exists() && it.third != SUBTITLES) (it.first.seconds * 1000).toLong() else 0 })
    fun part() = (seconds.get() / 1000 / whole).toFloat().coerceIn(0f, 1f) * LOADED
    one.page?.let { page -> all.mapTo(HashSet()) { it.first.address.substringBefore('?') }.forEach { Web.belongs(it, page) } }
    val parts = all.withIndex().filter { !it.value.second.exists() }.map { (n, it) -> Part(n, it.first.address, it.first.from, if (it.first.length >= 0) it.first.from + it.first.length - 1 else -1) }
    loading(one, parts, size, held::get, ::part, { it.copy(size = size) }) { part ->
      val (piece, file, kind) = all[part.index]
      InFile(file, { held.addAndGet(it) }) { if (kind != SUBTITLES) seconds.addAndGet((piece.seconds * 1000).toLong()) }
    }

    change(one.id) { it.copy(held = held.get(), part = LOADED) }
    joining(one.id)
    val job = currentCoroutineContext().job
    val container = Codec.container(listOfNotNull(picture?.codecs).plus(sounds.map { it.codecs }).filter { it.isNotEmpty() }.joinToString(",")) ?: Codec.Container.MP4
    // Some are in the picture's own pieces, and are only taken along if one wants them
    val inside = picture != null && (offering.soundsOf(picture).isEmpty() || sounds.any { it.pieces == null })
    val reels = picked.filter { it.kind != SUBTITLES }.mapIndexed { n, track ->
      val language = if (track.kind == SOUND) sounds.filter { it.pieces != null }.getOrNull(n - if (picture != null) 1 else 0)?.language else sounds.firstOrNull { it.pieces == null }?.language
      Reel(stretches(track), track.kind == PICTURE, track.kind == SOUND || inside, language)
    }
    val extension = if (container == Codec.Container.WEBM) "webm" else if (picture == null) "m4a" else "mp4"
    var joined = 0f
    val (place, clocks) = try {
      val place = Saving.make(context, one.name, extension, one.what, one.into)
      try {
        coroutineScope {
          val watching = launch { watch(one, null, size, held::get, { LOADED + joined * (1 - LOADED) }) { it } }
          try {
            place to Saving.open(context, place).use { Join.run(reels, it.fileDescriptor, container, { job.isActive }) { part -> joined = part } }
          } finally {
            watching.cancel()
          }
        }
      } catch (failed: Exception) {
        Saving.discard(context, place)
        job.ensureActive()
        throw failed
      }
    } catch (stopped: CancellationException) {
      throw stopped
    } catch (failed: Exception) {
      Log.w("Mira", "the pieces can't be put together", failed)
      if (failed is Trouble) throw failed
      // One after the other they are a video too, only not in every player
      if (reels.size > 1 || picture == null) throw Trouble(tr("Your phone can't put this picture and this sound together. Try another quality."))
      asItIs(one, reels.single()) to emptyList<Double>()
    }
    val name = Saving.finish(context, place)

    subtitles.zip(picked.filter { it.kind == SUBTITLES }) { rendition, track ->
      val pieces = track.pieces.zip(track.files).filter { it.first.seconds > 0 || track.pieces.size == 1 }
      val starts = reels.firstOrNull()?.stretches.orEmpty().runningFold(0.0) { sum, stretch -> sum + stretch.seconds }
      val sections = pieces.maxOfOrNull { it.first.section } ?: 0
      val lines = Lines.together(
        pieces.map { (piece, file) ->
          // Each section goes by a clock of its own
          val section = piece.section.takeIf { sections > 0 && it < clocks.size } ?: 0
          Lines.piece(file.readBytes(), clocks.getOrElse(section) { 0.0 } - if (section > 0) starts[section] else 0.0)
        },
      )
      save(one, place, name, rendition.language ?: rendition.label.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "und" }, lines)
    }
    folder.deleteRecursively()
    return place to name
  }

  /** Without a clock of their own they are one. */
  private fun stretches(track: Track): List<Stretch> = track.pieces.zip(track.files).groupBy { it.first.section }.toSortedMap().values.map { some ->
    Stretch(some.map { it.second }, some.sumOf { it.first.seconds })
  }

  private fun asItIs(one: Download, reel: Reel): Uri {
    val files = reel.stretches.flatMap { it.files }
    val transport = files.first().inputStream().use { it.read() } == 0x47
    val place = Saving.make(context, one.name, if (transport) "ts" else "mp4", FileKind.VIDEO, one.into)
    try {
      Saving.open(context, place).use { open -> FileOutputStream(open.fileDescriptor).use { into -> files.forEach { file -> file.inputStream().use { it.copyTo(into) } } } }
    } catch (failed: Exception) {
      Saving.discard(context, place)
      throw failed
    }
    return place
  }

  private class InFile(private val file: File, private val add: (Long) -> Unit, private val ready: () -> Unit) : Place {
    private val new = File(file.path + ".part")
    private val stream = FileOutputStream(new)
    override var held = 0L
    private var whole = false

    override fun write(bytes: ByteArray, count: Int) {
      stream.write(bytes, 0, count)
      held += count
      add(count.toLong())
    }

    override fun done() {
      whole = true
    }

    override fun close() {
      stream.close()
      if (whole && new.renameTo(file)) {
        ready()
      } else {
        // They are small enough to begin anew
        add(-held)
        new.delete()
      }
    }
  }

  // Subtitles

  private fun save(one: Download, video: Uri, name: String, language: String, lines: List<Line>) {
    if (lines.isEmpty()) return
    val file = Saving.subtitles(context, name, language, Lines.srt(lines))
    // Where the engine doesn't look, the video has to know of it
    if (file.path.startsWith(context.filesDir.path)) {
      val size = runCatching { Saving.open(context, video).use { it.statSize } }.getOrNull() ?: return
      seen.change { all -> all + ("$name|$size" to (all["$name|$size"] ?: Seen()).copy(subtitleFile = Uri.fromFile(file).toString())) }
    }
    Log.i("Mira", "${lines.size} lines in $language for ${one.id}")
  }

  /** Returns why there are none, if one wanted some. The video is there anyway. */
  private fun online(one: Download, video: Uri, name: String): String? {
    val language = one.online ?: return null
    val key = settings.now.subtitleKey.ifEmpty { BuildConfig.SUBTITLE_KEY }
    if (key.isEmpty()) return null
    return try {
      val hash = if (one.single) runCatching { ParcelFileDescriptor.AutoCloseInputStream(Saving.open(context, video)).channel.bits().use { Online.hash(it) } }.getOrNull() else null
      val online = Online(key)
      val found = online.search(Names.of(name), hash, language).firstOrNull() ?: return tr("The video is there. OpenSubtitles.com has no subtitles for it.")
      save(one, video, name, language, Lines.read(online.get(found)))
      null
    } catch (failed: Exception) {
      Log.w("Mira", "no subtitles from the internet", failed)
      tr("The video is there, but not the subtitles. You can look for them while you watch it.")
    }
  }

  companion object {
    private val GOING = setOf(Stage.WAITING, Stage.LOADING, Stage.JOINING)
    private const val PICTURE = 'p'
    private const val SOUND = 's'
    private const val SUBTITLES = 't'

    /** So much of it is loading, the rest is putting it together. */
    private const val LOADED = 0.95f
    const val MOST_AT_ONCE = 6

    /** How long it waits for the network to come back. After that, Android wakes it. */
    private const val TUNNEL_MS = 10 * 60_000L

    /** So many speeds are remembered, for the curve. */
    const val PAST = 60
    private const val MIN_PART = 4L * 1024 * 1024
    private const val MOST_PARTS = 1000

    /** The phone needs some room for itself. */
    private const val SPARE = 200L * 1024 * 1024
  }
}
