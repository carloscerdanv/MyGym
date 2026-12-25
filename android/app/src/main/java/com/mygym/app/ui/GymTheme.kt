package com.mygym.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The app is always dark. */
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4A8DE6),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFF1C1C1C),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF1C1C1C),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF2A2A2A),
    onSurfaceVariant = Color(0xFFD0D0D0),
    outline = Color(0xFF808080),
    outlineVariant = Color(0xFF4D4D4D),
)

@Composable
fun GymTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkScheme, content = content)
}
