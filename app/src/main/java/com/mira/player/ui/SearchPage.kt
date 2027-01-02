package com.mira.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.mira.player.App
import com.mira.player.data.Library
import com.mira.player.data.Links
import com.mira.player.data.Sayings
import com.mira.player.data.Seen
import com.mira.player.data.Video
import com.mira.player.listed
import com.mira.player.tr
import com.mira.player.trn
import kotlinx.coroutines.delay

/** The text with everything that was [asked] for in it in the colour of the app. */
internal fun found(text: String, asked: String, ink: Color): AnnotatedString = buildAnnotatedString {
  append(text)
  val low = text.lowercase()
  // Lower letters can be more or fewer than the capitals they stand for. Then nothing would fit any more
  if (low.length != text.length) return@buildAnnotatedString
  val strong = SpanStyle(ink, fontWeight = Type.body.strong.fontWeight)
  for (word in asked.lowercase().split(' ').filter { it.isNotBlank() }) {
    var at = low.indexOf(word)
    while (at >= 0) {
      addStyle(strong, at, at + word.length)
      at = low.indexOf(word, at + word.length)
    }
  }
}

/** Looks through the names of all videos, and through what is said in them. Opens with the keyboard, and with what one has watched last. */
@Composable
internal fun SearchPage(shelves: Shelves?, seen: Map<String, Seen>, shut: Boolean, onBack: () -> Unit, onLink: (String) -> Unit, go: Go) {
  var asked by rememberSaveable { mutableStateOf("") }
  val first = remember { FocusRequester() }
  LaunchedEffect(Unit) { if (asked.isEmpty()) runCatching { first.requestFocus() } }
  val main = shelves?.main?.all.orEmpty()
  val mine = shelves?.personal?.all.orEmpty()
  val address = remember(asked) { Links.find(asked) }
  val found = remember(main, mine, shut, address, asked) { if (address != null) emptyList() else Library.search(if (shut) main else main + mine, asked) }
  val more = remember(mine, shut, address, asked) { if (address != null || !shut) 0 else Library.search(mine, asked).size }
  val sayings = remember { Sayings(App.app) }
  val said by produceState(emptyList<Sayings.Hit>(), main, asked) {
    // Not for every letter one types
    delay(250)
    value = if (address != null) emptyList() else sayings.search(main, asked.trim())
  }
  val last = remember(main, seen) { main.filter { (seen[it.key]?.at ?: 0) > 0 }.sortedByDescending { seen.getValue(it.key).at }.take(8) }
  val empty = asked.isBlank()
  val under = rememberUnder()
  val density = LocalDensity.current
  val keys = WindowInsets.ime
  val phone = keys.union(WindowInsets.navigationBars)
  val ground = colours.background

  Box(Modifier.fillMaxSize()) {
    // Read where it is used, and not here: while the keyboard comes, the page only has to be laid out anew
    CompositionLocalProvider(LocalAround provides remember(phone, density) { Around { with(density) { phone.getBottom(this) + (Size.square + Space.xl).roundToPx() } } }) {
      Box(Modifier.fillMaxSize().under(under).lit().leavesUnderTheClock()) {
        Rows(rememberLazyGridState()) {
          if (empty) {
            if (last.isNotEmpty()) whole("last") { Heading(tr("Watched last")) }
            items(last, { it.address }, contentType = { "row" }) { video -> HitRow(video, AnnotatedString(video.title), detailOf(video, seen), false) { go.play(video, shelves?.queueOf(video) ?: listOf(video)) } }
          } else if (address != null) {
            // An address instead of a name
            whole("link") { Grouped(Modifier.padding(top = Space.m)) {
              Goes(tr("Play this link"), address, Glyphs.Play) { onLink(address) }
              Goes(tr("Download"), icon = Glyphs.Download) { App.app.wanted.value = address }
            } }
          } else {
            if (found.isNotEmpty()) whole("names") { Heading(tr("Videos")) }
            items(found, { it.address }, contentType = { "row" }) { video -> HitRow(video, found(video.title, asked, colours.word), detailOf(video, seen), false, { go.hold(video) }) { go.play(video, shelves?.queueOf(video) ?: listOf(video)) } }
            if (said.isNotEmpty()) whole("said") { Heading(tr("Said in a video")) }
            items(said, { "${it.video.address} ${it.line.startMs}" }, contentType = { "row" }) { hit ->
              HitRow(hit.video, found(hit.line.text.replace('\n', ' '), asked, colours.word), tr("{0}, at {1}", hit.video.title, clock(hit.line.startMs)), true) { go.at(hit.video, hit.line.startMs) }
            }
            // Only how many. What they are called stays behind the lock
            if (more > 0) whole("elsewhere") { OnItsCard(Modifier.padding(top = Space.m)) { Goes(trn(more, "1 more under “Personal”", "{0} more under “Personal”"), icon = Glyphs.Personal) { go.tab(Tab.PERSONAL) } } }
            if (found.isEmpty() && said.isEmpty() && more == 0) whole("nothing") { Instead(Glyphs.Search, tr("Nothing found for “{0}”.", asked.trim()), detail = tr("Mira looks for names, folders and what is said in your videos.")) }
          }
        }
      }
    }
    // The list goes out behind the field, and doesn't look out below it
    Spacer(
      Modifier.fillMaxSize().drawBehind {
        val foot = size.height - keys.getBottom(this)
        val high = phone.getBottom(this) - keys.getBottom(this) + (Size.square + Space.m + Space.xxl).toPx()
        drawRect(Fade.rises(ground, foot - high, foot), Offset(0f, foot - high), size.copy(height = high))
      },
    )
    AskField(asked, under, first, Modifier.align(Alignment.BottomCenter), onBack) { asked = it }
  }
}

@Composable
private fun detailOf(video: Video, seen: Map<String, Seen>): String {
  val known = seen[video.key]
  return if (known?.begun == true) left(known.durationMs - known.positionMs) else listOf(if (video.durationMs > 0) brief(video.durationMs) else "", video.folder).filter { it.isNotEmpty() }.listed()
}

/** [quote] is for what somebody says: that has two lines, and is smaller. */
@Composable
private fun HitRow(video: Video, text: AnnotatedString, detail: String, quote: Boolean, onHold: (() -> Unit)? = null, onOpen: () -> Unit) = Row(
  Modifier.fillMaxWidth().inRow(holdLabel = tr("Options").takeIf { onHold != null }, onHold = onHold, onClick = onOpen).padding(horizontal = Space.l, vertical = Space.xs * 1.5f),
  verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.l),
) {
  Still(video, Modifier.width(Size.thumbSmall).aspectRatio(16f / 9f), corner = Corner.small)
  Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
    Text(text, style = if (quote) Type.label else Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(detail, style = Type.caption, color = colours.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** Of glass, right above the keyboard, where the thumb is. */
@Composable
private fun AskField(text: String, under: Under, first: FocusRequester, modifier: Modifier, onBack: () -> Unit, onChange: (String) -> Unit) {
  val palette = colours
  val keyboard = LocalSoftwareKeyboardController.current
  Row(
    modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))).padding(horizontal = Space.l).padding(bottom = Space.m)
      .widthIn(max = Size.dockWide).fillMaxWidth().height(Size.square).lifted(Radius.play).glass(under, palette, Corner.sheet).clip(Radius.play).padding(start = Space.l + Space.xs, end = Space.xs),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
  ) {
    Icon(Glyphs.Search, null)
    Box(Modifier.weight(1f)) {
      if (text.isEmpty()) Text(tr("Search your videos"), Modifier.padding(start = Size.caret), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
      BasicTextField(
        text, onChange, Modifier.fillMaxWidth().focusRequester(first).semantics { contentDescription = tr("Search your videos") }, singleLine = true, textStyle = Type.body.copy(color = palette.text), cursorBrush = SolidColor(palette.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keyboard?.hide() },
      )
    }
    // Empties the field first, and goes back then
    Tap(Glyphs.Close, if (text.isEmpty()) tr("Close the search") else tr("Clear")) { if (text.isEmpty()) onBack() else onChange("") }
  }
}
