package com.mira.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mira.player.App
import com.mira.player.Tongue
import com.mira.player.data.Look
import com.mira.player.data.Tint
import com.mira.player.data.Video
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal val LocalPalette = staticCompositionLocalOf { paletteOf(Look.DARK, Tint.PLAIN, true) }

/** The colours of the screen one is on. */
val colours: Palette
  @Composable @ReadOnlyComposable
  get() = LocalPalette.current

/** The colour Android takes from the wallpaper, for dark and for light. */
fun phoneTint(context: Context): Pair<Color, Color>? = if (Build.VERSION.SDK_INT < 31) null else
  Color(context.getColor(android.R.color.system_accent1_200)) to Color(context.getColor(android.R.color.system_accent1_600))

/**
 * The colours of a page. The accent is that of the [film], unless one has chosen another, and glides to that of the next one. Only what has
 * that colour is drawn anew for it. Over a [video] everything is dark, whatever the rest is.
 */
@Composable
fun rememberPalette(film: Video?, video: Boolean = false): Palette {
  val settings by App.app.settings.flow.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val phoneIsDark = isSystemInDarkTheme()
  val dark = video || isDark(settings.look, phoneIsDark)
  val phone = remember(settings.tint) { if (settings.tint == Tint.PHONE) phoneTint(context) else null }
  val accents = remember(dark) { mutableStateOf(accentOf(settings.tint, dark, phone, film?.let(Film::known) ?: Film.last())) }
  val turn by pictureOf(film)
  LaunchedEffect(dark, settings.tint, film?.key, turn) {
    val tones = if (settings.tint == Tint.FILM && film != null) Film.tonesOf(context, film) ?: Film.last() else Film.last()
    val from = accents.value
    val to = accentOf(settings.tint, dark, phone, tones)
    if (from != to) animate(0f, 1f, animationSpec = tween(Motion.SLOW)) { part, _ -> accents.value = between(from, to, part) }
    // The app begins with them the next time
    if (film != null && !video) App.app.tones.change { listOf(tones.hue, if (tones.vivid) 1f else 0f) }
  }
  return remember(dark) { paletteOf(dark, accents) }
}

/** What Android's own parts look like is told to them here once. */
@Composable
fun MiraTheme(palette: Palette, light: PageLight? = null, content: @Composable () -> Unit) {
  val scheme = remember(palette) {
    (if (palette.dark) darkColorScheme() else lightColorScheme()).copy(
      primary = palette.pill, onPrimary = palette.onPill, primaryContainer = palette.sheet, onPrimaryContainer = palette.text, secondary = palette.text, onSecondary = palette.background,
      background = palette.background, onBackground = palette.text, surface = palette.background, onSurface = palette.text, onSurfaceVariant = palette.muted, surfaceTint = palette.sheet,
      surfaceContainerLow = palette.sheet, surfaceContainer = palette.sheet, surfaceContainerHigh = palette.sheet, outline = palette.muted, outlineVariant = palette.hair, error = palette.error,
    )
  }
  val stretch = LocalOverscrollFactory.current
  MaterialTheme(scheme, shapes = SHAPES, typography = TYPE) {
    CompositionLocalProvider(
      LocalOverscrollFactory provides remember(stretch) { if (stretch is Stretches) stretch else stretch?.let(::Stretches) },
      LocalLayoutDirection provides reading(), LocalPalette provides palette, LocalLight provides (light ?: LocalLight.current), LocalIndication provides Touched, LocalContentColor provides palette.text,
      LocalTextStyle provides Type.body, LocalTextSelectionColors provides TextSelectionColors(palette.text, palette.track), LocalLetters provides rememberLetters(), content = content,
    )
  }
}

/** Dark, whatever the rest of the app is, around a picture that fills the screen. */
@Composable
fun Night(content: @Composable () -> Unit) {
  val palette = remember { paletteOf(Look.DARK, Tint.PLAIN, true) }
  CompositionLocalProvider(LocalPalette provides palette, LocalContentColor provides palette.text, content = content)
}

/** Fades from one set of colours to the next. Only a picture of how it was fades, and only that once is it taken, so that nothing else costs anything. */
@Composable
fun Glides(palette: Palette, content: @Composable (Palette) -> Unit) {
  var shown by remember { mutableStateOf(palette) }
  var before by remember { mutableStateOf<ImageBitmap?>(null) }
  val there = remember { Animatable(0f) }
  val window = LocalActivity.current?.window
  LaunchedEffect(palette) {
    if (palette === shown) return@LaunchedEffect
    val picture = if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) null else window?.let { pictureOf(it) }
    there.snapTo(1f)
    before = picture?.asImageBitmap()
    shown = palette
    if (picture == null) return@LaunchedEffect
    there.animateTo(0f, tween(Motion.SLOW))
    before = null
  }
  Box(Modifier.fillMaxSize()) {
    content(shown)
    before?.let { Image(it, null, Modifier.matchParentSize().graphicsLayer { alpha = there.value }, contentScale = ContentScale.FillBounds) }
  }
}

/** What can be seen in it right now, or null if Android doesn't give it. */
private suspend fun pictureOf(window: Window): Bitmap? {
  val view = window.decorView
  if (view.width <= 0 || view.height <= 0) return null
  return runCatching {
    val into = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    suspendCancellableCoroutine { done -> PixelCopy.request(window, into, { result -> done.resume(into.takeIf { result == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper())) }
  }.getOrNull()
}

/** Where a line begins in the language of the app. */
fun reading(): LayoutDirection = if (Tongue.fromRight) LayoutDirection.Rtl else LayoutDirection.Ltr

private val SHAPES = Shapes(extraSmall = Radius.art, small = Radius.art, medium = Radius.control, large = Radius.control, extraLarge = Radius.control)

private val TYPE = Typography(
  displayLarge = Type.display, displayMedium = Type.display, displaySmall = Type.display,
  headlineLarge = Type.display, headlineMedium = Type.display, headlineSmall = Type.title,
  titleLarge = Type.title, titleMedium = Type.body.strong, titleSmall = Type.label.strong,
  bodyLarge = Type.body, bodyMedium = Type.label, bodySmall = Type.caption,
  labelLarge = Type.label.strong, labelMedium = Type.caption, labelSmall = Type.caption,
)
