package com.mira.player.ui

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Names that people know, for what the engine calls something else. */
internal object Known {
  val pictures = listOf(
    "H.264" to "h264", "H.265 (HEVC)" to "hevc", "H.266 (VVC)" to "vvc", "AV1" to "av1", "VP9" to "vp9", "VP8" to "vp8", "MPEG-4, DivX, Xvid" to "mpeg4", "DivX 3" to "msmpeg4v3",
    "MPEG-2 (DVD)" to "mpeg2video", "MPEG-1" to "mpeg1video", "VC-1 (Blu-ray)" to "vc1", "Windows Media" to "wmv3", "RealVideo" to "rv40", "ProRes" to "prores", "DNxHD" to "dnxhd",
    "CineForm" to "cfhd", "APV" to "apv", "DV camcorders" to "dvvideo", "Motion JPEG" to "mjpeg", "H.263" to "h263", "Flash" to "flv1", "On2 VP6" to "vp6f", "Theora" to "theora",
    "Sorenson" to "svq3", "Cinepak" to "cinepak", "Indeo" to "indeo5", "FFV1" to "ffv1", "HuffYUV" to "huffyuv", "AVS" to "cavs", "GIF" to "gif",
  )
  val sounds = listOf(
    "AAC" to "aac", "MP3" to "mp3", "Dolby Digital" to "ac3", "Dolby Digital Plus" to "eac3", "Dolby TrueHD" to "truehd", "DTS, DTS-HD" to "dts", "FLAC" to "flac", "ALAC" to "alac",
    "Opus" to "opus", "Vorbis" to "vorbis", "WMA" to "wmav2", "WMA Pro" to "wmapro", "MP2" to "mp2", "AMR" to "amr_nb", "Monkey's Audio" to "ape", "WavPack" to "wavpack", "TTA" to "tta",
    "TAK" to "tak", "Musepack" to "musepack8", "RealAudio" to "cook", "ATRAC" to "atrac3p", "DSD" to "dsd_lsbf", "Speex" to "speex", "xHE-AAC, LOAS" to "aac_latm", "PCM" to "pcm_s24le",
  )
  /** The engine only lists pictures and sounds. These are always part of FFmpeg. */
  val texts = listOf(
    "SRT", "ASS and SSA", "WebVTT", "Blu-ray (PGS)", "DVD (VobSub)", "TV (DVB)", "MP4 text", "SAMI", "MicroDVD", "SubViewer", "MPL2", "RealText", "Closed captions",
  )
  val files = listOf(
    "MKV, WebM" to "matroska", "MP4, MOV, 3GP" to "mov", "AVI" to "avi", "TS, M2TS" to "mpegts", "MPG, VOB" to "mpeg", "WMV, ASF" to "asf", "FLV" to "flv", "RM, RMVB" to "rm",
    "OGG, OGV" to "ogg", "MXF" to "mxf", "HLS" to "hls", "DASH" to "dash", "FLAC" to "flac", "MP3" to "mp3", "WAV" to "wav",
  )

  /** Only what the engine says it has. */
  fun there(names: List<Pair<String, String>>, all: List<String>): List<String> {
    val parts = all.flatMap { it.split(',') }.toSet()
    return names.filter { it.second in parts }.map { it.first }
  }
}

/** What the video chip of this phone does by itself. */
private fun chip(): List<String> = listOf(
  "H.264" to "video/avc", "H.265" to "video/hevc", "H.266" to "video/vvc", "AV1" to "video/av01", "VP9" to "video/x-vnd.on2.vp9", "VP8" to "video/x-vnd.on2.vp8", "Dolby Vision" to "video/dolby-vision",
  "MPEG-4" to "video/mp4v-es", "MPEG-2" to "video/mpeg2", "APV" to "video/apv",
).let { known ->
  fun MediaCodecInfo.isChip() = if (Build.VERSION.SDK_INT >= 29) isHardwareAccelerated else !name.startsWith("OMX.google.") && !name.startsWith("c2.android.")
  val chips = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder && it.isChip() }.flatMap { it.supportedTypes.toList() }.map { it.lowercase() }.toSet()
  known.filter { it.second in chips }.map { it.first }
}

@Composable
internal fun Formats() {
  val all by produceState<Pair<List<String>, List<String>>?>(null) { value = App.app.player.abilities() }
  val chip by produceState<List<String>?>(null) { value = withContext(Dispatchers.Default) { runCatching { chip() }.getOrDefault(emptyList()) } }
  val (codecs, files) = all ?: return RowBones(6, picture = false)
  Note(tr("Mira brings its own decoders for {0} kinds of video and sound, and opens {1} kinds of files and streams. Whatever your phone's chip can't do, they do in software.", codecs.size, files.size))
  Heading(tr("Video"))
  Note(Known.there(Known.pictures, codecs).joinToString(" · "))
  Heading(tr("Sound"))
  Note(Known.there(Known.sounds, codecs).joinToString(" · "))
  Heading(tr("Subtitles"))
  Note(Known.texts.joinToString(" · "))
  Heading(tr("Files and streams"))
  Note(Known.there(Known.files, files).joinToString(" · "))
  chip?.takeIf { it.isNotEmpty() }?.let {
    Heading(tr("Your phone's video chip"))
    Note(it.joinToString(" · ") + tr("\nThese use the least battery."))
  }
  if (Build.VERSION.SDK_INT >= 30 && !Library.mayReadAllFiles()) {
    val context = LocalContext.current
    Heading(tr("Rare files"))
    Goes(tr("Show all types of video files"), tr("Android hides some types, such as VOB and RMVB, until you allow “access to all files”"), Glyphs.Movie, Hue.BLUE) {
      runCatching { context.startActivity(allFilesPage(context.packageName)) }
    }
  }
  Heading(tr("What can't be played"))
  Note(tr("Copy-protected videos, such as downloads inside the Netflix or Disney+ apps."))
}
