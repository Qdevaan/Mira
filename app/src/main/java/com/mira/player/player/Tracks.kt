package com.mira.player.player

import `is`.xyz.mpv.MPVNode
import java.util.Locale

enum class TrackKind { VIDEO, AUDIO, SUBTITLES }

data class Track(
  val id: Int,
  val kind: TrackKind,
  val title: String? = null,
  val language: String? = null,
  val codec: String? = null,
  val channels: Int? = null,
  val selected: Boolean = false,
  val forced: Boolean = false,
  /** The file it comes from, if not from the video itself. */
  val file: String? = null,
  /** A still picture, such as a cover. */
  val still: Boolean = false,
  /** Its number in the video's file. */
  val sourceId: Int? = null,
  /** Shown as the second language. */
  val second: Boolean = false,
) {
  val label: String
    get() {
      val spoken = language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
      val own = title?.takeIf { it.isNotBlank() && !it.equals(spoken, ignoreCase = true) }
      return listOfNotNull(spoken, own).joinToString(" · ").ifEmpty { file?.substringAfterLast('/') ?: "Track $id" }
    }

  val detail: String
    get() = listOfNotNull(
      codec?.uppercase()?.let { NAMES[it] ?: it },
      channels?.let {
        when (it) {
          1 -> "mono"
          2 -> "stereo"
          6 -> "5.1"
          8 -> "7.1"
          else -> "$it channels"
        }
      },
      "only signs and foreign speech".takeIf { forced },
      "from a file".takeIf { file != null },
    ).joinToString(", ")

  /** Pictures of text can't be restyled or searched. */
  val isText: Boolean get() = codec !in setOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub")

  companion object {
    private val NAMES = mapOf(
      "SUBRIP" to "SRT", "HDMV_PGS_SUBTITLE" to "Blu-ray pictures", "DVD_SUBTITLE" to "DVD pictures",
      "DVB_SUBTITLE" to "TV pictures", "MOV_TEXT" to "Text", "WEBVTT" to "VTT", "EAC3" to "E-AC-3", "AC3" to "AC-3",
    )

    fun of(list: MPVNode?): List<Track> = list?.asArray().orEmpty().mapNotNull { node ->
      Track(
        id = node["id"]?.asInt()?.toInt() ?: return@mapNotNull null,
        kind = when (node["type"]?.asString()) {
          "video" -> TrackKind.VIDEO
          "audio" -> TrackKind.AUDIO
          "sub" -> TrackKind.SUBTITLES
          else -> return@mapNotNull null
        },
        title = node["title"]?.asString(),
        language = node["lang"]?.asString(),
        codec = node["codec"]?.asString(),
        channels = node["demux-channel-count"]?.asInt()?.toInt(),
        selected = node["selected"]?.asBoolean() == true && node["main-selection"]?.asInt()?.toInt() != 1,
        forced = node["forced"]?.asBoolean() == true,
        file = node["external-filename"]?.asString(),
        still = node["image"]?.asBoolean() == true || node["albumart"]?.asBoolean() == true,
        sourceId = node["src-id"]?.asInt()?.toInt(),
        second = node["selected"]?.asBoolean() == true && node["main-selection"]?.asInt()?.toInt() == 1,
      )
    }

    /** The subtitles to help out with, for one who has them off: those in the language that is spoken, or in the phone's. */
    fun helper(tracks: List<Track>, phone: String): Track? {
      val subtitles = tracks.filter { it.kind == TrackKind.SUBTITLES && !it.forced }
      val spoken = tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.selected }?.language
      return subtitles.firstOrNull { same(it.language, spoken) }
        ?: subtitles.firstOrNull { same(it.language, phone) }
        ?: subtitles.firstOrNull()
    }

    /** "en", "eng" and "en-GB" are one language. */
    private fun same(one: String?, other: String?): Boolean = one != null && other != null && short(one) == short(other)

    private fun short(tag: String): String {
      val language = tag.substringBefore('-').lowercase()
      return Locale.getISOLanguages().firstOrNull { it == language || runCatching { Locale.forLanguageTag(it).isO3Language }.getOrNull() == language } ?: language
    }
  }
}

data class Chapter(val title: String, val startMs: Long) {
  companion object {
    fun of(list: MPVNode?): List<Chapter> = list?.asArray().orEmpty().mapIndexed { index, node ->
      Chapter(
        title = node["title"]?.asString()?.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}",
        startMs = ((node["time"]?.asDouble() ?: 0.0) * 1000).toLong(),
      )
    }

    fun at(chapters: List<Chapter>, positionMs: Long): Chapter? = chapters.lastOrNull { it.startMs <= positionMs }
  }
}
