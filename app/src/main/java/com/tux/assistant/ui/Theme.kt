package com.tux.assistant.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val TuxBackground = Color(0xFF06090C)
val TuxSurface = Color(0xFF101A20)
val TuxMint = Color(0xFF7DE2C3)
val TuxAmber = Color(0xFFFFB74D)
val TuxText = Color(0xFFE8F3EE)
val TuxMuted = Color(0xFF8BA6A1)

private val colors = darkColorScheme(
    primary = TuxMint,
    onPrimary = Color(0xFF05201A),
    secondary = TuxAmber,
    background = TuxBackground,
    onBackground = TuxText,
    surface = TuxSurface,
    onSurface = TuxText,
    surfaceVariant = Color(0xFF16232A),
    onSurfaceVariant = TuxMuted,
    error = Color(0xFFFF8A80),
)

@Composable
fun TuxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
