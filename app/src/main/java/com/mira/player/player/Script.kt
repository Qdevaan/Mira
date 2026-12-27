package com.mira.player.player

import android.content.Context
import android.net.Uri
import android.util.Log
import com.mira.player.data.Inside
import com.mira.player.data.Line
import com.mira.player.data.Lines
import com.mira.player.data.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Everything that is said in a video, as its subtitles have it. Read when one first asks for it. */
class Script(private val context: Context, private val scope: CoroutineScope) {
  sealed interface State {
    data object Reading : State
    data class Read(val lines: List<Line>, val track: Track) : State
    data class None(val why: String) : State
  }

  private val _state = MutableStateFlow<State?>(null)
  val state = _state.asStateFlow()

  private var job: Job? = null
  private var held: Pair<String, Track>? = null

  fun forget() {
    job?.cancel()
    held = null
    _state.value = null
  }

  fun read(video: Video, tracks: List<Track>, added: (String) -> Uri?) {
    val texts = tracks.filter { it.kind == TrackKind.SUBTITLES && it.isText }
    val track = texts.firstOrNull { it.selected } ?: Track.helper(tracks.filter { it.kind != TrackKind.SUBTITLES || it.isText }, Locale.getDefault().language)
    if (track == null) {
      val pictures = tracks.any { it.kind == TrackKind.SUBTITLES && !it.isText }
      _state.value = State.None(if (pictures) "The subtitles in this video are pictures, so they can't be searched." else "This video has no subtitles to search in.")
      return
    }
    // Whether it is chosen changes nothing about what is in it
    val wanted = video.address to track.copy(selected = false)
    if (held == wanted) return
    job?.cancel()
    held = wanted
    _state.value = State.Reading
    job = scope.launch(Dispatchers.IO) {
      val lines = runCatching { if (track.file != null) fromFile(track.file, added) else fromVideo(video, track) { isActive } }.onFailure { Log.w("Mira", "can't read the subtitles", it) }.getOrNull()
      if (!isActive) return@launch
      _state.value = if (lines.isNullOrEmpty()) State.None("The subtitles of this video can be shown, but not searched.") else State.Read(lines, track)
    }
  }

  private fun fromFile(path: String, added: (String) -> Uri?): List<Line> {
    val file = File(path)
    val bytes = if (file.canRead()) file.readBytes() else added(path)?.let { uri -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
    return bytes?.let(Lines::read).orEmpty()
  }

  private fun fromVideo(video: Video, track: Track, goOn: () -> Boolean): List<Line>? =
    video.channel(context)?.use { Inside.lines(it, track.sourceId ?: return null, goOn = goOn) }
}
