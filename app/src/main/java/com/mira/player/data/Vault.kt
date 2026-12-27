package com.mira.player.data

import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import com.mira.player.tr
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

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
  /** It is wanted back, and has to be decrypted first. */
  val back: Boolean = false,
)

/**
 * One folder of private videos. They stay on the same storage, so even a large one moves at once, and they are still there if the app is
 * removed.
 *
 * If there is a [lock], they are encrypted, and so is the list of their names. A file "x" is then called "x.closed". A copy is made under a
 * third name and only renamed once it is whole, so what has one of these two names is always good, whatever happened in between.
 */
class VaultFolder(root: File, private val keyOf: (LockFile) -> Key? = { null }) {
  val folder = File(root, NAME)
  private val list = File(folder, "list.json")
  private val closedList = File(folder, "list.closed")

  /** Twice, because without it even the right code is worth nothing. */
  private val locks = listOf(File(folder, "key.json"), File(folder, "key.copy.json"))

  val lock: LockFile? get() = locks.firstNotNullOfOrNull { file -> runCatching { Kept.JSON.decodeFromString(LockFile.serializer(), file.readText()) }.getOrNull() }
  private val key: Key? get() = lock?.let(keyOf)

  /** Encrypted, and the phone doesn't have the key. */
  val shut: Boolean get() = lock.let { if (it == null) closedList.exists() else keyOf(it) == null }

  fun all(): List<Hidden> {
    val text = when {
      closedList.exists() -> key?.open(closedList.readBytes())?.decodeToString() ?: throw IOException("The private videos are encrypted")
      list.exists() -> list.readText()
      else -> return emptyList()
    }
    return Kept.JSON.decodeFromString(ListSerializer(Hidden.serializer()), text)
  }

  fun fileOf(hidden: Hidden) = File(folder, hidden.file)
  fun closedOf(hidden: Hidden) = closed(fileOf(hidden))
  private fun newOf(hidden: Hidden) = File(folder, hidden.file + NEW)

  fun exists(hidden: Hidden) = fileOf(hidden).exists() || closedOf(hidden).exists()

  private fun ready() {
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't make ${folder.path}")
    File(folder, ".nomedia").createNewFile()
  }

  /** Written down first and moved then: whatever goes wrong in between, no video is without its name. */
  fun hide(file: File, about: Hidden) {
    if (!file.isFile) throw IOException("There is no ${file.path}")
    ready()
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

  /** Gone for good. */
  fun remove(hidden: Hidden): Boolean {
    val files = listOf(fileOf(hidden), closedOf(hidden))
    files.forEach(File::delete)
    if (files.any(File::exists)) return false
    write(all().filter { it.file != hidden.file })
    return true
  }

  fun change(hidden: Hidden) = write(all().map { if (it.file == hidden.file) hidden else it })

  private fun write(all: List<Hidden>) {
    val text = Kept.JSON.encodeToString(ListSerializer(Hidden.serializer()), all).toByteArray()
    if (lock != null) {
      whole(closedList, (key ?: throw IOException("The private videos are encrypted")).close(text))
      list.delete()
    } else {
      whole(list, text)
    }
  }

  // Encrypting

  fun lock(with: LockFile) {
    ready()
    locks.forEach { whole(it, Kept.JSON.encodeToString(LockFile.serializer(), with).toByteArray()) }
  }

  private fun wantsClosed(hidden: Hidden) = lock?.leaving == false && !hidden.back

  fun needsTurning(hidden: Hidden): Boolean = exists(hidden) && closedOf(hidden).exists() != wantsClosed(hidden)

  /** Clears up after the app was ended in the middle. Not while a copy is made. */
  fun tidy() {
    val all = all()
    folder.listFiles { file -> file.name.endsWith(NEW) || file.name.endsWith(".making") }.orEmpty().forEach(File::delete)
    // Both are whole. One is over
    all.filter { fileOf(it).exists() && closedOf(it).exists() }.forEach { (if (wantsClosed(it)) fileOf(it) else closedOf(it)).delete() }
    if (lock != null && list.exists()) write(all)
  }

  /** Makes the encrypted copy, or the one that isn't any more. This is what takes long. */
  fun copy(hidden: Hidden, goOn: (Int) -> Boolean) {
    val key = key ?: throw IOException("The private videos are encrypted")
    if (wantsClosed(hidden)) {
      fileOf(hidden).inputStream().channel.bits().use { ClosedFile.make(it, newOf(hidden), key, goOn) }
    } else {
      ClosedFile(closedOf(hidden), key).use { ClosedFile.undo(it, newOf(hidden), goOn) }
    }
  }

  /** The copy takes the place of the other one, unless the video went away in the meantime or isn't wanted that way any more. */
  fun swap(hidden: Hidden) {
    val new = newOf(hidden)
    val (from, to) = if (wantsClosed(hidden)) fileOf(hidden) to closedOf(hidden) else closedOf(hidden) to fileOf(hidden)
    if (hidden !in all() || !from.exists()) {
      new.delete()
    } else {
      if (!new.renameTo(to)) throw IOException("Can't move ${hidden.name}")
      from.delete()
    }
  }

  fun forgetCopy(hidden: Hidden) = newOf(hidden).delete()

  /** The last step back: also the names can be read again. True if there is no lock any more. */
  fun unlockIfDone(): Boolean {
    if (lock?.leaving != true) return false
    val all = all()
    if (all.any { closedOf(it).exists() }) return false
    whole(list, Kept.JSON.encodeToString(ListSerializer(Hidden.serializer()), all).toByteArray())
    closedList.delete()
    locks.forEach(File::delete)
    return true
  }

  /** For somebody who has lost the code. Nothing is deleted, but the next private video gets a new folder. */
  fun putAside() {
    val free = generateSequence(1) { it + 1 }.map { File(folder.parentFile, "$NAME locked $it") }.first { !it.exists() }
    if (!folder.renameTo(free)) throw IOException("Can't move the folder")
  }

  companion object {
    const val NAME = ".Mira private"
    private const val NEW = ".new"

    fun closed(plain: File) = File(plain.path + ".closed")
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

  /** Whether the videos are encrypted, or are about to be. */
  private val _encrypted = MutableStateFlow(false)
  val encrypted = _encrypted.asStateFlow()

  /** There are some that only open with the code. */
  private val _shut = MutableStateFlow(false)
  val shut = _shut.asStateFlow()

  class Working(val part: Float, val closing: Boolean)

  /** While videos are encrypted or decrypted. */
  private val _working = MutableStateFlow<Working?>(null)
  val working = _working.asStateFlow()

  private val ring = Ring(context.filesDir.resolve("private.key"), Secret::close, Secret::open)
  private val doorway = Doorway { path -> bits(Uri.decode(path.drop(1))) }

  /** Says that something may have to be encrypted or decrypted. */
  private val more = Channel<Unit>(Channel.CONFLATED)

  init {
    scope.launch {
      for (each in more) {
        runCatching(::tend).onFailure { _trouble.value = sorry(it) }
        _working.value = null
      }
    }
  }

  private fun roots(): List<File> = context.getExternalFilesDirs(null).filterNotNull()
    .mapNotNull { it.path.substringBefore("/Android/data/", "").takeIf(String::isNotEmpty)?.let(::File) }

  private fun folders() = roots().map { VaultFolder(it, ring::of) }

  private fun folderFor(path: String): VaultFolder? = roots().firstOrNull { path.startsWith(it.path + "/") }?.let { VaultFolder(it, ring::of) }

  private fun find(path: String): Pair<VaultFolder, Hidden>? {
    val folder = folderFor(path) ?: return null
    return folder.all().firstOrNull { folder.fileOf(it).path == path }?.let { folder to it }
  }

  fun refresh() = work { }

  fun hide(videos: List<Video>) = work {
    for (video in videos) {
      val path = video.path ?: throw IOException(tr("Android doesn't say where {0} is", video.name))
      val folder = folderFor(path) ?: throw IOException("${video.name} is on a storage that can't be changed")
      if (folder.shut) throw IOException(tr("Enter your recovery code first, under “Private videos”."))
      // On a memory card that had none yet
      if (folder.lock == null) folders().firstNotNullOfOrNull { it.lock?.takeIf { lock -> !lock.leaving && !it.shut } }?.let(folder::lock)
      folder.hide(
        File(path),
        Hidden(UUID.randomUUID().toString(), video.name, path, video.size, video.durationMs, video.width, video.height, video.added),
      )
      tellAndroid(path)
    }
  }

  fun giveBack(video: Video) = work {
    val (folder, hidden) = find(video.path ?: return@work) ?: return@work
    if (folder.fileOf(hidden).exists()) tellAndroid(folder.giveBack(hidden).path) else folder.change(hidden.copy(back = true))
  }

  /** Not on the main thread. */
  fun delete(video: Video): Boolean = synchronized(this) { find(video.path ?: return false)?.let { (folder, hidden) -> folder.remove(hidden) } ?: false }

  fun forgetTrouble() {
    _trouble.value = null
  }

  /** What belongs to them and shouldn't be told to anyone. Not on the main thread. */
  fun keys(): Set<String> = synchronized(this) { folders().flatMap { runCatching { it.all() }.getOrDefault(emptyList()) } }.mapTo(HashSet()) { "${it.name}|${it.size}" }

  // Playing

  /** What the engine opens. */
  fun source(path: String): String = if (VaultFolder.closed(File(path)).exists()) doorway.address("/" + Uri.encode(path)) else path

  fun bits(path: String): Bits {
    val closed = VaultFolder.closed(File(path))
    if (!closed.exists()) return File(path).inputStream().channel.bits()
    return ClosedFile(closed, folderFor(path)?.lock?.let(ring::of) ?: throw IOException("The private videos are encrypted"))
  }

  // Encrypting

  /** The code that was written down, for somebody who may see the videos anyway. */
  fun code(): String? = folders().firstNotNullOfOrNull { folder -> folder.lock?.let { lock -> ring.all().firstOrNull { it.lock.id == lock.id } } }?.code

  /** From now on everything is encrypted. The [code] counts unless there is one already. */
  fun encrypt(code: String) = work {
    val folders = folders()
    val old = folders.filter { it.lock != null && !it.shut }
    val lock = old.firstNotNullOfOrNull { it.lock }?.copy(leaving = false) ?: Key().let { key ->
      // The phone has it before anything is closed with it
      Code.lock(key, code).also { ring.keep(Held(it, key.text(), code)) }
    }
    old.forEach { it.lock(it.lock!!.copy(leaving = false)) }
    folders.filterIndexed { i, folder -> folder.lock == null && !folder.shut && (i == 0 || folder.folder.isDirectory) }.forEach { it.lock(lock) }
  }

  fun decrypt() = work { folders().filter { !it.shut }.forEach { folder -> folder.lock?.let { folder.lock(it.copy(leaving = true)) } } }

  /** False if it is another code. */
  suspend fun enter(code: String): Boolean = withContext(Dispatchers.IO) {
    var fits = false
    synchronized(this@Vault) {
      for (lock in folders().filter { it.shut }.mapNotNull { it.lock }) {
        val key = Code.open(lock, code) ?: continue
        ring.keep(Held(lock, key.text(), Code.tidy(code).chunked(4).joinToString("-")))
        fits = true
      }
    }
    if (fits) refresh()
    fits
  }

  fun putAside() = work { folders().filter { it.shut }.forEach(VaultFolder::putAside) }

  /** Brings every file into the state it should be in. It takes up where it was, if the app was ended in between. */
  private fun tend() {
    fun open() = folders().filter { !it.shut }
    val tasks = synchronized(this) {
      open().forEach { runCatching(it::tidy) }
      open().flatMap { folder -> runCatching { folder.all() }.getOrDefault(emptyList()).filter(folder::needsTurning).map { folder to it } }
    }
    val whole = tasks.sumOf { it.second.size }.coerceAtLeast(1) * 2
    var done = 0L
    for ((folder, one) in tasks) {
      val closing = folder.fileOf(one).exists()
      _working.value = Working(done.toFloat() / whole, closing)
      try {
        if (folder.folder.usableSpace < one.size + SPARE) throw IOException(tr("“{0}” needs {1} MB of free space for a moment.", one.name, one.size / 1_000_000 + SPARE / 1_000_000))
        var said = done
        folder.copy(one) { bytes ->
          done += bytes
          if (done - said > whole / 200) {
            said = done
            _working.value = Working(done.toFloat() / whole, closing)
          }
          true
        }
        synchronized(this) { folder.swap(one) }
      } catch (e: Exception) {
        synchronized(this) {
          folder.forgetCopy(one)
          val now = runCatching { folder.all() }.getOrDefault(emptyList()).firstOrNull { it.file == one.file }
          // It was put back or deleted meanwhile. That is no trouble
          if (now != null) _trouble.value = sorry(e)
          if (now?.back == true && one.back) folder.change(now.copy(back = false))
        }
      }
      publish()
    }
    synchronized(this) {
      for (folder in open()) {
        folder.all().filter { it.back && folder.fileOf(it).exists() && !folder.closedOf(it).exists() }.forEach { tellAndroid(folder.giveBack(it).path) }
        val id = folder.lock?.id
        if (folder.unlockIfDone() && id != null && folders().none { it.lock?.id == id }) ring.drop(id)
      }
    }
    publish()
  }

  /** Each after the other, so that the lists are never written twice at once. */
  private fun work(what: () -> Unit) {
    scope.launch {
      synchronized(this@Vault) { runCatching(what).onFailure { _trouble.value = sorry(it) } }
      publish()
      more.trySend(Unit)
    }
  }

  private fun sorry(why: Throwable) = tr("That didn't work. {0}", why.message.orEmpty())

  private fun publish() = synchronized(this) {
    val folders = folders()
    _shut.value = folders.any { it.shut }
    _encrypted.value = folders.any { it.lock?.leaving == false }
    _videos.value = folders.flatMap { folder ->
      runCatching { folder.all() }.getOrDefault(emptyList()).filter(folder::exists).map { it.video(folder) }
    }
    _looked.value = true
  }

  private fun Hidden.video(folder: VaultFolder): Video {
    // Its name while it isn't encrypted, also if it is. So it stays the same while one looks at it
    val file = folder.fileOf(this)
    return Video(
      address = Uri.fromFile(file).toString(), name = name, path = file.path, durationMs = durationMs, size = size,
      width = width, height = height, added = added, hidden = true,
    )
  }

  private fun tellAndroid(path: String) = MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ -> library.refresh() }

  companion object {
    private const val SPARE = 50_000_000L

    /** Moving a file out of sight takes more than seeing it. */
    fun mayMove(context: Context): Boolean = if (Build.VERSION.SDK_INT >= 30) {
      Environment.isExternalStorageManager()
    } else {
      context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
  }
}
