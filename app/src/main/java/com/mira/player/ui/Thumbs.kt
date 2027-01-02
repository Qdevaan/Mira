package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.media.FaceDetector
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Base64
import android.util.LruCache
import android.util.Size as Box
import com.mira.player.App
import com.mira.player.data.Bits
import com.mira.player.data.Framing
import com.mira.player.data.Video
import com.mira.player.data.forAndroid
import com.mira.player.player.Bars
import com.mira.player.player.FarGrabber
import com.mira.player.player.Grabber
import com.mira.player.player.Reel
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** In which shape a picture is needed. */
enum class Cut(val wide: Int, val high: Int) {
  /** For lists and walls. */
  SMALL(720, 450),

  /** For the upper half of an upright screen. */
  TALL(1080, 1240),

  /** As on a cinema's wall. */
  POSTER(480, 720),

  /** The whole frame, for a large screen. */
  FULL(1920, 1200);

  val shape: Float get() = wide.toFloat() / high
}

/**
 * A picture of each video. The small ones are those that Android keeps. Where that one is black or dull, and for all large ones, Mira looks
 * through the video for a better frame, and keeps what it found in its cache, so that it is there at once the next time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object Thumbs {
  private val kept = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6 / 1024).toInt().coerceAtMost(96 * 1024)) {
    override fun sizeOf(key: String, value: Bitmap) = value.width * value.height * 4 / 1024
  }

  /** There is none. Asked once is enough. */
  private val none = Collections.synchronizedSet(HashSet<String>())
  private val few = Dispatchers.IO.limitedParallelism(4)

  /** Looking through a video keeps the phone busy, so only two at a time. */
  private val slow = Dispatchers.IO.limitedParallelism(2)

  private fun key(video: Video, cut: Cut) = "${video.key}|${cut.name}"

  /** The small one will do until the other one is there. */
  fun now(video: Video, cut: Cut = Cut.SMALL): Bitmap? = kept.get(key(video, cut)) ?: if (cut != Cut.SMALL) kept.get(key(video, Cut.SMALL)) else null

  /** Whether it is there in the shape that was asked for. */
  fun has(video: Video, cut: Cut): Boolean = kept.get(key(video, cut)) != null

  suspend fun of(context: Context, video: Video, cut: Cut = Cut.SMALL): Bitmap? {
    val key = key(video, cut)
    kept.get(key)?.let { return it }
    if (key in none) return null
    val on: CoroutineDispatcher = if (cut == Cut.SMALL || video.web || Files.has(video, cut)) few else slow
    val made = withContext(on) { kept.get(key) ?: runCatching { Files.read(video, cut) ?: if (cut == Cut.SMALL) small(context, video) else large(video, cut) }.getOrNull() }
    if (made != null) kept.put(key, made) else none += key
    return made
  }

  private val turns = MutableStateFlow<Map<String, Int>>(emptyMap())

  /** Counts up when a video on the internet has got another picture. Those of all others stay as they are. */
  fun turn(video: Video): Flow<Int> = if (video.web) turns.map { it[video.key] ?: 0 }.distinctUntilChanged() else flowOf(0)

  /** For what is made from the picture of a video, and kept: another one has another name. */
  fun nameOf(video: Video): String = turns.value[video.key]?.let { "${video.key}#$it" } ?: video.key

  /**
   * Of a video on the internet there is nothing on the phone, and to look for a picture half of it would have to be loaded. So its picture is
   * what was on the screen when one paused or left it. A black one doesn't take the place of a better one. Not on the main thread.
   */
  fun saw(video: Video, from: File) {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(from.path, it) }
    val smaller = BitmapFactory.Options().apply { inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(size.outWidth / Cut.FULL.wide, 1))) }
    val picture = withoutBars(BitmapFactory.decodeFile(from.path, smaller) ?: return)
    val score = score(picture)
    if (score < BLACK || (score < Framing.DULL && Files.has(video, Cut.FULL))) return
    Files.forget(video)
    Files.keep(video, Cut.FULL, picture)
    Files.remember(video, 0, focus(picture))
    renew(video)
  }

  /** Not on the main thread. */
  fun forget(video: Video) {
    Files.forget(video)
    renew(video)
  }

  private fun renew(video: Video) {
    for (cut in Cut.entries) {
      kept.remove(key(video, cut))
      none -= key(video, cut)
    }
    turns.update { it + (video.key to (it[video.key] ?: 0) + 1) }
  }

  /** The small one, with points that can be read. Others are in the memory of the graphics chip, where they are drawn from. */
  suspend fun soft(context: Context, video: Video): Bitmap? = of(context, video)?.let { withContext(few) { it.readable() } }

  /** For a page that another phone opens: the picture is in the page itself. Not on the main thread. */
  fun forPage(context: Context, video: Video): String {
    val picture = runBlocking { soft(context, video) } ?: return ""
    val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    return """<img alt="" width="${picture.width}" height="${picture.height}" src="data:image/jpeg;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}">"""
  }

  private suspend fun small(context: Context, video: Video): Bitmap? {
    val given = if (Build.VERSION.SDK_INT >= 29 && video.uri.scheme == "content" && !video.far) {
      runCatching { context.contentResolver.loadThumbnail(video.uri, Box(Cut.SMALL.wide, Cut.SMALL.high), null) }.getOrNull()?.let(::withoutBars)
    } else {
      null
    }
    if (given != null && (Files.isFine(video) || score(given) >= Framing.DULL)) {
      Files.fine(video)
      return given.quick()
    }
    return opened(video) { reel ->
      val (frame, _) = best(reel, video, Cut.SMALL) ?: return@opened null
      if (given != null && score(given) >= score(frame)) {
        Files.fine(video)
        given.quick()
      } else {
        Files.keep(video, Cut.SMALL, frame)
        frame.quick()
      }
    } ?: given?.quick()
  }

  private suspend fun large(video: Video, cut: Cut): Bitmap? = opened(video) { reel ->
    val (frame, focus) = best(reel, video, cut) ?: return@opened null
    val (left, top, wide, high) = if (cut == Cut.FULL) intArrayOf(0, 0, frame.width, frame.height) else Framing.cut(frame.width, frame.height, cut.shape, focus)
    val part = minOf(1f, cut.wide.toFloat() / wide)
    val whole = Bitmap.createBitmap(frame, left, top, wide, high)
    val made = if (part < 1f) Bitmap.createScaledBitmap(whole, (wide * part).toInt().coerceAtLeast(1), (high * part).toInt().coerceAtLeast(1), true) else whole
    Files.keep(video, cut, made)
    made.quick()
  }

  /** Android reads most of them. For the others there is what plays them. */
  private suspend fun <T> opened(video: Video, use: suspend (Reel) -> T?): T? {
    if (video.web) return Files.read(video, Cut.FULL, hard = false)?.let { use(LastSight(it)) }
    if (video.far) return FarGrabber.open(App.app, video, use)
    return byAndroid(video, use) ?: Grabber.open(App.app, video) { reel ->
      App.app.library.learn(video, reel.facts)
      use(reel)
    }
  }

  /** What was seen of a video on the internet is all there is of it. */
  private class LastSight(private val picture: Bitmap) : Reel {
    override val durationMs: Long get() = 0

    override suspend fun frame(atUs: Long, wide: Int, high: Int): Bitmap {
      val part = minOf(1f, maxOf(wide.toFloat() / picture.width, high.toFloat() / picture.height))
      return if (part == 1f) picture else Bitmap.createScaledBitmap(picture, (picture.width * part).toInt().coerceAtLeast(1), (picture.height * part).toInt().coerceAtLeast(1), true)
    }
  }

  private suspend fun <T> byAndroid(video: Video, use: suspend (Reel) -> T?): T? {
    val reader = MediaMetadataRetriever()
    var bits: Bits? = null
    return try {
      bits = if (video.hidden) App.app.vault.bits(video.path!!) else null
      if (bits != null) reader.setDataSource(bits.forAndroid()) else reader.setDataSource(App.app, video.uri)
      use(Read(reader))
    } catch (gone: CancellationException) {
      throw gone
    } catch (unreadable: Exception) {
      null
    } finally {
      reader.release()
      bits?.close()
    }
  }

  private class Read(private val reader: MediaMetadataRetriever) : Reel {
    override val durationMs: Long get() = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0

    override suspend fun frame(atUs: Long, wide: Int, high: Int): Bitmap? =
      if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, wide, high) else reader.getFrameAtTime(atUs)
  }

  private suspend fun frame(reel: Reel, atUs: Long, cut: Cut): Bitmap? =
    if (cut == Cut.SMALL) reel.frame(atUs, Cut.SMALL.wide, Cut.SMALL.high) else reel.frame(atUs, Cut.FULL.wide, Cut.FULL.wide)

  /** The best of a few frames, and where in it one looks. Which one that is, is remembered for the other shapes. */
  private suspend fun best(reel: Reel, video: Video, cut: Cut): Pair<Bitmap, Float>? {
    Files.known(video)?.let { (at, focus) -> frame(reel, at, cut)?.let { return withoutBars(it) to focus } }
    val duration = video.durationMs.takeIf { it > 0 } ?: reel.durationMs
    var best: Bitmap? = null
    var most = -1f
    var at = 0L
    for (place in Framing.places(duration)) {
      val now = (duration * 1000 * place).toLong()
      val one = frame(reel, now, cut)?.let(::withoutBars) ?: continue
      val score = score(one)
      if (score > most) {
        most = score
        best = one
        at = now
      }
      if (score >= Framing.GOOD) break
    }
    val found = best ?: return null
    val focus = focus(found)
    Files.remember(video, at, focus)
    return found to focus
  }

  private fun Bitmap.points(wide: Int, high: Int): IntArray = IntArray(wide * high).also { Bitmap.createScaledBitmap(this, wide, high, true).getPixels(it, 0, wide, 0, 0, wide, high) }

  private fun score(picture: Bitmap): Float = Framing.score(picture.points(LOOK_WIDE, LOOK_HIGH), LOOK_WIDE)

  /** A face, if there is one, and otherwise what stands out. */
  private fun focus(picture: Bitmap): Float {
    if (picture.width <= picture.height) return 0.5f
    faces(picture)?.let { return it }
    return Framing.focus(picture.points(LOOK_WIDE, LOOK_HIGH), LOOK_WIDE, Cut.POSTER.shape * picture.height / picture.width)
  }

  private fun faces(picture: Bitmap): Float? = runCatching {
    val wide = 320
    val high = (wide * picture.height / picture.width) / 2 * 2
    val small = Bitmap.createScaledBitmap(picture, wide, high, true).copy(Bitmap.Config.RGB_565, false)
    val found = arrayOfNulls<FaceDetector.Face>(4)
    val count = FaceDetector(wide, high, found.size).findFaces(small, found)
    val middle = PointF()
    found.take(count).filterNotNull().filter { it.confidence() > 0.52f }.maxByOrNull { it.eyesDistance() }?.let {
      it.getMidPoint(middle)
      (middle.x / wide).coerceIn(0f, 1f)
    }
  }.getOrNull()

  /** There is nothing at all to be seen on it. */
  private const val BLACK = 0.02f
  private const val LOOK_WIDE = 64
  private const val LOOK_HIGH = 36

  /** Many films have their black bars in the picture itself. In a small one they would only look like a mistake. */
  private fun withoutBars(picture: Bitmap): Bitmap = runCatching {
    val small = Bitmap.createScaledBitmap(picture, Bars.SIZE, Bars.SIZE, true)
    val pixels = IntArray(Bars.SIZE * Bars.SIZE).also { small.getPixels(it, 0, Bars.SIZE, 0, 0, Bars.SIZE, Bars.SIZE) }
    Bars.of(pixels)?.inside(picture.width, picture.height)?.let { (x, y, wide, high) -> Bitmap.createBitmap(picture, x, y, wide, high) }
  }.getOrNull() ?: picture

  /** What was found, on the phone. Nothing of the private videos: of those only the memory knows. */
  private object Files {
    private val folder: File by lazy { App.app.cacheDir.resolve("pictures").apply { mkdirs() } }
    private val list: File by lazy { folder.resolve("known.txt") }

    /** The videos of which Android's own picture was looked at, and is good enough. */
    private val good = Collections.synchronizedSet(HashSet<String>())

    /** Where the best frame of each video is, and where in it one looks. */
    private val all: ConcurrentHashMap<String, Pair<Long, Float>> by lazy {
      ConcurrentHashMap<String, Pair<Long, Float>>().also { known ->
        runCatching {
          if (list.exists()) list.forEachLine { line ->
            val parts = line.split(' ')
            if (parts.size == 1) good += parts[0] else if (parts.size == 3) known[parts[0]] = parts[1].toLong() to parts[2].toFloat()
          }
        }
      }
    }
    private val names = ConcurrentHashMap<String, String>()
    private var written = 0

    private fun nameOf(video: Video): String = names.getOrPut(video.key) {
      MessageDigest.getInstance("SHA-1").digest(video.key.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
    }

    private fun file(video: Video, cut: Cut) = folder.resolve("${nameOf(video)}-${cut.name.lowercase()}.jpg")

    fun has(video: Video, cut: Cut): Boolean = !video.hidden && file(video, cut).exists()

    fun read(video: Video, cut: Cut, hard: Boolean = HARD): Bitmap? {
      if (video.hidden) return null
      val file = file(video, cut).takeIf { it.exists() } ?: return null
      return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { if (hard) inPreferredConfig = Bitmap.Config.HARDWARE })
    }

    fun forget(video: Video) {
      for (cut in Cut.entries) file(video, cut).delete()
      all.remove(nameOf(video))
    }

    fun keep(video: Video, cut: Cut, picture: Bitmap) {
      if (video.hidden) return
      runCatching {
        val file = file(video, cut)
        val new = File(file.path + ".new")
        new.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        new.renameTo(file)
        if (++written % 40 == 0) tidy()
      }
    }

    fun known(video: Video): Pair<Long, Float>? = all[nameOf(video)]

    fun isFine(video: Video): Boolean {
      all.size
      return nameOf(video) in good
    }

    fun fine(video: Video) {
      if (good.add(nameOf(video))) write(video, nameOf(video))
    }

    fun remember(video: Video, at: Long, focus: Float) {
      all[nameOf(video)] = at to focus
      write(video, "${nameOf(video)} $at $focus")
    }

    private fun write(video: Video, line: String) {
      if (!video.hidden) synchronized(this) { runCatching { list.appendText("$line\n") } }
    }

    /** The oldest go when there are too many. */
    private fun tidy() {
      val files = folder.listFiles { file -> file.extension == "jpg" }?.sortedBy { it.lastModified() } ?: return
      var sum = files.sumOf { it.length() }
      for (file in files) {
        if (sum <= MOST) break
        sum -= file.length()
        file.delete()
      }
    }

    private const val MOST = 160_000_000L
  }
}

/** Android can draw from the memory of the graphics chip since 8. Where that doesn't work, a picture stays as it is. */
private val HARD = Build.VERSION.SDK_INT >= 28

/** Brought to the graphics chip here, so that nothing has to wait for it while a list moves. */
internal fun Bitmap.quick(): Bitmap = if (HARD) runCatching { copy(Bitmap.Config.HARDWARE, false) }.getOrNull() ?: this else this

internal fun Bitmap.readable(): Bitmap = if (HARD && config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
