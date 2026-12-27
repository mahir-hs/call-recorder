package dev.opencallrecorder.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Prefs

/** The same telephone colours as the website. Red is kept for recording and the playhead. */
object Brand {
    val Bottle = Color(0xFF0D4A3A)
    val Red = Color(0xFFFF6B52)
    val Mist = Color(0xFFB9D8CB)

    /** Only for bookmarks. */
    val Sky = Color(0xFFB5D9F5)
}

private val Light = lightColorScheme(
    primary = Brand.Bottle,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEFE5),
    onPrimaryContainer = Brand.Bottle,
    secondaryContainer = Color(0xFFDCEFE5),
    onSecondaryContainer = Brand.Bottle,
    background = Color(0xFFF6F9F7),
    onBackground = Color(0xFF06281F),
    surface = Color(0xFFF6F9F7),
    onSurface = Color(0xFF06281F),
    surfaceVariant = Color(0xFFE8EFEB),
    onSurfaceVariant = Color(0xFF566B63),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE8EFEB),
    outline = Color(0xFF75877F),
    outlineVariant = Color(0xFFDCE5E0),
    error = Color(0xFFBF3A22),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9ADBC3),
    onPrimary = Color(0xFF06281F),
    primaryContainer = Color(0xFF17392E),
    onPrimaryContainer = Color(0xFFDCEFE5),
    secondaryContainer = Color(0xFF17392E),
    onSecondaryContainer = Color(0xFFDCEFE5),
    background = Color(0xFF071511),
    onBackground = Color(0xFFEAF3EE),
    surface = Color(0xFF071511),
    onSurface = Color(0xFFEAF3EE),
    surfaceVariant = Color(0xFF152A23),
    onSurfaceVariant = Color(0xFF9DB3AA),
    surfaceContainerLow = Color(0xFF0E201A),
    surfaceContainer = Color(0xFF0E201A),
    surfaceContainerHigh = Color(0xFF132821),
    surfaceContainerHighest = Color(0xFF1B332B),
    outline = Color(0xFF768C83),
    outlineVariant = Color(0xFF1F362E),
    error = Color(0xFFFF8A73),
    onError = Color(0xFF3B0B02),
)

@OptIn(ExperimentalTextApi::class)
private fun family(font: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val Text = family(R.font.onest, 400, 500, 600)

/** For screen titles, people's names in the player and running clocks. Nothing else, so that it stays special. */
val Display = family(R.font.unbounded, 400, 500)

private val Type = Typography().run {
    fun display(size: Int, line: Int) = TextStyle(
        fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = size.sp, lineHeight = line.sp, letterSpacing = (-0.5).sp,
    )

    fun text(size: Int, line: Int, weight: Int = 400) =
        TextStyle(fontFamily = Text, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

    copy(
        displaySmall = display(30, 38),
        headlineMedium = display(26, 33),
        headlineSmall = display(20, 27),
        titleLarge = text(20, 26, 600),
        titleMedium = text(17, 24, 600),
        titleSmall = text(14, 20, 600),
        bodyLarge = text(17, 25),
        bodyMedium = text(15, 21),
        bodySmall = text(13, 18),
        labelLarge = text(15, 20, 600),
        labelMedium = text(13, 18, 500),
        labelSmall = text(12, 16, 500),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val look by Prefs.look.collectAsStateWithLifecycle()
    val dark = when (look) {
        Prefs.Look.PHONE -> isSystemInDarkTheme()
        Prefs.Look.LIGHT -> false
        Prefs.Look.DARK -> true
    }
    val window = LocalActivity.current?.window
    LaunchedEffect(window, dark) {
        if (window != null) WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
    }
}

/** Whether the app is dark now, which the user can set apart from the phone. */
val LocalDark = staticCompositionLocalOf { false }
