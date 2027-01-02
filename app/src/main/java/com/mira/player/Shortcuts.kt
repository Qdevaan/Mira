package com.mira.player

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.util.Log
import com.mira.player.data.Places
import com.mira.player.data.Spot
import com.mira.player.data.Video
import com.mira.player.player.PlayerActivity
import com.mira.player.ui.Thumbs

/** What comes up when one holds Mira's sign on the home screen: the film one is in the middle of, and two ways that are long otherwise. */
object Shortcuts {
  private const val SIDE = 108

  /** Not on the main thread. */
  suspend fun update(app: App) {
    val manager = app.getSystemService(ShortcutManager::class.java) ?: return
    val last = last(app)
    runCatching {
      manager.dynamicShortcuts = listOfNotNull(
        last?.let { video ->
          ShortcutInfo.Builder(app, "resume").setShortLabel(video.title).setLongLabel(tr("Resume {0}", video.title)).setRank(0)
            .setIcon(Icon.createWithAdaptiveBitmap(drawn(app, R.drawable.ic_play, Thumbs.soft(app, video))))
            .setIntent(Intent(Intent.ACTION_VIEW, video.uri, app, PlayerActivity::class.java)).build()
        },
        way(app, "search", tr("Search"), R.drawable.ic_search, MainActivity.SEARCH, 1),
        way(app, "link", tr("Download a link"), R.drawable.ic_download, MainActivity.LINKS, 2),
      )
    }.onFailure { Log.w("Mira", "no shortcuts", it) }
  }

  /** What one is in the middle of. Never a personal or private video, and nothing at all where others aren't supposed to look. */
  internal fun last(app: App): Video? {
    val settings = app.settings.now
    if (settings.lock || settings.kids.on) return null
    val seen = app.seen.now
    return app.library.videos.value.orEmpty().filter { seen[it.key]?.begun == true && Places.of(it, settings.places) == Spot.MAIN }.maxByOrNull { seen.getValue(it.key).at }
  }

  private fun way(app: App, id: String, name: String, icon: Int, where: String, rank: Int) = ShortcutInfo.Builder(app, id).setShortLabel(name).setLongLabel(name).setRank(rank)
    .setIcon(Icon.createWithAdaptiveBitmap(drawn(app, icon, null)))
    .setIntent(Intent(Intent.ACTION_MAIN, null, app, MainActivity::class.java).putExtra(where, true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)).build()

  /** White on black, as Mira's own sign, or on the [picture] of a film. */
  private fun drawn(app: App, icon: Int, picture: Bitmap?): Bitmap {
    val side = (SIDE * app.resources.displayMetrics.density).toInt()
    val made = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(made)
    canvas.drawColor(Color.BLACK)
    if (picture != null) {
      val cut = minOf(picture.width, picture.height)
      val from = Rect((picture.width - cut) / 2, (picture.height - cut) / 2, (picture.width + cut) / 2, (picture.height + cut) / 2)
      canvas.drawBitmap(picture, from, Rect(0, 0, side, side), Paint(Paint.FILTER_BITMAP_FLAG))
      canvas.drawColor(Color.argb(90, 0, 0, 0))
    }
    app.getDrawable(icon)?.mutate()?.run {
      setTint(Color.WHITE)
      val edge = side * 37 / 100
      setBounds(edge, edge, side - edge, side - edge)
      draw(canvas)
    }
    return made
  }
}
