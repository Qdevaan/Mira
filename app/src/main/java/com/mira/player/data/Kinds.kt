package com.mira.player.data

import android.webkit.MimeTypeMap

/** What a file is. That says where it goes, and what opens it. */
enum class FileKind {
  VIDEO, SOUND, PICTURE, DOCUMENT, ARCHIVE, APP, OTHER;

  /** Mira plays it itself. */
  val plays: Boolean get() = this == VIDEO || this == SOUND
}

internal object Kinds {
  private val ENDINGS: Map<String, FileKind> = buildMap {
    fun all(kind: FileKind, endings: String) = endings.split(' ').forEach { put(it, kind) }
    all(FileKind.VIDEO, "mp4 m4v mkv mk3d webm mov avi divx ts m2ts mts flv f4v wmv asf mpg mpeg vob ogv ogm 3gp 3g2 rm rmvb mxf")
    all(FileKind.SOUND, "mp3 m4a m4b aac flac ogg oga opus wav wma mka ape wv aif aiff alac ac3 eac3 dts amr mid midi")
    all(FileKind.PICTURE, "jpg jpeg png gif webp avif heic heif bmp svg tif tiff ico dng")
    all(FileKind.DOCUMENT, "pdf epub mobi azw3 fb2 djvu doc docx odt rtf xls xlsx ods csv ppt pptx odp txt md json xml srt vtt ass ssa sub cbz cbr")
    all(FileKind.ARCHIVE, "zip rar 7z tar gz tgz bz2 xz zst lz4 iso img dmg cab")
    all(FileKind.APP, "apk apks xapk apkm aab exe msi deb rpm pkg appimage jar ipa")
  }

  /** What servers call them. Android knows some more. */
  private val TYPES = mapOf(
    "video/mp4" to "mp4", "video/x-matroska" to "mkv", "video/webm" to "webm", "video/quicktime" to "mov", "video/x-msvideo" to "avi", "video/mp2t" to "ts", "video/x-flv" to "flv",
    "video/mpeg" to "mpg", "video/3gpp" to "3gp", "video/x-ms-wmv" to "wmv", "video/ogg" to "ogv", "audio/mpeg" to "mp3", "audio/mp4" to "m4a", "audio/x-m4a" to "m4a",
    "audio/aac" to "aac", "audio/flac" to "flac", "audio/x-flac" to "flac", "audio/ogg" to "ogg", "audio/webm" to "webm", "audio/wav" to "wav", "audio/x-wav" to "wav",
    "image/jpeg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp", "image/avif" to "avif", "image/heic" to "heic", "image/svg+xml" to "svg", "image/bmp" to "bmp", "image/tiff" to "tiff",
    "application/pdf" to "pdf", "application/epub+zip" to "epub", "application/msword" to "doc", "application/rtf" to "rtf", "application/json" to "json", "application/xml" to "xml",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx", "application/vnd.ms-excel" to "xls", "application/vnd.ms-powerpoint" to "ppt",
    "text/plain" to "txt", "text/csv" to "csv", "text/vtt" to "vtt", "text/xml" to "xml", "text/markdown" to "md", "application/x-subrip" to "srt",
    "application/zip" to "zip", "application/x-zip-compressed" to "zip", "application/vnd.rar" to "rar", "application/x-rar-compressed" to "rar", "application/x-7z-compressed" to "7z",
    "application/x-tar" to "tar", "application/gzip" to "gz", "application/x-gzip" to "gz", "application/x-bzip2" to "bz2", "application/x-xz" to "xz", "application/x-iso9660-image" to "iso",
    "application/vnd.android.package-archive" to "apk", "application/x-msdownload" to "exe", "application/x-msi" to "msi", "application/vnd.debian.binary-package" to "deb", "application/java-archive" to "jar",
  )

  /** These make a page or an answer. What comes from them is called something else. */
  private val PROGRAMS = setOf("php", "asp", "aspx", "jsp", "jspx", "cgi", "do", "action", "html", "htm", "xhtml", "shtml", "pl", "py", "ashx", "axd", "cfm")
  private val ENDING = Regex("""[a-z0-9]{1,8}""")

  fun of(ending: String, type: String = ""): FileKind = if (type.startsWith("audio/")) FileKind.SOUND else ENDINGS[ending.lowercase()] ?: when {
    type.startsWith("video/") -> FileKind.VIDEO
    type.startsWith("image/") -> FileKind.PICTURE
    type.startsWith("text/") -> FileKind.DOCUMENT
    else -> FileKind.OTHER
  }

  fun known(ending: String): Boolean = ending.lowercase() in ENDINGS

  fun isProgram(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in PROGRAMS

  /** How the name of a file ends, or nothing if that is only a part of its name. */
  fun endingOf(name: String): String? = name.substringAfterLast('.', "").lowercase().takeIf { known(it) || ENDING.matches(it) && it.any(Char::isLetter) && it !in PROGRAMS && name.length > it.length + 1 }

  /** The ending that belongs to what a server calls a type. */
  fun endingFor(type: String): String? =
    TYPES[type] ?: runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(type) }.getOrNull()?.takeIf { it != "bin" && it !in PROGRAMS }

  /** What Android calls it. Without that, no app says that it can open it. */
  fun typeOf(ending: String): String? =
    TYPES.entries.firstOrNull { it.value == ending.lowercase() }?.key ?: runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending.lowercase()) }.getOrNull()
}
