package com.man3ric.lyrical.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LyricalLightColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    secondary = Color(0xFF625B71),
    tertiary = Color(0xFF7D5260)
)

/** A low-glare charcoal palette rather than pure black. */
private val LyricalSmokedColors = darkColorScheme(
    primary = Color(0xFFCAB8FF),
    onPrimary = Color(0xFF33285B),
    secondary = Color(0xFFC9C2D7),
    tertiary = Color(0xFFEFB8C8),
    background = Color(0xFF151515),
    onBackground = Color(0xFFE8E2E8),
    surface = Color(0xFF202020),
    onSurface = Color(0xFFE8E2E8),
    surfaceVariant = Color(0xFF303030),
    onSurfaceVariant = Color(0xFFCBC4CC),
    outline = Color(0xFF958E96)
)

@Composable
fun LyricalTheme(smokedMode: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (smokedMode) LyricalSmokedColors else LyricalLightColors,
        content = content
    )
}
