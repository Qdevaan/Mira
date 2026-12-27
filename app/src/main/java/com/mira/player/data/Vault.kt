package com.mira.player.data

import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException
import java.util.UUID

/** What is known of a video that was put away. */
@Serializable
data class Hidden(
  /** The name its file has while it is away. */
  val file: String,
  val name: String,
  /** Where it was, to put it back there. */
  val from: String,
  val size: Long = 0,
  val durationMs: Long = 0,
  val width: Int = 0,
  val height: Int = 0,
  val added: Long = 0,
)

/**
 * One folder of private videos. They stay on the same storage, so even a large one moves at once, and they are still there if the app is
 * removed. They aren't encrypted.
 */
class VaultFolder(root: File) {
  val folder = File(root, NAME)
  private val list = File(folder, "list.json")

  fun all(): List<Hidden> {
    if (!list.exists()) return emptyList()
    return Kept.JSON.decodeFromString(ListSerializer(Hidden.serializer()), list.readText())
  }

  fun fileOf(hidden: Hidden) = File(folder, hidden.file)

  /** Written down first and moved then: whatever goes wrong in between, no video is without its name. */
  fun hide(file: File, about: Hidden) {
    if (!file.isFile) throw IOException("There is no ${file.path}")
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't make ${folder.path}")
    File(folder, ".nomedia").createNewFile()
    val before = all()
    write(before + about)
    if (!file.renameTo(fileOf(about))) {
      write(before)
      throw IOException("Can't move ${file.path}")
    }
  }

  /** Returns where it is now. */
  fun giveBack(hidden: Hidden): File {
    val wanted = File(hidden.from)
    val parent = wanted.parentFile ?: throw IOException("No folder for ${hidden.name}")
    if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Can't make ${parent.path}")
    // There may be another one with this name by now
    val target = generateSequence(1) { it + 1 }
      .map { if (it == 1) wanted else File(parent, "${wanted.nameWithoutExtension} ($it).${wanted.extension}".trimEnd('.')) }
      .first { !it.exists() }
    if (!fileOf(hidden).renameTo(target)) throw IOException("Can't move ${hidden.name}")
    write(all().filter { it.file != hidden.file })
    return target
  }

  private fun write(all: List<Hidden>) {
    val new = File(folder, "list.new")
    new.writeText(Kept.JSON.encodeToString(ListSerializer(Hidden.serializer()), all))
    if (!new.renameTo(list)) throw IOException("Can't write ${list.path}")
  }

  companion object {
    const val NAME = ".Mira private"
  }
}

/** The private videos of all storages, such as the phone's own and a memory card. */
class Vault(private val context: Context, private val library: Library, private val scope: CoroutineScope) {
  private val _videos = MutableStateFlow<List<Video>>(emptyList())
  val videos = _videos.asStateFlow()

  /** Whether it is known what there is. */
  private val _looked = MutableStateFlow(false)
  val looked = _looked.asStateFlow()

  /** What went wrong, for the one who asked for it. */
  private val _trouble = MutableStateFlow<String?>(null)
  val trouble = _trouble.asStateFlow()

  private fun roots(): List<File> = context.getExternalFilesDirs(null).filterNotNull()
    .mapNotNull { it.path.substringBefore("/Android/data/", "").takeIf(String::isNotEmpty)?.let(::File) }

  private fun folderFor(path: String): VaultFolder? = roots().firstOrNull { path.startsWith(it.path + "/") }?.let(::VaultFolder)

  fun refresh() = work { }

  fun hide(videos: List<Video>) = work {
    for (video in videos) {
      val path = video.path ?: throw IOException("Android doesn't say where ${video.name} is")
      val folder = folderFor(path) ?: throw IOException("${video.name} is on a storage that can't be changed")
      folder.hide(
        File(path),
        Hidden(UUID.randomUUID().toString(), video.name, path, video.size, video.durationMs, video.width, video.height, video.added),
      )
      tellAndroid(path)
    }
  }

  fun giveBack(video: Video) = work {
    val file = File(video.path ?: return@work)
    val folder = folderFor(file.path) ?: return@work
    folder.all().firstOrNull { it.file == file.name }?.let { tellAndroid(folder.giveBack(it).path) }
  }

  fun forgetTrouble() {
    _trouble.value = null
  }

  /** Each after the other, so that the lists are never written twice at once. */
  private fun work(what: () -> Unit) {
    scope.launch {
      synchronized(this@Vault) {
        runCatching(what).onFailure { _trouble.value = "That didn't work. ${it.message.orEmpty()}" }
        _videos.value = roots().map(::VaultFolder).flatMap { folder ->
          runCatching { folder.all() }.getOrDefault(emptyList()).filter { folder.fileOf(it).exists() }.map { it.video(folder) }
        }
        _looked.value = true
      }
    }
  }

  private fun Hidden.video(folder: VaultFolder): Video {
    val file = folder.fileOf(this)
    return Video(
      address = android.net.Uri.fromFile(file).toString(), name = name, path = file.path, durationMs = durationMs, size = size,
      width = width, height = height, added = added, hidden = true,
    )
  }

  private fun tellAndroid(path: String) = MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ -> library.refresh() }

  companion object {
    /** Moving a file out of sight takes more than seeing it. */
    fun mayMove(context: Context): Boolean = if (Build.VERSION.SDK_INT >= 30) {
      Environment.isExternalStorageManager()
    } else {
      context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
  }
}
