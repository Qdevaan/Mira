package com.mira.player.loading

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
import android.os.PowerManager
import android.util.Log
import com.mira.player.App
import com.mira.player.MainActivity
import com.mira.player.R
import com.mira.player.tr
import com.mira.player.ui.size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample

/** Keeps the downloads going while another app is open or the screen is off, and shows how far they are. */
class Loading : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var awake: PowerManager.WakeLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  @OptIn(kotlinx.coroutines.FlowPreview::class)
  override fun onCreate() {
    super.onCreate()
    channel(this)
    show()
    awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mira:downloads").apply { acquire(MOST_MS) }
    App.app.downloads.now.sample(1000).onEach { now -> getSystemService(NotificationManager::class.java).notify(ID, notification(this, now)) }.launchIn(scope)
  }

  private fun show() {
    val now = notification(this, App.app.downloads.now.value)
    if (Build.VERSION.SDK_INT >= 29) startForeground(ID, now, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, now)
  }

  private var latest = 0

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    // Android wants to see it each time
    show()
    // It ends by itself: whoever ends it from outside may be faster than it has begun, which Android punishes
    val first = latest == 0
    latest = startId
    if (first) App.app.downloads.busy.onEach { if (!it) stopSelf(latest) }.launchIn(scope)
    if (!App.app.downloads.busy.value) stopSelf(startId)
    if (intent?.action == PAUSE) App.app.downloads.pauseAll(null)
    return START_NOT_STICKY
  }

  /** Android gives downloads six hours a day while the app isn't open. */
  override fun onTimeout(startId: Int, fgsType: Int) {
    App.app.downloads.pauseAll(tr("Android paused this after six hours."))
    stopSelf()
  }

  override fun onDestroy() {
    scope.cancel()
    awake?.takeIf { it.isHeld }?.release()
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL = "downloads"
    const val ID = 2
    private const val PAUSE = "pause"
    private const val MOST_MS = 6 * 60 * 60 * 1000L

    fun notification(context: Context, all: Map<String, Downloads.Now>): Notification {
      channel(context)
      val downloads = App.app.downloads
      val one = downloads.all.value.firstOrNull { it.id == all.keys.singleOrNull() }
      val part = all.values.map { it.part }.average().takeIf { !it.isNaN() }?.toFloat()
      val pause = PendingIntent.getService(context, 0, Intent(context, Loading::class.java).setAction(PAUSE), PendingIntent.FLAG_IMMUTABLE)
      return Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_download)
        .setContentTitle(one?.name ?: if (all.size > 1) tr("{0} downloads running", all.size) else tr("Downloading"))
        .setContentText(if (!downloads.online.value) tr("Waits for the network") else if (part == null) null else "${(part * 100).toInt()}%, ${size(all.values.sumOf { it.speed })}/s")
        .setProgress(1000, ((part ?: 0f) * 1000).toInt(), part == null)
        .setContentIntent(open(context))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_pause), tr("Pause"), pause).build())
        .build()
    }

    private fun channel(context: Context) = context.getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel(CHANNEL, tr("Downloads"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })

    private fun open(context: Context) =
      PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java).putExtra(MainActivity.LINKS, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** One is finished. */
    fun tell(context: Context, one: Download) {
      channel(context)
      context.getSystemService(NotificationManager::class.java).notify(
        one.id.hashCode(),
        Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_download).setContentTitle(one.name).setContentText(tr("Saved on your phone")).setContentIntent(open(context)).setAutoCancel(true).build(),
      )
    }

    fun start(context: Context) {
      runCatching { context.startForegroundService(Intent(context, Loading::class.java)) }.onFailure { Log.w("Mira", "downloads can't go on by themselves", it) }
    }
  }
}
