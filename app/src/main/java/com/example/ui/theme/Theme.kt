package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val RedgovColorScheme =
  darkColorScheme(
    primary = RedgovPink,
    onPrimary = Color.White,
    secondary = RedgovGold,
    onSecondary = Color(0xFF1A1404),
    tertiary = RedgovCyan,
    background = Color(0xFF0E1118),
    surface = HudSurfaceElevated,
    onBackground = HudTextPrimary,
    onSurface = HudTextPrimary,
    error = RedgovCrimson,
  )

@Composable
fun MyApplicationTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = RedgovColorScheme,
    typography = Typography,
    content = content,
  )
}
