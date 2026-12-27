package com.mira.player.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.mira.player.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.mira.player.player.Light
import java.io.File

data class Folder(val id: Long, val name: String, val videos: List<Video>)

/** The videos on the phone, as Android lists them, and up to date. */
class Library(private val context: Context, scope: CoroutineScope) {
  private val _videos = MutableStateFlow<List<Video>?>(null)

  /** Null until it is known what there is. */
  val videos = _videos.asStateFlow()

  /** Whether Android didn't say what there is. */
  private val _trouble = MutableStateFlow(false)
  val trouble = _trouble.asStateFlow()

  private val asked = Channel<Unit>(Channel.CONFLATED)

  init {
    scope.launch(Dispatchers.IO) {
      for (now in asked) {
        if (mayRead(context)) {
          val found = runCatching { read() }.onFailure { Log.w("Mira", "Android doesn't list the videos", it) }.getOrNull()
          _trouble.value = found == null
          if (found != null) _videos.value = found
        }
        // Many changes in a row, as while something is downloaded, are read as one
        delay(500)
      }
    }
    context.contentResolver.registerContentObserver(
      MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
      true,
      object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
      },
    )
    refresh()
  }

  fun refresh() {
    asked.trySend(Unit)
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
    if (mayReadAllFiles()) found += loose()
    // Here and not while the page is drawn: with thousands of videos it takes a moment to make sense of their names
    found.forEach { it.tidy }
    return found
  }

  /** Videos that Android takes for something else, such as those of a DVD. Only told to who may see all files. */
  private fun loose(): List<Video> = runCatching {
    val collection = MediaStore.Files.getContentUri("external")
    val columns = arrayOf(
      MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.BUCKET_ID,
      MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.DATE_ADDED,
    )
    val which = "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO} AND ${MediaStore.Files.FileColumns.SIZE} > 0 AND (" +
      LOOSE.joinToString(" OR ") { "${MediaStore.Files.FileColumns.DATA} LIKE '%.$it'" } + ")"
    val found = ArrayList<Video>()
    context.contentResolver.query(collection, columns, which, null, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { row ->
      while (row.moveToNext()) {
        val path = row.getString(2) ?: continue
        // What apps keep for themselves, and what was put out of sight
        if ("/Android/" in path || "/." in path) continue
        found += Video(
          address = ContentUris.withAppendedId(collection, row.getLong(0)).toString(), name = row.getString(1) ?: path.substringAfterLast('/'), path = path,
          folderId = row.getLong(3), folder = row.getString(4) ?: tr("Phone"), size = row.getLong(5), added = row.getLong(6),
        )
      }
    }
    found
  }.onFailure { Log.w("Mira", "Android doesn't list the rarer files", it) }.getOrDefault(emptyList())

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
    /** Endings of videos that Android doesn't know. */
    private val LOOSE = listOf(
      "vob", "evo", "mxf", "rm", "rmvb", "ogm", "nut", "y4m", "ivf", "bik", "smk", "roq", "dv", "dif", "mk3d", "f4v", "flv", "asf", "wmv", "amv", "nsv", "nuv", "wtv", "dvr-ms", "tp", "trp", "m2v", "m1v",
      "vro", "tod", "264", "265", "h264", "h265", "hevc", "obu", "fli", "flc", "gxf", "ismv", "pva", "viv", "divx", "xvid", "mts", "m2ts", "mjpg", "mjpeg", "mj2", "cavs", "drc", "vc1",
    )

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
  }
}
