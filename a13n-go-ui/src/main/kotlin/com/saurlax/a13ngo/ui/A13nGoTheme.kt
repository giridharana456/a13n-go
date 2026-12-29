package com.saurlax.a13ngo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val a13nLightColors = lightColorScheme(
    primary = Color(0xFF5143B1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBE7FC),
    onPrimaryContainer = Color(0xFF29204F),
    background = Color.White,
    onBackground = Color(0xFF24212C),
    surface = Color.White,
    onSurface = Color(0xFF24212C),
    surfaceVariant = Color(0xFFF0EEF3),
    onSurfaceVariant = Color(0xFF615B6F),
    outlineVariant = Color(0xFFDFDCE5),
)

private val a13nDarkColors = darkColorScheme(
    primary = Color(0xFFCDC1FF),
    onPrimary = Color(0xFF342669),
    primaryContainer = Color(0xFF382D59),
    onPrimaryContainer = Color(0xFFF1EBFF),
    background = Color(0xFF19171F),
    onBackground = Color(0xFFF0EDF6),
    surface = Color(0xFF211F2A),
    onSurface = Color(0xFFF0EDF6),
    surfaceVariant = Color(0xFF302C3A),
    onSurfaceVariant = Color(0xFFC9C2D5),
    outlineVariant = Color(0xFF494355),
)

@Composable
fun A13nGoTheme(
    dark: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (dark) a13nDarkColors else a13nLightColors,
        content = content,
    )
}
