package com.mira.player.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.mira.player.App
import com.mira.player.data.Poster
import com.mira.player.data.Video
import com.mira.player.tr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val pictures = LruCache<String, Bitmap>(24)

/** The poster, or a frame of the video in the same shape. */
@Composable
fun PosterPicture(poster: Poster?, video: Video, modifier: Modifier = Modifier) {
  val file: File? = App.app.posters.fileOf(poster)
  val key = file?.let { "${it.name} ${poster?.at}" }
  val picture by produceState(key?.let(pictures::get), key) {
    value = if (file == null || key == null) null else pictures.get(key) ?: withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }?.also { pictures.put(key, it) }
  }
  Box(modifier.aspectRatio(2f / 3f).clip(Radius.art).background(colours.high)) {
    val shown = picture
    if (shown != null) Image(shown.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) else if (file == null) Thumb(video, Modifier.matchParentSize())
  }
}

/** Upright, as on a shelf. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(poster: Poster?, video: Video, title: String, detail: String, modifier: Modifier = Modifier.width(Size.poster), onHold: (() -> Unit)? = null, onOpen: () -> Unit) {
  Column(modifier.combinedClickable(onLongClickLabel = tr("Options").takeIf { onHold != null }, onLongClick = onHold, onClick = onOpen)) {
    PosterPicture(poster, video, Modifier.fillMaxWidth())
    Text(title, Modifier.padding(top = Space.s), style = Type.label.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

private fun open(context: Context, page: String) {
  if (page.startsWith("https://")) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) }
}

/** What it is about, and who wrote that. */
@Composable
fun AboutIt(poster: Poster, onWrong: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  var whole by remember { mutableStateOf(false) }
  Column(modifier.animateContentSize()) {
    if (poster.about.isNotEmpty()) Text(poster.about, style = Type.label.strong)
    Text(
      poster.text, Modifier.clickable { whole = !whole }.padding(vertical = Space.xs),
      style = Type.label, maxLines = if (whole) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
      Small(tr("From {0}", poster.from)) { open(context, poster.page) }
      Small(tr("Wrong poster?"), onWrong)
    }
  }
}

@Composable
private fun Small(text: String, onClick: () -> Unit) {
  Box(Modifier.heightIn(min = Size.touch).clip(Radius.control).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
    Text(text, style = Type.caption, color = colours.muted)
  }
}

/** At the top of a show's page. */
@Composable
fun ShowHeader(poster: Poster, video: Video, onWrong: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
    PosterPicture(poster, video, Modifier.width(Size.poster))
    AboutIt(poster, onWrong, Modifier.weight(1f))
  }
}
