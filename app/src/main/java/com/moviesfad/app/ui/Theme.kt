package com.moviesfad.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFC107),
    onPrimary = Color(0xFF1A1400),
    secondary = Color(0xFFE53935),
    background = Color(0xFF0E0E12),
    onBackground = Color(0xFFECECF1),
    surface = Color(0xFF16161C),
    onSurface = Color(0xFFECECF1),
    surfaceVariant = Color(0xFF24242D),
    onSurfaceVariant = Color(0xFFB8B8C4),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB71C1C),
    onPrimary = Color.White,
    secondary = Color(0xFFB8860B),
    background = Color(0xFFFAF8F5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFECE7E0),
)

@Composable
fun MoviesFadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
