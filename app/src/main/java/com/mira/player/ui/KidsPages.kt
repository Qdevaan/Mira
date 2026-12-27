package com.mira.player.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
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
  Rows {
    whole("title") { PageTitle(tr("Kids mode"), onBack) }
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
      Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { now -> change { it.copy(folders = if (now) it.folders + key else it.folders - key) } }
          .heightIn(min = Size.touch).padding(horizontal = Space.l, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
      ) {
        Thumb(folder.videos.first(), Modifier.width(Size.thumbSmall).aspectRatio(16f / 10f).clip(Radius.small))
        Column(Modifier.weight(1f)) {
          Text(folder.name, style = Type.body.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(videos(folder.videos.size), style = Type.caption, color = colours.muted)
        }
        Box(Modifier.size(Size.icon).clip(Radius.play).background(if (on) colours.accent else colours.high), contentAlignment = Alignment.Center) {
          if (on) Icon(Glyphs.Check, null, Modifier.size(Size.iconSmall), tint = colours.onAccent)
        }
      }
    }
    whole("start") {
      Column {
        Solid(tr("Start kids mode"), Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), enabled = chosen.isNotEmpty(), plays = true) {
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
  Column(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
      GridCells.Adaptive(Size.card - Space.xxl), Modifier.fillMaxSize(), contentPadding = spacing(), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(Space.l),
    ) {
      whole("title") {
        Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = Space.m, top = Space.m), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(tr("Videos"), style = Type.display)
            rest?.let { Text(left(it), style = Type.label, color = colours.muted) }
          }
          Round(Glyphs.Lock, tr("End kids mode"), ground = colours.raised) { if (unlock != null) unlock() else change { it.copy(on = false) } }
        }
      }
      when {
        rest == 0L -> whole("over") { Middle { Instead(Glyphs.Sleep, tr("That's it for today."), detail = tr("Tomorrow there is more.")) } }
        videos == null -> whole("bones") { RowBones(4) }
        videos.isEmpty() -> whole("none") { Middle { Instead(Glyphs.Folder, tr("This is empty now.")) } }
        else -> items(videos, { it.address }) { video ->
          VideoCard(video, seen[video.key], Modifier.fillMaxWidth().padding(horizontal = Space.s)) {
            App.app.player.play(video, videos)
            context.startActivity(Intent(context, PlayerActivity::class.java))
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
