package com.mira.player

import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.util.Log
import com.mira.player.data.Video
import com.mira.player.player.PlayerActivity

/** An engine that hangs can't be stopped, see player/Pulse.kt. Only the end of the whole app sets the phone free, and it begins anew at once. */
object Anew {
  /** With the [video] one wanted to see, or with the first page. */
  fun begin(app: App, video: Video?) {
    Log.w("Mira", "begins anew${video?.let { " with ${it.named}" }.orEmpty()}")
    val pages = Intent.makeRestartActivityTask(ComponentName(app, MainActivity::class.java))
    val player = video?.let { Intent(Intent.ACTION_VIEW, it.uri, app, PlayerActivity::class.java).putExtra(PlayerActivity.ANEW, true) }
    runCatching { app.startActivities(listOfNotNull(pages, player).toTypedArray()) }.onFailure { Log.w("Mira", "it can't be opened again", it) }
    end()
  }

  /** Where nobody looks. Android keeps what was on the screen, and everything else is written down already. */
  fun end() = Process.killProcess(Process.myPid())
}
