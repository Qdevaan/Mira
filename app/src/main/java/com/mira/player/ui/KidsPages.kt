package com.mira.player.ui

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.data.Folder
import com.mira.player.data.Kids
import com.mira.player.data.Library
import com.mira.player.data.Places
import com.mira.player.data.SortBy
import com.mira.player.player.PlayerActivity
import com.mira.player.tr

private fun change(how: (Kids) -> Kids) = App.app.settings.change { it.copy(kids = how(it.kids)) }

/** What children may watch, and how long. */
@Composable
internal fun KidsSetup(folders: List<Folder>, onBack: () -> Unit) {
  val context = LocalContext.current
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val kids = settings.kids
  val chosen = folders.filter { Places.keyOf(it.videos.first()) in kids.folders }
  Rows(title = tr("Kids mode"), onBack = onBack) {
    whole("how") { Note(tr("Hand over the phone without a worry: only the folders you choose, no settings, and an end after the time you set. Only your fingerprint or PIN ends it.")) }
    whole("time") {
      Column {
        Heading(tr("Time a day"))
        OneOf(listOf(30 to tr("{0} min", 30), 60 to tr("{0} h", 1), 120 to tr("{0} h", 2), 0 to tr("No limit")), kids.minutes) { minutes -> change { it.copy(minutes = minutes) } }
      }
    }
    whole("which") { Section(tr("Folders for children"), chosen.size) }
    if (folders.isEmpty()) whole("none") { Middle { Instead(Glyphs.Folder, tr("There are no videos on this phone yet.")) } }
    items(folders, { it.id }) { folder ->
      val key = Places.keyOf(folder.videos.first())
      val on = key in kids.folders
      PickRow(folder.videos.first(), folder.name, videos(folder.videos.size), on) { now -> change { it.copy(folders = if (now) it.folders + key else it.folders - key) } }
    }
    whole("start") {
      Column {
        Solid(if (chosen.isEmpty()) tr("Choose a folder first") else tr("Start kids mode"), Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(top = Space.l, bottom = Space.s), enabled = chosen.isNotEmpty(), high = Size.square) {
          // Otherwise nobody could end it, or everybody
          if (mayLock(context)) change { it.copy(on = true) }
        }
        Note(tr("Android then offers to pin Mira. That keeps other apps closed, too."))
      }
    }
  }
}

/** All there is while children watch. */
@Composable
internal fun KidsHome() {
  val context = LocalContext.current
  val activity = LocalActivity.current
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val all by App.app.library.videos.collectAsStateWithLifecycle()
  val seen by App.app.seen.flow.collectAsStateWithLifecycle()
  val rest by App.app.watchedOver.leftMs.collectAsStateWithLifecycle()
  val videos = remember(all, settings.kids.folders) { all?.filter(settings.kids::may)?.let { Library.sorted(it, SortBy.NAME) } }
  val unlock = rememberUnlock(tr("Kids mode")) {
    activity?.let { runCatching(it::stopLockTask) }
    change { it.copy(on = false) }
  }
  LaunchedEffect(Unit) { activity?.pin() }
  // There is nowhere to go back to
  BackHandler { }
  val state = rememberLazyGridState()
  val shownAt = remember { longArrayOf(0) }
  Titled(tr("Videos"), { state.gone(it) }, { Round(Glyphs.Lock, tr("End kids mode")) { if (unlock != null) unlock() else change { it.copy(on = false) } } }) {
    BoxWithConstraints {
      Pictures(state, columnsOf(maxWidth - Space.xxl, Size.card, least = 1)) {
        rest?.let { ms -> across("rest") { Text(left(ms), Modifier.padding(horizontal = Space.l).padding(bottom = Space.l), style = Type.label, color = colours.muted) } }
        when {
          rest == 0L -> whole("over") { Middle { Instead(Glyphs.Sleep, tr("That's it for today."), detail = tr("Tomorrow there is more.")) } }
          videos == null -> whole("bones") { RowBones(4) }
          videos.isEmpty() -> whole("none") { Middle { Instead(Glyphs.Folder, tr("This is empty now.")) } }
          else -> items(videos, { it.address }) { video ->
            VideoCard(video, seen[video.key], Modifier.fillMaxWidth().padding(bottom = Space.xl)) {
              // Children tap more than once
              val now = SystemClock.uptimeMillis()
              if (now - shownAt[0] >= Motion.SLOW) {
                shownAt[0] = now
                App.app.player.play(video, videos)
                context.startActivity(Intent(context, PlayerActivity::class.java))
              }
            }
          }
        }
      }
    }
  }
}

/** Android asks whether it may. Whoever says no still has the mode, only without other apps being closed. */
private fun Activity.pin() {
  runCatching { startLockTask() }
}
