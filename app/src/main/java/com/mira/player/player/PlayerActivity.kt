package com.mira.player.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.Rational
import android.view.InputDevice
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.mira.player.Anew
import com.mira.player.App
import com.mira.player.R
import com.mira.player.data.Library
import com.mira.player.data.Links
import com.mira.player.data.Turning
import com.mira.player.tr
import com.mira.player.ui.Glyphs
import com.mira.player.ui.MiraTheme
import com.mira.player.ui.Notices
import com.mira.player.ui.rememberLight
import com.mira.player.ui.rememberPalette
import com.mira.player.ui.takes
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

class PlayerActivity : ComponentActivity(), Frame {
  private val player get() = App.app.player
  private val sound by lazy { getSystemService(AudioManager::class.java) }

  private var smallNow by mutableStateOf(false)
  override var small: Boolean
    get() = smallNow
    private set(value) {
      smallNow = value
      App.app.floating.value = value
    }

  private var brightnessNow by mutableFloatStateOf(0.5f)
  override var brightness: Float
    get() = brightnessNow
    set(value) {
      brightnessNow = value
      window.attributes = window.attributes.apply { screenBrightness = value }
    }

  /** Finer than the phone's own steps, so that a slow finger gets somewhere too. */
  private var volumeNow = 0f
  override var volume: Float
    get() {
      val real = sound.getStreamVolume(AudioManager.STREAM_MUSIC)
      val most = sound.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
      // Changed with the buttons in the meantime
      if ((volumeNow * most).roundToInt() != real) volumeNow = real.toFloat() / most
      return volumeNow
    }
    set(value) {
      volumeNow = value
      val most = sound.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
      runCatching { sound.setStreamVolume(AudioManager.STREAM_MUSIC, (value * most).roundToInt(), 0) }
    }

  private val canFloat by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
  override val float: (() -> Unit)? get() = if (canFloat) ({ runCatching { enterPictureInPictureMode(floating()) } }) else null

  override fun close() = finish()

  override fun rotate() {
    val lying = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    requestedOrientation = if (lying) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    turnedByHand = true
  }

  private fun turnFor(aspect: Double) {
    val how = App.app.settings.now.turning
    val wanted = if (how == Turning.PHONE) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else if (aspect >= 1.0 || how == Turning.SIDEWAYS) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    if (requestedOrientation != wanted) requestedOrientation = wanted
  }

  private var turnedByHand = false

  /** By what the phone knows of the video, so that nothing turns once it is open, or else by what is on the screen. */
  private fun turnToFit() {
    val known = player.video.value?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toDouble() / it.height }
    (known ?: player.aspect.value)?.let(::turnFor)
  }

  /** The buttons of the floating window. */
  private val floatingPressed = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      when (intent.getStringExtra(DOES)) {
        "back" -> player.skip(-App.app.settings.now.skipSeconds)
        "toggle" -> player.toggle()
        "on" -> player.skip(App.app.settings.now.skipSeconds)
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    player.belongsTo(this)
    // Not again when Android makes the screen anew
    if (savedInstanceState == null) open(intent)
    if (player.video.value == null) return finish()
    if (savedInstanceState == null && intent.getBooleanExtra(ANEW, false) && App.app.seen.now[player.video.value?.key]?.soft == true) {
      Notices.say(tr("Your phone's video chip got stuck with this video. It now plays without it."), Glyphs.Info)
    }
    lifecycleScope.launch {
      val silence = player.silence.filterNotNull().first()
      if (small) Anew.end() else if (!isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) Anew.begin(App.app, silence.on)
    }
    // Children only see what was chosen for them, and only as long as there is time
    lifecycleScope.launch {
      combine(App.app.settings.flow, App.app.watchedOver.leftMs, player.video) { settings, left, video -> settings.kids.on && (left == 0L || video?.let(settings.kids::may) != true) }.first { it }
      player.setPaused(true)
      finish()
    }
    if (Ears.possible) App.app.hearing.goOn()

    // Before the video opens, so that it doesn't have to turn afterwards
    turnToFit()

    hideBars()
    window.attributes = window.attributes.apply {
      layoutInDisplayCutoutMode = when {
        Build.VERSION.SDK_INT >= 30 -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        Build.VERSION.SDK_INT >= 28 -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        else -> layoutInDisplayCutoutMode
      }
    }
    brightnessNow = runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f).coerceIn(0.01f, 1f)
    ContextCompat.registerReceiver(this, floatingPressed, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    listening = true

    setContent {
      val film by player.video.collectAsState()
      MiraTheme(rememberPalette(film, video = true), rememberLight(film, true, 1.25f)) {
        PlayerScreen(player, this) {
          // Android shows a new window only once everything in it is drawn, and the engine can't draw yet. So the window comes first
          var shown by remember { mutableStateOf(false) }
          LaunchedEffect(Unit) {
            repeat(2) { withFrameNanos { } }
            shown = true
          }
          if (shown) AndroidView({ context -> SurfaceView(context).also { screen = it }.apply { holder.addCallback(canvas) } }, Modifier.fillMaxSize())
        }
      }
    }

    player.paused.onEach { paused ->
      if (paused) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }.launchIn(lifecycleScope)
    // A film has 24 pictures a second. On a screen that shows 120, each of them can stay for five
    player.pace.onEach { pace -> screen?.holder?.surface?.takes(pace) }.launchIn(lifecycleScope)
    player.aspect.filterNotNull().onEach { aspect ->
      if (!turnedByHand && !small) turnFor(aspect)
    }.launchIn(lifecycleScope)
    var before = player.video.value?.address
    player.video.onEach { video ->
      // The button is for the video one looks at. The next one lies or stands as it was made again
      if (video != null && video.address != before) {
        before = video.address
        turnedByHand = false
        if (!small) turnToFit()
      }
      // Stopped from the bar in the app, while this is the small window
      if (video == null && !isFinishing) return@onEach finish()
      val flag = WindowManager.LayoutParams.FLAG_SECURE
      if (video?.hidden == true) window.addFlags(flag) else window.clearFlags(flag)
    }.launchIn(lifecycleScope)
    if (canFloat) {
      combine(player.paused, player.aspect) { _, _ -> }.onEach { runCatching { setPictureInPictureParams(floating()) } }.launchIn(lifecycleScope)
    }
  }

  private var listening = false
  private var screen: SurfaceView? = null

  override suspend fun copy(from: Rect, into: Bitmap): Boolean {
    val view = screen?.takeIf { it.holder.surface?.isValid == true } ?: return false
    return suspendCancellableCoroutine { waiting ->
      try {
        PixelCopy.request(view, from, into, { result ->
          if (result != PixelCopy.SUCCESS) Log.w("Mira", "no colours from the picture: $result")
          waiting.resume(result == PixelCopy.SUCCESS)
        }, view.handler ?: Handler(Looper.getMainLooper()))
      } catch (gone: IllegalArgumentException) {
        Log.w("Mira", "no picture to take colours from", gone)
        waiting.resume(false)
      }
    }
  }

  private val canvas = object : SurfaceHolder.Callback {
    override fun surfaceCreated(holder: SurfaceHolder) {
      player.attach(holder.surface)
      holder.surface.takes(player.pace.value)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = player.resize(width, height)

    override fun surfaceDestroyed(holder: SurfaceHolder) = player.detach(holder.surface)
  }

  /** What another app asks for. The app itself has already told the player what to play. */
  private fun open(intent: Intent) {
    val uri: Uri? = when (intent.action) {
      Intent.ACTION_VIEW -> intent.data
      Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.let(Links::find)?.let(Uri::parse)
      else -> null
    }
    if (uri != null && App.app.together.isLed(uri.toString())) return App.app.together.follow(uri.toString())
    if (uri != null) player.play(if (uri.scheme == "content" || uri.scheme == "file") App.app.library.outside(uri) else App.app.link(uri.toString()))
    if (uri == null && intent.action == Intent.ACTION_SEND) Toast.makeText(this, tr("There is no link in what you shared"), Toast.LENGTH_LONG).show()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    // Too late for this screen, so on a new one
    if (isFinishing) return startActivity(Intent(intent).setClass(this, PlayerActivity::class.java))
    setIntent(intent)
    open(intent)
  }

  private fun floating(): PictureInPictureParams {
    val aspect = (player.aspect.value ?: (16.0 / 9)).coerceIn(0.42, 2.38)
    val skip = App.app.settings.now.skipSeconds
    fun button(does: String, icon: Int, text: String) = RemoteAction(
      Icon.createWithResource(this, icon), text, text,
      PendingIntent.getBroadcast(this, does.hashCode(), Intent(ACTION).setPackage(packageName).putExtra(DOES, does), PendingIntent.FLAG_IMMUTABLE),
    )
    return PictureInPictureParams.Builder()
      .setAspectRatio(Rational((aspect * 1000).roundToInt(), 1000))
      .setActions(
        listOf(
          button("back", R.drawable.ic_back, tr("Back {0} seconds", skip)),
          if (player.paused.value) button("toggle", R.drawable.ic_play, tr("Play")) else button("toggle", R.drawable.ic_pause, tr("Pause")),
          button("on", R.drawable.ic_on, tr("On {0} seconds", skip)),
        ),
      )
      .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(floatsBySelf()) }
      .build()
  }

  /** Another screen comes on top because one asked for it here: Android's list of files, a page about a word. That is no leaving. */
  private var visiting = false
  private var goesOn = false

  /** Every way to open a screen from here comes through this one. */
  @Deprecated("Deprecated in Java")
  override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
    if (!isFinishing && !small) {
      visiting = true
      goesOn = !player.paused.value
      if (canFloat) runCatching { setPictureInPictureParams(floating()) }
    }
    @Suppress("DEPRECATION")
    super.startActivityForResult(intent, requestCode, options)
  }

  override fun onResume() {
    super.onResume()
    if (!visiting) return
    visiting = false
    if (canFloat) runCatching { setPictureInPictureParams(floating()) }
    if (goesOn && player.isFor(this)) player.setPaused(false)
  }

  private fun floatsBySelf() = !visiting && !player.soundOnly.value && App.app.settings.now.floatWhenLeaving && player.video.value?.hidden != true && !player.paused.value && player.loaded.value

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    if (Build.VERSION.SDK_INT < 31 && canFloat && floatsBySelf()) float?.invoke()
  }

  override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    small = isInPictureInPictureMode
    // The floating window was closed
    if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) finish()
    // Another video may have begun in the small one
    if (!isInPictureInPictureMode && !turnedByHand) player.aspect.value?.let(::turnFor)
  }

  /** Whoever is quicker than the animations of Android isn't always told that this is the small window. Nothing else on a phone is as small. */
  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    small = isInPictureInPictureMode || (newConfig.screenWidthDp < 320 && newConfig.screenHeightDp < 200)
  }

  private fun hideBars() {
    WindowCompat.getInsetsController(window, window.decorView).apply {
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  /** They come back with every dialog, and may ignore what was asked before the window was there. */
  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) hideBars()
  }

  override fun onStart() {
    super.onStart()
    // Whoever picks up the phone in the meantime sees nothing of it
    if (player.video.value?.hidden == true && !App.app.unlocked.value) return finish()
    // What another app hands over may be seen, and what one only hears goes on
    // Back from Android's settings, where one allowed what was missing
    if (player.isFor(this) && player.barred.value && Library.mayReadAllFiles()) player.again()
    if (App.app.locked() && !player.soundOnly.value && intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_SEND) finish()
  }

  override fun onStop() {
    super.onStop()
    // Android tells it late, when another video may already play on another screen
    if (player.isFor(this) && !player.soundOnly.value) player.setPaused(true)
  }

  /** At once, and not when Android cleans up. By then the next video may be playing. */
  override fun finish() {
    leave()
    super.finish()
  }

  /** What one only listens to goes on. The bar in the app then shows it, and leads back here. */
  private fun leave() {
    if (player.isFor(this) && player.soundOnly.value && player.loaded.value && player.video.value?.hidden != true) player.belongsTo(App.app) else player.stopFor(this)
  }

  override fun onDestroy() {
    if (small) small = false
    if (listening) unregisterReceiver(floatingPressed)
    if (isFinishing) leave()
    super.onDestroy()
  }

  override val pressed = MutableSharedFlow<Pair<Press, Int>>(extraBufferCapacity = 8)
  override var typing = false

  /** Before the buttons on the screen get it: with a keyboard, the arrows are for the video. One goes through the buttons with Tab. */
  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val letters = event.device?.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
    val press = if (letters && !typing && !small && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) Press.of(event.keyCode) else null
    if (press == null) return super.dispatchKeyEvent(event)
    if (event.action == KeyEvent.ACTION_DOWN) pressed.tryEmit(press)
    return true
  }

  /** Android shows them all with Meta and /. */
  override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
    super.onProvideKeyboardShortcuts(data, menu, deviceId)
    val skip = App.app.settings.now.skipSeconds
    data += KeyboardShortcutGroup("Mira", Press.entries.filter { it.keys.isNotEmpty() }.map { KeyboardShortcutInfo(it.title(skip), it.keys.first(), 0) })
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
    val skip = App.app.settings.now.skipSeconds
    when (keyCode) {
      KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> player.toggle()
      KeyEvent.KEYCODE_MEDIA_PLAY -> player.setPaused(false)
      KeyEvent.KEYCODE_MEDIA_PAUSE -> player.setPaused(true)
      KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> player.skip(-skip)
      KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> player.skip(skip)
      KeyEvent.KEYCODE_MEDIA_NEXT -> player.playNext()
      KeyEvent.KEYCODE_MEDIA_PREVIOUS -> player.playPrevious()
      else -> return super.onKeyDown(keyCode, event)
    }
    return true
  }

  companion object {
    private const val ACTION = "com.mira.player.FLOATING"
    private const val DOES = "does"

    /** All of the app had to begin anew for this video. */
    const val ANEW = "anew"
  }
}
