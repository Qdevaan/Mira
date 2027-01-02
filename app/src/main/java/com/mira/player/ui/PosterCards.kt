package com.mira.player.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.mira.player.App
import com.mira.player.data.Poster
import com.mira.player.data.Video
import com.mira.player.tr
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val pictures = LruCache<String, Bitmap>(40)

private const val SHAPE = 2f / 3f

/** The hand in which a name is written is always the same for the same film. */
internal fun handOf(title: String): Hand = Hand.entries[abs(title.fold(7) { all, one -> all * 31 + one.code }) % Hand.entries.size]

/** A name on a poster that is [width] wide: on three lines at most, as large as it can be, and no word broken in two. */
internal fun nameOn(title: String, hand: Hand, width: Dp, measurer: TextMeasurer, density: Density): TextLayoutResult {
  val words = if (hand.capitals) title.uppercase() else title
  val room = with(density) { (width * 0.86f).toPx() }.roundToInt().coerceAtLeast(1)
  val longest = words.split(' ').maxBy { it.length }
  var last: TextLayoutResult? = null
  for (part in listOf(1f, 0.88f, 0.77f, 0.67f, 0.58f, 0.5f)) {
    val style = hand.style(width, density.fontScale, part)
    val now = measurer.measure(words, style, TextOverflow.Ellipsis, maxLines = 3, constraints = Constraints(minWidth = room, maxWidth = room))
    last = now
    if (!now.hasVisualOverflow && measurer.measure(longest, style, maxLines = 1, softWrap = false).size.width <= room) return now
  }
  return last!!
}

/** The poster that came from the internet, or one that Mira makes itself: a good frame of the film, with its name on it. */
@Composable
fun PosterPicture(poster: Poster?, video: Video, title: String, modifier: Modifier = Modifier, part: Float = 0f) {
  val file = App.app.posters.fileOf(poster)
  if (file == null) return MadePoster(video, title, modifier, part)
  val key = "${file.name} ${poster?.at}"
  val picture by produceState(pictures.get(key), key) {
    value = pictures.get(key) ?: withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { if (Build.VERSION.SDK_INT >= 28) inPreferredConfig = Bitmap.Config.HARDWARE }) }?.also { pictures.put(key, it) }
  }
  val palette = colours
  Box(modifier.aspectRatio(SHAPE).clip(Radius.art).drawWithContent {
    drawRect(palette.high)
    drawContent()
    far(part)
  }) { picture?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) } }
}

@Composable
private fun MadePoster(video: Video, title: String, modifier: Modifier, part: Float) = BoxWithConstraints(modifier.aspectRatio(SHAPE)) {
  val measurer = LocalLetters.current ?: rememberLetters()
  val density = LocalDensity.current
  val hand = remember(title) { handOf(title) }
  val name = remember(title, maxWidth, density) { nameOn(title, hand, maxWidth, measurer, density) }
  Box(Modifier.fillMaxSize().drawWithContent {
    drawContent()
    drawRoundRect(if (hand.high) Fade.high else Fade.low, cornerRadius = CornerRadius(Corner.art.toPx()))
    val edge = size.width * 0.1f
    val free = if (part > 0f) Space.m.toPx() else 0f
    translate((size.width - name.size.width) / 2, if (hand.high) edge else size.height - edge - free - name.size.height) { drawText(name) }
    far(part)
  }) { Still(video, Modifier.fillMaxSize(), cut = Cut.POSTER) }
}

private fun DrawScope.far(part: Float) {
  if (part <= 0f) return
  val side = size.width * 0.1f
  val line = Size.progress.toPx()
  val top = size.height - side * 0.9f - line / 2
  val round = CornerRadius(line / 2)
  drawRoundRect(Over.rest, Offset(side, top), Area(size.width - side * 2, line), round)
  drawRoundRect(Over.text, Offset(side, top), Area(((size.width - side * 2) * part.coerceIn(0f, 1f)).coerceAtLeast(line), line), round)
}

/** Upright, as on a shelf. Its name stands on it, so there is nothing below it but what it can't say itself. */
@Composable
fun PosterCard(poster: Poster?, video: Video, title: String, modifier: Modifier = Modifier, detail: String = "", part: Float = 0f, onHold: (() -> Unit)? = null, onOpen: () -> Unit) {
  Column(modifier.gives(holdLabel = tr("Options").takeIf { onHold != null }, onHold = onHold, onClick = onOpen).semantics(mergeDescendants = true) { contentDescription = title }) {
    PosterPicture(poster, video, title, Modifier.fillMaxWidth(), part)
    if (detail.isNotEmpty()) Text(detail, Modifier.padding(top = Space.s), style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
  Column(modifier.animateContentSize(Motion.settle())) {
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
  Box(Modifier.heightIn(min = Size.touch).clip(Radius.small).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
    Text(text, style = Type.caption, color = colours.muted)
  }
}

/** On a show's page: its poster, and what it is about. */
@Composable
fun ShowHeader(poster: Poster, video: Video, title: String, onWrong: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
    PosterPicture(poster, video, title, Modifier.width(Size.poster))
    AboutIt(poster, onWrong, Modifier.weight(1f))
  }
}
