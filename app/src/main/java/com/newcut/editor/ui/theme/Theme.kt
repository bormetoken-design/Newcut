package com.newcut.editor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object NewcutColors {
    val Background = Color(0xFF0F1115)
    val Surface = Color(0xFF181B22)
    val SurfaceElevated = Color(0xFF212631)
    val Border = Color(0xFF2C3240)
    val Primary = Color(0xFFFF5A36)
    val Secondary = Color(0xFF3B82F6)
    val AudioTrack = Color(0xFF10B981)
    val SubtitleTrack = Color(0xFFF59E0B)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val Danger = Color(0xFFEF4444)
}

private val NewcutDarkScheme = darkColorScheme(
    primary = NewcutColors.Primary,
    secondary = NewcutColors.Secondary,
    background = NewcutColors.Background,
    surface = NewcutColors.Surface,
    surfaceVariant = NewcutColors.SurfaceElevated,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = NewcutColors.TextPrimary,
    onSurface = NewcutColors.TextPrimary,
    onSurfaceVariant = NewcutColors.TextSecondary,
    error = NewcutColors.Danger
)

@Composable
fun NewcutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NewcutDarkScheme,
        content = content
    )
}
