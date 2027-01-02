package com.mira.player.loading

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.mira.player.App
import com.mira.player.MainActivity
import com.mira.player.R
import com.mira.player.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Lets a video go on getting smaller while one does something else. */
class ShrinkService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var awake: PowerManager.WakeLock? = null
  private var latest = 0

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel(CHANNEL, tr("Make it smaller"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    show()
    awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mira:smaller").apply { acquire(MOST_MS) }
    // It ends by itself: whoever ends it from outside may be faster than it has begun, which Android punishes
    App.app.shrinking.state.onEach { now ->
      if (now is Shrinking.State.Works) getSystemService(NotificationManager::class.java).notify(ID, notification()) else if (latest > 0) stopSelf(latest)
    }.launchIn(scope)
  }

  private fun show() {
    when {
      Build.VERSION.SDK_INT >= 35 -> startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
      Build.VERSION.SDK_INT >= 29 -> startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
      else -> startForeground(ID, notification())
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    show()
    latest = startId
    if (App.app.shrinking.state.value !is Shrinking.State.Works) stopSelf(startId)
    return START_NOT_STICKY
  }

  /** Android gives this six hours a day. */
  override fun onTimeout(startId: Int, fgsType: Int) {
    App.app.shrinking.stop()
    stopSelf()
  }

  override fun onDestroy() {
    scope.cancel()
    awake?.takeIf { it.isHeld }?.release()
    super.onDestroy()
  }

  private fun notification(): Notification {
    val now = App.app.shrinking.state.value as? Shrinking.State.Works
    val part = now?.part ?: 0f
    return Notification.Builder(this, CHANNEL)
      .setSmallIcon(R.drawable.ic_download)
      .setContentTitle(now?.video?.title ?: "Mira")
      .setContentText(if (now?.sound == true) tr("Saving the sound") else tr("Getting smaller"))
      .setProgress(100, (part * 100).toInt(), part == 0f)
      .setContentIntent(PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .build()
  }

  companion object {
    private const val CHANNEL = "smaller"
    private const val ID = 4
    private const val MOST_MS = 6 * 60 * 60 * 1000L

    fun start(context: Context) {
      runCatching { context.startForegroundService(Intent(context, ShrinkService::class.java)) }.onFailure { Log.w("Mira", "it can't go on with the screen off", it) }
    }
  }
}
