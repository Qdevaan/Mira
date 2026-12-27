package com.mira.player.player

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mira.player.data.Line
import java.text.BreakIterator

/** The pieces of a line. Those that are words can be looked up. */
fun wordsOf(text: String): List<Pair<String, Boolean>> {
  val plain = text.replace('\n', ' ')
  val cut = BreakIterator.getWordInstance().apply { setText(plain) }
  val pieces = ArrayList<Pair<String, Boolean>>()
  var from = cut.first()
  var to = cut.next()
  while (to != BreakIterator.DONE) {
    val piece = plain.substring(from, to)
    if (piece.isNotBlank()) {
      val isWord = piece.any { it.isLetterOrDigit() }
      // A comma belongs to the word before it
      val before = pieces.lastOrNull()
      if (!isWord && before != null && from > 0 && !plain[from - 1].isWhitespace()) {
        pieces[pieces.size - 1] = before.first + piece to before.second
      } else {
        pieces += piece to isWord
      }
    }
    from = to
    to = cut.next()
  }
  return pieces
}

/** Asks whatever the phone has for it: a translator, a dictionary, or else the web. */
fun lookUp(context: Context, word: String) {
  val clean = word.trim { !it.isLetterOrDigit() }
  val ways = listOfNotNull(
    if (Build.VERSION.SDK_INT >= 29) Intent(Intent.ACTION_TRANSLATE).putExtra(Intent.EXTRA_TEXT, clean) else null,
    if (Build.VERSION.SDK_INT >= 29) Intent(Intent.ACTION_DEFINE).putExtra(Intent.EXTRA_TEXT, clean) else null,
    Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, clean).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true),
    Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, "$clean meaning"),
  )
  for (way in ways) {
    try {
      context.startActivity(way)
      return
    } catch (_: ActivityNotFoundException) {
      // The next one, then
    } catch (_: SecurityException) {
      // Some apps offer it and then don't let anyone in
    }
  }
}

/** The line that was just said, large, with every word to tap. Shown while the video stands still. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineCard(line: Line, player: Player, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val loop by player.loop.collectAsState()
  Column(
    modifier.widthIn(max = 640.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1C1A1C).copy(alpha = 0.92f)).padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterHorizontally)) {
      wordsOf(line.text).forEach { (piece, isWord) ->
        Text(
          piece,
          Modifier.clip(RoundedCornerShape(10.dp)).then(if (isWord) Modifier.clickable(role = Role.Button) { lookUp(context, piece) } else Modifier)
            .padding(horizontal = 5.dp, vertical = 6.dp),
          color = Color.White, style = MaterialTheme.typography.titleLarge,
        )
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
      IconButton({ player.line(-1) }) { Icon(Icons.Rounded.SkipPrevious, "The line before", tint = Color.White) }
      IconButton({ player.repeatLine() }) {
        Icon(Icons.Rounded.Repeat, "Repeat this line", tint = if (loop.toMs != null) MaterialTheme.colorScheme.primary else Color.White)
      }
      IconButton({ player.line(1) }) { Icon(Icons.Rounded.SkipNext, "The next line", tint = Color.White) }
    }
  }
}
