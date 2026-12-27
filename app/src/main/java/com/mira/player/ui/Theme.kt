package com.mira.player.ui

import androidx.compose.foundation.LocalIndication
import com.mira.player.Tongue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.mira.player.App
import com.mira.player.data.Look

internal val LocalPalette = staticCompositionLocalOf { paletteOf(Look.DARK, com.mira.player.data.Tint.PLAIN, true) }

/** The colours of the screen one is on. */
val colours: Palette
  @Composable @ReadOnlyComposable
  get() = LocalPalette.current

/** The colour Android takes from the wallpaper, for dark and for light. */
fun phoneTint(context: Context): Pair<Color, Color>? = if (Build.VERSION.SDK_INT < 31) null else
  Color(context.getColor(android.R.color.system_accent1_200)) to Color(context.getColor(android.R.color.system_accent1_700))

@Composable
fun rememberPalette(video: Boolean = false): Palette {
  val settings by App.app.settings.flow.collectAsState()
  val context = LocalContext.current
  val phoneIsDark = isSystemInDarkTheme()
  // Over a video everything is dark, whatever the rest is
  val look = if (video && settings.look != Look.BLACK) Look.DARK else settings.look
  return remember(look, settings.tint, phoneIsDark) { paletteOf(look, settings.tint, phoneIsDark, phoneTint(context)) }
}

/** What Android's own parts look like, such as menus, is told to them here once. */
@Composable
fun MiraTheme(palette: Palette, content: @Composable () -> Unit) {
  val of = if (palette.dark) darkColorScheme() else lightColorScheme()
  val scheme = remember(palette) {
    of.copy(
      primary = palette.accent, onPrimary = palette.onAccent, primaryContainer = palette.high, onPrimaryContainer = palette.text,
      secondary = palette.text, onSecondary = palette.background, secondaryContainer = palette.high, onSecondaryContainer = palette.text,
      background = palette.background, onBackground = palette.text, surface = palette.background, onSurface = palette.text,
      surfaceVariant = palette.high, onSurfaceVariant = palette.muted, surfaceTint = palette.raised,
      surfaceContainerLowest = palette.background, surfaceContainerLow = palette.raised, surfaceContainer = palette.raised,
      surfaceContainerHigh = palette.raised, surfaceContainerHighest = palette.high,
      outline = palette.muted, outlineVariant = palette.high, error = palette.error,
    )
  }
  MaterialTheme(scheme, shapes = SHAPES, typography = TYPE) {
    CompositionLocalProvider(LocalLayoutDirection provides reading(), LocalPalette provides palette, LocalIndication provides Touched, LocalContentColor provides palette.text, LocalTextStyle provides Type.body, content = content)
  }
}

/** Where a line begins in the language of the app. */
fun reading(): LayoutDirection = if (Tongue.fromRight) LayoutDirection.Rtl else LayoutDirection.Ltr

private val SHAPES = Shapes(extraSmall = Radius.control, small = Radius.control, medium = Radius.control, large = Radius.control, extraLarge = Radius.control)

private val TYPE = Typography(
  displayLarge = Type.display, displayMedium = Type.display, displaySmall = Type.display,
  headlineLarge = Type.display, headlineMedium = Type.display, headlineSmall = Type.title,
  titleLarge = Type.title, titleMedium = Type.body.strong, titleSmall = Type.label.strong,
  bodyLarge = Type.body, bodyMedium = Type.label, bodySmall = Type.caption,
  labelLarge = Type.label.strong, labelMedium = Type.caption, labelSmall = Type.caption,
)
