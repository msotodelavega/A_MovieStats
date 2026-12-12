package com.movistat.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Roles consistentes en ambos temas: primary = ámbar (acento), secondary = rojo (play / favoritas).
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFC107),
    onPrimary = Color(0xFF1A1400),
    secondary = Color(0xFFEF5350),
    onSecondary = Color.White,
    background = Color(0xFF0E0E12),
    onBackground = Color(0xFFECECF1),
    surface = Color(0xFF16161C),
    onSurface = Color(0xFFECECF1),
    surfaceVariant = Color(0xFF24242D),
    onSurfaceVariant = Color(0xFFB8B8C4),
    outline = Color(0xFF8A8A96),
)

// Contrastes comprobados: texto >= 4.5:1 y gráficos >= 3:1 sobre el fondo claro.
private val LightColors = lightColorScheme(
    primary = Color(0xFF9A5B00),
    onPrimary = Color.White,
    secondary = Color(0xFFC62828),
    onSecondary = Color.White,
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFECE7E0),
    onSurfaceVariant = Color(0xFF4A4A55),
    outline = Color(0xFF79747E),
)

@Composable
fun MovistatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
