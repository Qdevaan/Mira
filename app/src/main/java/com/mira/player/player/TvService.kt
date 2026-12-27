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
import android.net.wifi.WifiManager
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Keeps the phone handing over the file to the TV when its screen is off. */
class TvService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val tv get() = App.app.tv
  private var awake: PowerManager.WakeLock? = null
  private var wifi: WifiManager.WifiLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel(CHANNEL, tr("Play on a TV"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    show()
    awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mira:tv").apply { acquire(MOST_MS) }
    @Suppress("DEPRECATION")
    wifi = applicationContext.getSystemService(WifiManager::class.java)?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Mira:tv")?.apply { acquire() }
    // It ends by itself: whoever ends it from outside may be faster than it has begun, which Android punishes
    combine(tv.paused, tv.showing) { _, now -> now }.onEach { now ->
      if (now != null) getSystemService(NotificationManager::class.java).notify(ID, notification()) else if (latest > 0) stopSelf(latest)
    }.launchIn(scope)
  }

  private var latest = 0

  private fun show() {
    if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, notification())
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    show()
    latest = startId
    when (intent?.action) {
      TOGGLE -> tv.toggle()
      STOP -> tv.stop()
    }
    if (tv.showing.value == null) stopSelf(startId)
    return START_NOT_STICKY
  }

  override fun onDestroy() {
    scope.cancel()
    awake?.takeIf { it.isHeld }?.release()
    wifi?.takeIf { it.isHeld }?.release()
    super.onDestroy()
  }

  private fun notification(): Notification {
    val now = tv.showing.value
    val paused = tv.paused.value
    fun button(does: String, icon: Int, text: String) = Notification.Action.Builder(
      Icon.createWithResource(this, icon), text, PendingIntent.getService(this, does.hashCode(), Intent(this, TvService::class.java).setAction(does), PendingIntent.FLAG_IMMUTABLE),
    ).build()
    return Notification.Builder(this, CHANNEL)
      .setSmallIcon(R.drawable.ic_play)
      .setContentTitle(now?.video?.title ?: "Mira")
      .setContentText(now?.let { tr("On {0}", it.tv.name) })
      .setContentIntent(PendingIntent.getActivity(this, 3, MainActivity.tv(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .addAction(if (paused) button(TOGGLE, R.drawable.ic_play, tr("Play")) else button(TOGGLE, R.drawable.ic_pause, tr("Pause")))
      .addAction(button(STOP, R.drawable.ic_pause, tr("Stop")))
      .build()
  }

  companion object {
    private const val CHANNEL = "tv"
    private const val ID = 3
    private const val TOGGLE = "toggle"
    private const val STOP = "stop"

    /** Longer than any film. */
    private const val MOST_MS = 8 * 60 * 60 * 1000L

    fun start(context: Context) {
      runCatching { context.startForegroundService(Intent(context, TvService::class.java)) }.onFailure { Log.w("Mira", "the TV can't be served with the screen off", it) }
    }
  }
}
