package com.mira.player.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Coral = Color(0xFFFF8562)
private val CoralDeep = Color(0xFFB8401C)

private val Dark = darkColorScheme(
  primary = Coral,
  onPrimary = Color(0xFF3B0D00),
  primaryContainer = Color(0xFF5B2412),
  onPrimaryContainer = Color(0xFFFFDBCF),
  secondary = Color(0xFFE7BDB0),
  onSecondary = Color(0xFF442A21),
  secondaryContainer = Color(0xFF2A2422),
  onSecondaryContainer = Color(0xFFF3E4DF),
  background = Color(0xFF0E0D0F),
  onBackground = Color(0xFFEFEBEA),
  surface = Color(0xFF0E0D0F),
  onSurface = Color(0xFFEFEBEA),
  onSurfaceVariant = Color(0xFFABA3A1),
  surfaceVariant = Color(0xFF242123),
  surfaceContainerLowest = Color(0xFF0A090B),
  surfaceContainerLow = Color(0xFF161416),
  surfaceContainer = Color(0xFF1B191B),
  surfaceContainerHigh = Color(0xFF242123),
  surfaceContainerHighest = Color(0xFF2E2A2C),
  outline = Color(0xFF6B6462),
  outlineVariant = Color(0xFF332F30),
)

private val Light = lightColorScheme(
  primary = CoralDeep,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFFFDBCF),
  onPrimaryContainer = Color(0xFF3B0D00),
  secondary = Color(0xFF77574C),
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFF3E7E3),
  onSecondaryContainer = Color(0xFF2C1610),
  background = Color(0xFFFBF8F7),
  onBackground = Color(0xFF1D1A19),
  surface = Color(0xFFFBF8F7),
  onSurface = Color(0xFF1D1A19),
  onSurfaceVariant = Color(0xFF655C59),
  surfaceVariant = Color(0xFFEFE8E6),
  surfaceContainerLowest = Color.White,
  surfaceContainerLow = Color(0xFFF6F1EF),
  surfaceContainer = Color(0xFFF1EBE9),
  surfaceContainerHigh = Color(0xFFEBE4E2),
  surfaceContainerHighest = Color(0xFFE5DDDB),
  outline = Color(0xFF8A807D),
  outlineVariant = Color(0xFFDAD1CE),
)

private val Rounded = Shapes(
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(18.dp),
  large = RoundedCornerShape(26.dp),
)

/** Over a video everything is dark, whatever the phone is set to. */
@Composable
fun MiraTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
  val colors = if (dark) Dark else Light
  MaterialTheme(colorScheme = colors, shapes = Rounded) {
    // Text that says nothing about its colour would be black otherwise
    CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
  }
}
