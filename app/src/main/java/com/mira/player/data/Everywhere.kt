package com.mira.player.data

import kotlinx.serialization.Serializable
import java.io.File

/**
 * Goes through every folder itself. Android's own list is there at once, but it may lack what somebody copied onto a card elsewhere, and kinds
 * of videos it doesn't know. There is nothing of Android in here, so that it can be tried without a phone.
 */
internal class Everywhere(
  private val roots: List<File>,
  /** Asked before every folder. */
  private val goesOn: () -> Boolean = { true },
  /** How many videos in how many folders there are so far, and how much of the way is done. */
  private val onStep: (videos: Int, folders: Int, part: Float) -> Unit = { _, _, _ -> },
) {
  /** Each folder has a share of the whole way, and gives it on to the folders in it. So one never goes back. */
  private class Place(val folder: File, val inside: String, val from: Float, val share: Float)

  /** Where all the videos are, or null if it had to stop before it was through. */
  fun paths(): List<String>? {
    val found = ArrayList<String>()
    var folders = 0
    val left = ArrayDeque<Place>()
    roots.forEachIndexed { n, root -> left.addFirst(Place(root, "", n.toFloat() / roots.size, 1f / roots.size)) }
    while (left.isNotEmpty()) {
      if (!goesOn()) return null
      val now = left.removeLast()
      val deeper = ArrayList<File>()
      var some = false
      for (file in now.folder.listFiles().orEmpty()) {
        // Asking what something is takes long with many thousands of files, so the name is enough for most of them
        val ending = file.name.substringAfterLast('.', "").lowercase()
        if (isVideo(ending) && !file.isDirectory) {
          if (isThrown(file.name)) continue
          found += file.path
          some = true
        } else if ((isVideo(ending) || !Kinds.known(ending)) && file.isDirectory && !isThrown(file.name) && "${now.inside}/${file.name}".lowercase() !in CLOSED && now.inside.count { it == '/' } < DEEPEST) {
          deeper += file
        }
      }
      if (some) folders++
      onStep(found.size, folders, now.from)
      deeper.forEachIndexed { n, folder -> left.addLast(Place(folder, "${now.inside}/${folder.name}", now.from + now.share * (deeper.size - 1 - n) / deeper.size, now.share / deeper.size)) }
    }
    onStep(found.size, folders, 1f)
    return found
  }

  companion object {
    /** Kinds of videos that Android doesn't know, or takes for something else. */
    val RARE = listOf(
      "vob", "evo", "mxf", "rm", "rmvb", "ogm", "nut", "y4m", "ivf", "bik", "smk", "roq", "dv", "dif", "mk3d", "f4v", "flv", "asf", "wmv", "amv", "nsv", "nuv", "wtv", "dvr-ms", "tp", "trp", "m2v", "m1v",
      "vro", "tod", "264", "265", "h264", "h265", "hevc", "obu", "fli", "flc", "gxf", "ismv", "pva", "viv", "divx", "xvid", "mts", "m2ts", "mjpg", "mjpeg", "mj2", "cavs", "drc", "vc1",
    )
    private val rare = RARE.toSet()

    fun isVideo(ending: String): Boolean = ending in rare || Kinds.of(ending) == FileKind.VIDEO

    /** These belong to other apps, and Android shows them to nobody. */
    private val CLOSED = setOf("/android/data", "/android/obb")
    private const val DEEPEST = 30

    /** What was thrown away, what is only half there, and the small pictures that other apps make. */
    private val THROWN = listOf(
      ".trash", ".recycle", "\$recycle.bin", ".globaltrash", "lost.dir", "system volume information", ".thumbnails", ".android_secure", ".pending-", "._", VaultFolder.NAME.lowercase(),
    )

    private fun isThrown(name: String): Boolean = name.lowercase().let { low -> THROWN.any(low::startsWith) }

    private val ROOT = Regex("""^/storage/(emulated/\d+|[^/]+)""")

    /** Whether somebody may be looking for the file there. Its folders are looked at as well. */
    fun isWanted(path: String): Boolean {
      val inside = path.replace(ROOT, "")
      return CLOSED.none { inside.lowercase().startsWith("$it/") } && inside.split('/').none { it.isNotEmpty() && isThrown(it) }
    }

    /** Whether it was put out of sight: its name begins with a dot, or that of a folder above it, or one of these has the mark for it. */
    fun isTucked(path: String, hasMark: (folder: String) -> Boolean): Boolean {
      val root = ROOT.find(path)?.value.orEmpty()
      var at = path
      while (at.length > root.length) {
        if (at.substringAfterLast('/').startsWith('.')) return true
        at = at.substringBeforeLast('/', "")
        if (at.length > root.length && hasMark(at)) return true
      }
      return false
    }
  }
}

/**
 * A video that Android doesn't take for one: of a rare kind, or in a folder that was put out of sight. What Android doesn't tell about it is
 * looked up in the file itself, once.
 */
@Serializable
internal data class Stray(
  val id: Long,
  val path: String,
  val folderId: Long,
  val folder: String,
  val size: Long,
  val added: Long,
  val tucked: Boolean = false,
  /** Below zero until somebody has looked. */
  val durationMs: Long = -1,
  val width: Int = 0,
  val height: Int = 0,
  val hdr: Boolean = false,
) {
  fun video() = Video(
    address = Video.LOOSE + id, name = path.substringAfterLast('/'), path = path, folderId = folderId, folder = folder, durationMs = durationMs.coerceAtLeast(0), size = size, width = width, height = height,
    added = added, hdr = hdr, tucked = tucked,
  )

  /** What was looked up before still holds, unless it is another file by now. */
  fun knowing(before: Stray?): Stray = if (before == null || before.size != size || before.durationMs < 0) this else copy(durationMs = before.durationMs, width = before.width, height = before.height, hdr = before.hdr)
}
