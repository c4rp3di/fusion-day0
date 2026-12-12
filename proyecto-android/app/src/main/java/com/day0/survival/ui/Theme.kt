package com.day0.survival.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Day0Colors {
    val Amber = Color(0xFFFFB300)
    val Green = Color(0xFF4CAF50)
    val Red = Color(0xFFFF5252)
    val Teal = Color(0xFF4DB6AC)
    val Blue = Color(0xFF64B5F6)
    val Gray = Color(0xFF9AA5B1)
}

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB300), onPrimary = Color(0xFF1A1200),
    secondary = Color(0xFF4DB6AC), onSecondary = Color(0xFF00201D),
    tertiary = Color(0xFF64B5F6),
    background = Color(0xFF0B0F14), onBackground = Color(0xFFE6EAF0),
    surface = Color(0xFF121922), onSurface = Color(0xFFE6EAF0),
    surfaceVariant = Color(0xFF1B2530), onSurfaceVariant = Color(0xFFB8C2CC),
    error = Color(0xFFFF5252), onError = Color(0xFF2B0000),
    outline = Color(0xFF3A4755)
)

/** Tema rojo para conservar la visión nocturna. */
private val RedNight = darkColorScheme(
    primary = Color(0xFFFF5252), onPrimary = Color(0xFF1A0000),
    secondary = Color(0xFFD84343), onSecondary = Color(0xFF1A0000),
    tertiary = Color(0xFFFF8A80),
    background = Color(0xFF0D0303), onBackground = Color(0xFFFFB3B3),
    surface = Color(0xFF1A0707), onSurface = Color(0xFFFFB3B3),
    surfaceVariant = Color(0xFF270B0B), onSurfaceVariant = Color(0xFFE08A8A),
    error = Color(0xFFFF8A80), onError = Color(0xFF1A0000),
    outline = Color(0xFF5A2020)
)

@Composable
fun Day0Theme(red: Boolean, content: @Composable () -> Unit) {
    val scheme = if (red) RedNight else Dark
    MaterialTheme(colorScheme = scheme) {
        // Surface fija el color de texto por defecto (sin ella, el texto suelto sale negro sobre fondo oscuro)
        Surface(color = scheme.background, contentColor = scheme.onBackground, content = content)
    }
}
