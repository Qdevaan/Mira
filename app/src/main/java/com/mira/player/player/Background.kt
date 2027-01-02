package com.mira.player.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.mira.player.App
import com.mira.player.R
import com.mira.player.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** Keeps the sound going when the screen is off or another app is open. Only there for "Sound only". */
class Background : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val player get() = App.app.player

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel(CHANNEL, tr("Sound only"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    if (Build.VERSION.SDK_INT >= 29) {
      startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    } else {
      startForeground(ID, notification())
    }
    combine(player.paused, player.card) { _, _ -> }.onEach {
      getSystemService(NotificationManager::class.java).notify(ID, notification())
    }.launchIn(scope)
    // Who pauses and doesn't come back has left. Where one was is kept, and nothing of Mira runs any more
    scope.launch {
      combine(player.paused, App.app.inFront) { paused, front -> paused && !front }.distinctUntilChanged().collectLatest { left ->
        if (!left) return@collectLatest
        delay(LEFT_MS)
        player.stop()
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      BACK -> player.skip(-App.app.settings.now.skipSeconds)
      TOGGLE -> player.toggle()
      ON -> player.skip(App.app.settings.now.skipSeconds)
    }
    return START_NOT_STICKY
  }

  /** Swiped away in the list of open apps. */
  override fun onTaskRemoved(rootIntent: Intent?) {
    player.stop()
    stopSelf()
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  private fun notification(): Notification {
    val video = player.video.value
    val card = player.card.value
    val skip = App.app.settings.now.skipSeconds
    fun button(does: String, icon: Int, text: String) = Notification.Action.Builder(
      Icon.createWithResource(this, icon), text,
      PendingIntent.getService(this, does.hashCode(), Intent(this, Background::class.java).setAction(does), PendingIntent.FLAG_IMMUTABLE),
    ).build()
    val open = PendingIntent.getActivity(this, 0, Intent(this, PlayerActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Builder(this, CHANNEL)
      .setSmallIcon(R.drawable.ic_play)
      .setContentTitle(card.title)
      .setContentText(card.about)
      .setLargeIcon(card.picture)
      .setContentIntent(open)
      .setOngoing(!player.paused.value)
      .setVisibility(if (video?.hidden == true) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
      .addAction(button(BACK, R.drawable.ic_back, tr("Back {0} seconds", skip)))
      .addAction(if (player.paused.value) button(TOGGLE, R.drawable.ic_play, tr("Play")) else button(TOGGLE, R.drawable.ic_pause, tr("Pause")))
      .addAction(button(ON, R.drawable.ic_on, tr("On {0} seconds", skip)))
      .setStyle(Notification.MediaStyle().setMediaSession(player.sessionToken).setShowActionsInCompactView(0, 1, 2))
      .build()
  }

  companion object {
    private const val CHANNEL = "sound"
    private const val ID = 1
    private const val BACK = "back"
    private const val TOGGLE = "toggle"
    private const val ON = "on"
    private const val LEFT_MS = 10 * 60_000L

    fun set(context: Context, on: Boolean) {
      val service = Intent(context, Background::class.java)
      runCatching { if (on) context.startForegroundService(service) else context.stopService(service) }
        .onFailure { Log.w("Mira", "the sound can't go on by itself", it) }
    }
  }
}
