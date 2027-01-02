package com.mira.player.loading

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import com.mira.player.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * For downloads that wait: for a network, for Wi-Fi, or for a time of day. Nothing of Mira runs meanwhile. Android itself knows what they wait for,
 * and starts this once it is there.
 */
class Later : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var going: Job? = null

  override fun onStartJob(of: JobParameters): Boolean {
    val downloads = App.app.downloads
    if (Build.VERSION.SDK_INT >= 34 && of.isUserInitiatedJob) setNotification(of, Loading.ID, Loading.notification(this, downloads.now.value), JOB_END_NOTIFICATION_POLICY_REMOVE)
    downloads.start()
    going = scope.launch {
      // Until the last of them is there. It may also be that one removed them in the meantime
      if (withTimeoutOrNull(BEGIN_MS) { downloads.busy.first { it } } != null) downloads.busy.first { !it }
      jobFinished(of, false)
    }
    return true
  }

  /** The network is gone again, or Android needs the phone for something else. What is there of them stays. */
  override fun onStopJob(of: JobParameters): Boolean {
    going?.cancel()
    return true
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val ID = 1
    private const val BEGIN_MS = 20_000L
    private const val BACK_OFF_MS = 10_000L

    /** What to wait for, and how long at least. Null if nothing waits. */
    internal data class Plan(val wifi: Boolean, val ms: Long)

    internal fun planOf(all: List<Download>, now: Long, anywhere: Boolean): Plan? {
      val waiting = all.filter { it.stage == Stage.WAITING }
      val next = waiting.minOfOrNull { it.due } ?: return null
      val first = waiting.filter { it.due <= maxOf(next, now) }
      return Plan(!anywhere && first.none { it.anywhere }, (next - now).coerceAtLeast(0))
    }

    fun plan(context: Context, downloads: Downloads) {
      val jobs = context.getSystemService(JobScheduler::class.java) ?: return
      val plan = planOf(downloads.all.value, System.currentTimeMillis(), App.app.settings.now.loadAnywhere)
      if (plan == null) return jobs.cancel(ID)
      fun job(asked: Boolean) = JobInfo.Builder(ID, ComponentName(context, Later::class.java))
        .setRequiredNetworkType(if (plan.wifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
        .setMinimumLatency(plan.ms)
        .setBackoffCriteria(BACK_OFF_MS, JobInfo.BACKOFF_POLICY_LINEAR)
        .setPersisted(true)
        .apply { if (Build.VERSION.SDK_INT >= 34 && asked) setUserInitiated(true) }
        .build()
      // Those that one asked for oneself may take as long as they need. Android only takes them while one looks at the app
      runCatching { if (jobs.schedule(job(Build.VERSION.SDK_INT >= 34)) != JobScheduler.RESULT_SUCCESS) jobs.schedule(job(false)) }
        .recoverCatching { jobs.schedule(job(false)) }
        .onFailure { Log.w("Mira", "what waits can't be started by Android", it) }
    }
  }
}
