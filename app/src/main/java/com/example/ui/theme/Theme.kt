package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
  primary = IndigoPrimaryDark,
  secondary = SkySecondaryDark,
  background = StudyDarkBg,
  surface = StudyDarkSurface,
)

private val LightColorScheme = lightColorScheme(
  primary = IndigoPrimaryLight,
  secondary = SkySecondaryLight,
  background = StudyLightBg,
  surface = StudyLightSurface,
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
