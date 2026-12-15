package com.pdfsmith.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Ink = Color(0xFF1B1B1F)
private val Paper = Color(0xFFFDFDFD)
private val Accent = Color(0xFF2F6BFF)
private val AccentDark = Color(0xFF8FB0FF)

private val Light = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF1F3F7),
    onSurfaceVariant = Color(0xFF4A4F58)
)

private val Dark = darkColorScheme(
    primary = AccentDark,
    onPrimary = Color(0xFF00205C),
    background = Color(0xFF121316),
    onBackground = Color(0xFFE6E6E9),
    surface = Color(0xFF1B1C20),
    onSurface = Color(0xFFE6E6E9),
    surfaceVariant = Color(0xFF26272C),
    onSurfaceVariant = Color(0xFFB4B7BE)
)

@Composable
fun PdfSmithTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) Dark else Light,
        content = content
    )
}
