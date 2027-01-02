package com.mira.player.player

import `is`.xyz.mpv.MPVNode
import com.mira.player.Tongue
import com.mira.player.listed
import com.mira.player.said
import com.mira.player.tr
import java.io.File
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
      if (isHeard) return tr("From the speech")
      val spoken = language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Tongue.locale) }?.takeIf { it.isNotBlank() }
      val name = file?.substringAfterLast('/')
      // The engine calls a file next to the video by the end of its name, such as "srt"
      val own = title?.takeIf { it.isNotBlank() && !it.equals(spoken, ignoreCase = true) && name?.endsWith(it, ignoreCase = true) != true }
      return listOfNotNull(spoken, own).joinToString(" · ").ifEmpty { name ?: tr("Track {0}", id) }
    }

  val detail: String
    get() = listOfNotNull(
      codec?.uppercase()?.let { NAMES[it]?.let { name -> tr(name) } ?: it },
      channels?.let {
        when (it) {
          1 -> tr("mono")
          2 -> tr("stereo")
          6 -> "5.1"
          8 -> "7.1"
          else -> tr("{0} channels", it)
        }
      },
      tr("only signs and foreign speech").takeIf { forced },
      tr("from a file").takeIf { file != null },
    ).listed()

  /** Written down by the phone. */
  val isHeard: Boolean get() = file != null && Hearing.isOurs(File(file))

  /** Pictures of text can't be restyled or searched. */
  val isText: Boolean get() = codec !in setOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub")

  companion object {
    /** What makes styled subtitles [width] percent wide. They measure in a unit of their own, which their [header] tells. */
    fun sides(header: String, width: Int): String {
      fun size(name: String) = Regex("(?mi)^\\s*$name:\\s*(\\d+)").find(header)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
      val wide = size("PlayResX") ?: size("PlayResY")?.let { it * 4 / 3 } ?: 384
      val side = wide * (100 - width.coerceIn(10, 100)) / 200
      return "MarginL=$side,MarginR=$side"
    }

    private val NAMES = mapOf(
      "SUBRIP" to "SRT", "HDMV_PGS_SUBTITLE" to said("Blu-ray pictures"), "DVD_SUBTITLE" to said("DVD pictures"),
      "DVB_SUBTITLE" to said("TV pictures"), "MOV_TEXT" to said("Text"), "WEBVTT" to "VTT", "EAC3" to "E-AC-3", "AC3" to "AC-3",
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
        title = node["title"]?.asString()?.takeIf { it.isNotBlank() } ?: tr("Chapter {0}", index + 1),
        startMs = ((node["time"]?.asDouble() ?: 0.0) * 1000).toLong(),
      )
    }

    fun at(chapters: List<Chapter>, positionMs: Long): Chapter? = chapters.lastOrNull { it.startMs <= positionMs }
  }
}
