package dev.opencallrecorder.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF0D4A3A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6DC),
    onPrimaryContainer = Color(0xFF0A3529),
    secondaryContainer = Color(0xFFCFE6DC),
    onSecondaryContainer = Color(0xFF0A3529),
    background = Color(0xFFF3F6F4),
    onBackground = Color(0xFF15201C),
    surface = Color(0xFFF3F6F4),
    onSurface = Color(0xFF15201C),
    surfaceVariant = Color(0xFFE2E9E5),
    onSurfaceVariant = Color(0xFF50605A),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE2E9E5),
    outline = Color(0xFF71827B),
    outlineVariant = Color(0xFFD2DCD7),
    error = Color(0xFFBF3A22),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8AD3B9),
    onPrimary = Color(0xFF06291F),
    primaryContainer = Color(0xFF1B4638),
    onPrimaryContainer = Color(0xFFCFE6DC),
    secondaryContainer = Color(0xFF1B4638),
    onSecondaryContainer = Color(0xFFCFE6DC),
    background = Color(0xFF0E1412),
    onBackground = Color(0xFFE3EAE6),
    surface = Color(0xFF0E1412),
    onSurface = Color(0xFFE3EAE6),
    surfaceVariant = Color(0xFF26302C),
    onSurfaceVariant = Color(0xFFA3B2AB),
    surfaceContainerLow = Color(0xFF18201D),
    surfaceContainer = Color(0xFF18201D),
    surfaceContainerHigh = Color(0xFF1E2724),
    surfaceContainerHighest = Color(0xFF26302C),
    outline = Color(0xFF7C8D85),
    outlineVariant = Color(0xFF2B3632),
    error = Color(0xFFFF8A73),
    onError = Color(0xFF3B0B02),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
