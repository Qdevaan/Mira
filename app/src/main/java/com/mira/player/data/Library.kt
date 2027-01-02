package com.mira.player.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.mira.player.App
import com.mira.player.player.Light
import com.mira.player.tr
import com.mira.player.ui.Looking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

data class Folder(val id: Long, val name: String, val videos: List<Video>)

/** The videos on the phone, as Android lists them, and up to date. */
class Library(private val context: Context, private val scope: CoroutineScope) {
  private val _videos = MutableStateFlow<List<Video>?>(null)

  /** Null until it is known what there is. */
  val videos = _videos.asStateFlow()

  /** Whether Android didn't say what there is. */
  private val _trouble = MutableStateFlow(false)
  val trouble = _trouble.asStateFlow()

  /** How far Mira is while it goes through the phone itself, or below zero while Android does that. */
  data class Looking(val videos: Int, val folders: Int, val part: Float)

  /** Null while nobody looks. */
  private val _looking = MutableStateFlow<Looking?>(null)
  val looking = _looking.asStateFlow()

  private val asked = Channel<Unit>(Channel.CONFLATED)
  private val unmeasured = Channel<Unit>(Channel.CONFLATED)

  /** What Android itself takes for videos. */
  @Volatile private var listed: List<Video>? = null

  /** And what it doesn't. Kept, so that they are there at once the next time. */
  private val loose by lazy { Kept(context.filesDir.resolve("loose.json"), ListSerializer(Stray.serializer()), emptyList(), scope) }

  /** What only the engine could say about some of them, by [Video.key]. */
  private val learnt by lazy { Kept(context.filesDir.resolve("learnt.json"), MapSerializer(String.serializer(), Facts.serializer()), emptyMap(), scope) }

  /** When Mira went through all folders, in ms since 1970. */
  private val looked by lazy { Kept(context.filesDir.resolve("looked.json"), Long.serializer(), 0L, scope) }

  /** Whether the list of all files is to be read as well. That takes longer, so it doesn't happen each time something changes. */
  private val deep = AtomicBoolean(true)
  private var deepAt = 0L

  init {
    scope.launch(Dispatchers.IO) {
      for (now in asked) {
        if (mayRead(context)) {
          val found = runCatching { read() }.onFailure { Log.w("Mira", "Android doesn't list the videos", it) }.getOrNull()
          _trouble.value = found == null
          if (found != null) {
            listed = found
            show()
            if (mayLookEverywhere(context) && (deep.getAndSet(false) || SystemClock.elapsedRealtime() - deepAt > DEEP_MS)) gather()
          }
        }
        // Many changes in a row, as while something is downloaded, are read as one
        delay(500)
      }
    }
    scope.launch(Dispatchers.IO) { for (now in unmeasured) measure() }
    context.contentResolver.registerContentObserver(
      MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
      true,
      object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
          asked.trySend(Unit)
        }
      },
    )
    refresh()
  }

  fun refresh() {
    deep.set(true)
    asked.trySend(Unit)
  }

  /** The engine has opened a video of which Android doesn't even say how long it is. */
  fun learn(video: Video, facts: Facts) {
    if (video.hidden || video.far || video.durationMs > 0 || facts.durationMs <= 0 || learnt.now[video.key] == facts) return
    learnt.change { it + (video.key to facts) }
    asked.trySend(Unit)
  }

  private fun show() {
    val facts = learnt.now
    val all = (listed.orEmpty() + if (mayLookEverywhere(context)) loose.now.map(Stray::video) else emptyList())
      .map { if (it.durationMs > 0 || facts.isEmpty()) it else it.knowing(facts[it.key]) }
    // Here and not while the page is drawn: with thousands of videos it takes a moment to make sense of their names
    all.forEach { it.tidy }
    _videos.value = all
  }

  /** The videos that Android lists among all the other files. */
  private fun gather() {
    deepAt = SystemClock.elapsedRealtime()
    val before = loose.now.associateBy { it.path }
    val now = (others() ?: return).map { it.knowing(before[it.path]) }
    if (now != loose.now) {
      loose.change { now }
      show()
    }
    if (now.any { it.durationMs < 0 }) unmeasured.trySend(Unit)
  }

  /** What Android doesn't say about them is in the files themselves. Only while one looks at Mira. */
  private suspend fun measure() {
    while (true) {
      App.app.inFront.first { it }
      val some = loose.now.filter { it.durationMs < 0 }.take(AT_ONCE).ifEmpty { return }.associate { it.path to measured(it) }
      loose.change { all -> all.map { some[it.path]?.let(it::knowing) ?: it } }
      show()
    }
  }

  private fun measured(one: Stray): Stray {
    val reader = MediaMetadataRetriever()
    return try {
      reader.setDataSource(one.path)
      fun number(key: Int) = reader.extractMetadata(key)?.toLongOrNull() ?: 0
      val turned = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
      val wide = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
      val high = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
      one.copy(
        durationMs = number(MediaMetadataRetriever.METADATA_KEY_DURATION), width = if (turned) high else wide, height = if (turned) wide else high,
        hdr = Build.VERSION.SDK_INT >= 30 && Light.isHdr(number(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER).toInt()),
      )
    } catch (unreadable: Exception) {
      // Android can't read all of them. The player can, and remembers how long they are
      one.copy(durationMs = 0)
    } finally {
      runCatching { reader.release() }
    }
  }

  /** Goes through the phone once, as soon as Mira is allowed to. */
  fun lookOnce() {
    scope.launch(Dispatchers.IO) { if (mayLookEverywhere(context) && looked.now == 0L) lookEverywhere() }
  }

  private val walking = AtomicBoolean(false)

  /** Goes through every folder, and tells Android about the videos it doesn't know yet. So they are in its list from then on, for all apps. */
  fun lookEverywhere() {
    if (!walking.compareAndSet(false, true)) return
    scope.launch(Dispatchers.IO) {
      try {
        val start = SystemClock.elapsedRealtime()
        if (mayLookEverywhere(context)) {
          _looking.value = Looking(0, 0, 0f)
          val known = _videos.value.orEmpty().mapNotNullTo(HashSet()) { it.path }
          var last = 0L
          val found = Everywhere(roots(context), { App.app.inFront.value }) { videos, folders, part ->
            val now = SystemClock.elapsedRealtime()
            // No eye can follow more than that
            if (now - last >= STEP_MS || part == 1f) {
              last = now
              _looking.value = Looking(videos, folders, part)
            }
          }.paths() ?: return@launch
          found.filter { it !in known }.chunked(AT_ONCE).forEach { tell(it) }
        } else {
          // Then only Android itself may look into all of them
          _looking.value = Looking(0, 0, -1f)
          tell(roots(context).map { it.path })
        }
        looked.change { System.currentTimeMillis() }
        refresh()
        // So that one can see that it was done
        delay((SEEN_MS - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
      } finally {
        _looking.value = null
        walking.set(false)
      }
    }
  }

  /** Android looks at these files, or at all that is in these folders, and lists them. */
  private suspend fun tell(paths: List<String>) = withTimeoutOrNull(TELL_MS) {
    suspendCancellableCoroutine { goOn ->
      val left = AtomicInteger(paths.size)
      MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ -> if (left.decrementAndGet() == 0) goOn.resume(Unit) }
    }
  }

  private fun read(): List<Video> {
    val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val columns = listOfNotNull(
      MediaStore.Video.Media._ID,
      MediaStore.Video.Media.DISPLAY_NAME,
      MediaStore.Video.Media.DATA,
      MediaStore.Video.Media.BUCKET_ID,
      MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
      MediaStore.Video.Media.DURATION,
      MediaStore.Video.Media.SIZE,
      MediaStore.Video.Media.WIDTH,
      MediaStore.Video.Media.HEIGHT,
      MediaStore.Video.Media.DATE_ADDED,
      // Phones film upright by turning the picture
      MediaStore.Video.Media.ORIENTATION.takeIf { Build.VERSION.SDK_INT >= 29 },
      MediaStore.Video.Media.COLOR_TRANSFER.takeIf { Build.VERSION.SDK_INT >= 30 },
    ).toTypedArray()
    val found = ArrayList<Video>()
    context.contentResolver.query(collection, columns, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { row ->
      while (row.moveToNext()) {
        val path = row.getString(2)
        val turned = row.columnCount > 10 && row.getInt(10) % 180 != 0
        found += Video(
          address = ContentUris.withAppendedId(collection, row.getLong(0)).toString(),
          name = row.getString(1) ?: path?.substringAfterLast('/') ?: continue,
          path = path,
          folderId = row.getLong(3),
          folder = row.getString(4) ?: tr("Phone"),
          durationMs = row.getLong(5),
          size = row.getLong(6),
          width = row.getInt(if (turned) 8 else 7),
          height = row.getInt(if (turned) 7 else 8),
          added = row.getLong(9),
          hdr = row.columnCount > 11 && Light.isHdr(row.getInt(11)),
        )
      }
    }
    return found
  }

  /**
   * Videos that Android takes for something else, such as those of a DVD, and those in folders that were put out of sight. Only told to who
   * may see all files. Null if Android doesn't answer.
   */
  private fun others(): List<Stray>? = runCatching {
    val collection = MediaStore.Files.getContentUri("external")
    val columns = arrayOf(
      MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.BUCKET_ID, MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE,
      MediaStore.Files.FileColumns.DATE_ADDED,
    )
    // Older versions don't say what kind of file it is when it is out of sight
    val endings = if (Build.VERSION.SDK_INT >= 30) Everywhere.RARE else Everywhere.RARE + USUAL
    val which = "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO} AND ${MediaStore.Files.FileColumns.SIZE} > $LEAST AND (" +
      "${MediaStore.Files.FileColumns.MIME_TYPE} LIKE 'video/%' OR " + endings.joinToString(" OR ") { "${MediaStore.Files.FileColumns.DATA} LIKE '%.$it'" } + ")"
    val marks = HashMap<String, Boolean>()
    val found = ArrayList<Stray>()
    val rows = context.contentResolver.query(collection, columns, which, null, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC") ?: return@runCatching null
    rows.use { row ->
      while (row.moveToNext()) {
        val path = row.getString(1) ?: continue
        if (!Everywhere.isWanted(path)) continue
        val parent = path.substringBeforeLast('/', "")
        found += Stray(
          id = row.getLong(0), path = path,
          // As Android counts them, for those it doesn't count
          folderId = if (row.isNull(2)) parent.lowercase().hashCode().toLong() else row.getLong(2), folder = (row.getString(3) ?: parent.substringAfterLast('/')).trimStart('.').ifEmpty { tr("Phone") },
          size = row.getLong(4), added = row.getLong(5), tucked = Everywhere.isTucked(path) { folder -> marks.getOrPut(folder) { File(folder, MediaStore.MEDIA_IGNORE_FILENAME).exists() } },
        )
      }
    }
    found
  }.onFailure { Log.w("Mira", "Android doesn't list the rarer files", it) }.getOrNull()

  /** The video that another app points at. */
  fun outside(uri: Uri): Video {
    if (uri.scheme != null && uri.scheme != "content" && uri.scheme != "file") return Link(uri.toString()).video()
    _videos.value?.firstOrNull { it.address == uri.toString() || (uri.scheme == "file" && it.path == uri.path) }?.let { return it }
    var name = uri.lastPathSegment?.substringAfterLast('/')?.ifEmpty { null } ?: uri.toString()
    var size = 0L
    var width = 0
    var height = 0
    if (uri.scheme == "content" && uri.authority != FAR) {
      runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { row ->
          if (!row.moveToFirst()) return@use
          fun number(column: String) = row.getColumnIndex(column).takeIf { it >= 0 }?.let(row::getLong) ?: 0L
          row.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(row::getString)?.let { given -> name = given }
          size = number(OpenableColumns.SIZE)
          // Known in time, the screen needn't turn once the video is open
          val turned = number("orientation") % 180 != 0L
          width = number(if (turned) "height" else "width").toInt()
          height = number(if (turned) "width" else "height").toInt()
        }
      }
    } else if (uri.scheme == "file") {
      size = uri.path?.let { File(it).length() } ?: 0
    }
    val video = Video(address = uri.toString(), name = name, path = uri.path.takeIf { uri.scheme == "file" }, size = size, width = width, height = height)
    // Other apps have their own addresses for the same file
    return (if (size > 0) _videos.value?.firstOrNull { it.key == video.key } else null) ?: video
  }

  companion object {
    private const val DEEP_MS = 60_000L
    private const val STEP_MS = 60L
    private const val SEEN_MS = 1_200L
    private const val TELL_MS = 10 * 60_000L
    private const val AT_ONCE = 50

    /** Smaller than this, it is no video. */
    private const val LEAST = 10_000
    private val USUAL = listOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "ts", "mpg", "mpeg", "3gp", "3g2", "ogv")

    /** The phone's own storage, and the cards and sticks in it. */
    private fun roots(context: Context): List<File> = context.getExternalFilesDirs(null).filterNotNull()
      .mapNotNull { it.path.substringBefore("/Android/data/", "").takeIf(String::isNotEmpty)?.let(::File) }

    fun folders(videos: List<Video>): List<Folder> = videos.groupBy { it.folderId }
      .map { (id, inside) -> Folder(id, inside.first().folder, inside) }
      .sortedBy { it.name.lowercase() }

    fun sorted(videos: List<Video>, by: SortBy): List<Video> = when (by) {
      SortBy.NEWEST -> videos.sortedByDescending { it.added }
      SortBy.NAME -> videos.sortedWith(compareBy({ it.tidy.title.lowercase() }, { it.tidy.season ?: 1 }, { it.tidy.episode ?: 0 }, { it.name }))
      SortBy.LONGEST -> videos.sortedByDescending { it.durationMs }
      SortBy.LARGEST -> videos.sortedByDescending { it.size }
    }

    /** Every word has to be somewhere in the title, the file's name or the folder's. */
    fun search(videos: List<Video>, asked: String): List<Video> {
      val words = asked.lowercase().split(' ').filter { it.isNotBlank() }
      if (words.isEmpty()) return emptyList()
      return videos.filter { video ->
        val text = "${video.title} ${video.name} ${video.folder}".lowercase()
        words.all { it in text }
      }
    }

    val permissions: Array<String>
      get() = when {
        Build.VERSION.SDK_INT >= 34 ->
          arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
        // With the second one videos can be put into the private folder. Android asks for both at once
        Build.VERSION.SDK_INT <= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
      }

    fun mayRead(context: Context): Boolean = mayReadAllFiles() ||
      permissions.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Since Android 14 one can pick single videos, and the app sees no others. */
    fun mayReadSome(context: Context): Boolean = Build.VERSION.SDK_INT >= 34 && !mayReadAllFiles() &&
      context.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED &&
      context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED

    /** Only with this may the app see the subtitle files that lie next to the videos. */
    fun mayReadAllFiles(): Boolean = Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    /** Before Android 11, who may read videos may look into every folder. */
    fun mayLookEverywhere(context: Context): Boolean = if (Build.VERSION.SDK_INT >= 30) mayReadAllFiles() else mayRead(context)
  }
}
