package com.daniyal.alienencryption.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

val LocalAlienColors = staticCompositionLocalOf { DarkAlienColors }

private val DarkM3Scheme =
  darkColorScheme(
    primary = DarkAlienColors.ac,
    onPrimary = DarkAlienColors.ai,
    secondary = DarkAlienColors.sg,
    background = DarkAlienColors.bg,
    onBackground = DarkAlienColors.tx,
    surface = DarkAlienColors.sf,
    onSurface = DarkAlienColors.tx,
    surfaceVariant = DarkAlienColors.fd,
    onSurfaceVariant = DarkAlienColors.mu,
    outline = DarkAlienColors.ln,
    error = DarkAlienColors.er,
  )

private val LightM3Scheme =
  lightColorScheme(
    primary = LightAlienColors.ac,
    onPrimary = LightAlienColors.ai,
    secondary = LightAlienColors.sg,
    background = LightAlienColors.bg,
    onBackground = LightAlienColors.tx,
    surface = LightAlienColors.sf,
    onSurface = LightAlienColors.tx,
    surfaceVariant = LightAlienColors.fd,
    onSurfaceVariant = LightAlienColors.mu,
    outline = LightAlienColors.ln,
    error = LightAlienColors.er,
  )

@Composable
fun AlienEncryptionTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val alienColors = if (darkTheme) DarkAlienColors else LightAlienColors
  val m3Scheme = if (darkTheme) DarkM3Scheme else LightM3Scheme

  CompositionLocalProvider(LocalAlienColors provides alienColors) {
    MaterialTheme(
      colorScheme = m3Scheme,
      typography = Typography,
      content = content,
    )
  }
}
