package com.mira.player.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size as Area
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.mira.player.R
import com.mira.player.tr


/** The first thing one sees. It asks for the one thing the app needs, and says what it is for. [front] is whether one sees it right now. */
@Composable
internal fun Hello(allowed: Allowed, front: Boolean, onAllow: () -> Unit, onLink: () -> Unit) = Night {
  // The clock stands on the picture
  LaunchedEffect(front) { Film.covered.value = front }
  DisposableEffect(Unit) { onDispose { Film.covered.value = false } }
  Box(Modifier.fillMaxSize().background(colours.background)) {
    Image(
      painterResource(R.drawable.hello), null,
      Modifier.fillMaxWidth().fillMaxHeight(0.76f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Fade.clock, size = Area(size.width, size.height * 0.14f))
        drawRect(Fade.melts, blendMode = BlendMode.DstIn)
      },
      contentScale = ContentScale.Crop,
    )
    Column(
      Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).widthIn(max = Size.reading).fillMaxWidth().padding(horizontal = Space.l).padding(bottom = Space.s),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      val no = allowed == Allowed.REFUSED
      Text(if (no) tr("Mira isn't allowed to see your videos.") else tr("Let Mira see your videos"), Modifier.semantics { heading() }, style = Type.display.atMost(1.3f).even, textAlign = TextAlign.Center)
      Text(
        if (no) tr("Android no longer asks. In the settings, open “Permissions” and allow “Photos and videos”.") else tr("They never leave this phone."), Modifier.padding(top = Space.s, bottom = Space.xl, start = Space.l, end = Space.l),
        color = colours.muted, style = Type.body.even, textAlign = TextAlign.Center,
      )
      Solid(if (no) tr("Open settings") else tr("Allow"), Modifier.fillMaxWidth(), high = Size.square, onClick = onAllow)
      // Needs nothing of that
      Quiet(tr("Play or download a link"), Modifier.padding(top = Space.xs), onClick = onLink)
    }
  }
}
