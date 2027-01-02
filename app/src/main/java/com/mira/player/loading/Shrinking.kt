package com.mira.player.loading

import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.mira.player.App
import com.mira.player.data.FileKind
import com.mira.player.data.Shrink
import com.mira.player.data.Trouble
import com.mira.player.data.Video
import com.mira.player.tr
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Makes a smaller copy of a video, or one that is only heard, one at a time. The video itself stays as it is. [scope] has to be the main thread's. */
class Shrinking(private val app: App, private val scope: CoroutineScope) {
  sealed interface State {
    val video: Video

    /** Whether only the sound was asked for. */
    val sound: Boolean

    data class Works(override val video: Video, val part: Float, override val sound: Boolean = false) : State
    data class Done(override val video: Video, val name: String, val bytes: Long, override val sound: Boolean = false, val place: Uri? = null) : State
    data class Failed(override val video: Video, val why: String, override val sound: Boolean = false) : State
  }

  private val _state = MutableStateFlow<State?>(null)
  val state = _state.asStateFlow()

  private var job: Job? = null

  fun start(video: Video, how: Shrink) {
    if (_state.value is State.Works) return
    _state.value = State.Works(video, 0f)
    job = scope.launch {
      val file = app.cacheDir.resolve("smaller.mp4")
      ShrinkService.start(app)
      _state.value = try {
        withContext(Dispatchers.IO) { if (app.cacheDir.usableSpace < how.bytes * 5 / 2 + SPARE) throw Trouble(tr("There isn't enough space on the phone.")) }
        val made = convert(video, file, MimeTypes.BASE_TYPE_VIDEO) { item, transformer ->
          val settings = VideoEncoderSettings.Builder().setBitrate(how.bitrate).build()
          transformer.setVideoMimeType(mime(how.kind)).setEncoderFactory(DefaultEncoderFactory.Builder(app).setRequestedVideoEncoderSettings(settings).build())
          item.setEffects(Effects(emptyList(), listOf(Presentation.createForShortSide(how.side))))
        }
        // Otherwise one would delete the large one for a picture nobody can see anything in
        if (!how.isMet(made.width, made.height)) throw IOException("asked for ${how.side}, got ${made.width} x ${made.height}")
        val bytes = file.length()
        // Some phones don't care about what they are asked for
        if (bytes >= video.size) throw Trouble(tr("It would not get any smaller. Nothing was changed."))
        val (name, _) = withContext(Dispatchers.IO) { keep("${video.name.substringBeforeLast('.')} ${how.side}p", "mp4", FileKind.VIDEO, file) }
        app.library.refresh()
        State.Done(video, name, bytes)
      } catch (stopped: CancellationException) {
        throw stopped
      } catch (broken: Exception) {
        Log.w("Mira", "can't make it smaller", broken)
        State.Failed(video, (broken as? Trouble)?.message ?: tr("Your phone can't convert this video."))
      } finally {
        file.delete()
      }
    }
  }

  /** Saves what one hears in a video as a file of its own. Where the phone takes the sound as it is, nothing of it is lost. */
  fun sound(video: Video) {
    if (_state.value is State.Works) return
    _state.value = State.Works(video, 0f, sound = true)
    job = scope.launch {
      val file = app.cacheDir.resolve("sound.m4a")
      ShrinkService.start(app)
      _state.value = try {
        if (withContext(Dispatchers.IO) { isSilent(video) }) throw Trouble(tr("This video has no sound."))
        convert(video, file, MimeTypes.BASE_TYPE_AUDIO) { item, transformer ->
          transformer.setAudioMimeType(MimeTypes.AUDIO_AAC)
          item.setRemoveVideo(true)
        }
        val bytes = file.length()
        val (name, place) = withContext(Dispatchers.IO) { keep(video.name.substringBeforeLast('.'), "m4a", FileKind.SOUND, file) }
        State.Done(video, name, bytes, sound = true, place = place)
      } catch (stopped: CancellationException) {
        throw stopped
      } catch (broken: Exception) {
        Log.w("Mira", "can't take the sound out", broken)
        State.Failed(video, (broken as? Trouble)?.message ?: tr("Your phone can't convert this sound."), sound = true)
      } finally {
        file.delete()
      }
    }
  }

  /** Only if Android is sure of it. It doesn't know every kind of file. */
  private fun isSilent(video: Video): Boolean {
    val reader = MediaMetadataRetriever()
    return try {
      reader.setDataSource(app, video.uri)
      reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null && reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == null
    } catch (unknown: Exception) {
      false
    } finally {
      runCatching { reader.release() }
    }
  }

  fun stop() {
    job?.cancel()
    forget()
  }

  /** What came of it was seen. */
  fun forget() {
    _state.value = null
  }

  @OptIn(UnstableApi::class)
  private suspend fun convert(video: Video, into: File, kind: String, how: (EditedMediaItem.Builder, Transformer.Builder) -> Unit): ExportResult {
    lateinit var transformer: Transformer
    val watch = scope.launch {
      val holder = ProgressHolder()
      while (true) {
        delay(500)
        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE && _state.value is State.Works) _state.value = State.Works(video, holder.progress / 100f, sound = kind == MimeTypes.BASE_TYPE_AUDIO)
      }
    }
    try {
      return suspendCancellableCoroutine { waits ->
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(video.address)))
        transformer = Transformer.Builder(app).also { how(item, it) }
          .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
              if (waits.isActive) waits.resume(exportResult)
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
              if (waits.isActive) waits.resumeWithException(IOException(exportException.errorCodeName, exportException))
            }
          }).build()
        waits.invokeOnCancellation { scope.launch { transformer.cancel() } }
        transformer.start(item.build(), into.path)
      }
    } finally {
      watch.cancel()
    }
  }

  private fun keep(name: String, ending: String, kind: FileKind, file: File): Pair<String, Uri> {
    val place = Saving.make(app, name, ending, kind)
    try {
      Saving.open(app, place).use { to -> file.inputStream().use { from -> java.io.FileOutputStream(to.fileDescriptor).use { from.copyTo(it, 1 shl 20) } } }
      return Saving.finish(app, place) to place
    } catch (broken: Exception) {
      Saving.discard(app, place)
      throw broken
    }
  }

  companion object {
    private const val SPARE = 200L * 1024 * 1024

    private fun mime(kind: Shrink.Kind) = if (kind == Shrink.Kind.HEVC) "video/hevc" else "video/avc"

    /** The largest picture each kind can be made in. Asking takes a moment, so not on the main thread. */
    private val makers by lazy {
      val all = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder } }.getOrDefault(emptyList())
      Shrink.Kind.entries.associateWith { kind -> all.mapNotNull { runCatching { it.getCapabilitiesForType(mime(kind)).videoCapabilities }.getOrNull() } }
    }

    /** What this phone can make of a video. */
    fun of(video: Video): List<Shrink> = Shrink.of(video) { long, short ->
      Shrink.Kind.entries.firstOrNull { kind ->
        // Every one of them can do multiples of 16
        makers[kind].orEmpty().any { it.isSizeSupported(long / 16 * 16, short / 16 * 16) }
      }
    }
  }
}
