package dev.opencallrecorder.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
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
import dev.opencallrecorder.data.Recording

object Brand {
    /** The recorder is on and well. */
    val Live = Color(0xFF1FA97A)

    /** A call is being recorded. */
    val Red = Color(0xFFFF5A3D)

    /** The Record button. Dark enough for white on it. */
    val Record = Color(0xFFE5442A)
}

/** Everyone has a colour of their own, from the list to the player. */
@Immutable
class Tone(val deep: Color, val base: Color, val glow: Color)

private val tones = listOf(
    Tone(Color(0xFF0A2E24), Color(0xFF17755A), Color(0xFF6CE5B8)),
    Tone(Color(0xFF0B2743), Color(0xFF2468A8), Color(0xFF7CC7FF)),
    Tone(Color(0xFF33163D), Color(0xFF86408F), Color(0xFFE9A2F2)),
    Tone(Color(0xFF3D180F), Color(0xFFB4482A), Color(0xFFFFA983)),
    Tone(Color(0xFF35270A), Color(0xFF8A6108), Color(0xFFFFD778)),
    Tone(Color(0xFF3E1022), Color(0xFFB13660), Color(0xFFFF9DBB)),
    Tone(Color(0xFF082B33), Color(0xFF106C7C), Color(0xFF74DEEF)),
    Tone(Color(0xFF1B1C4A), Color(0xFF4F53BA), Color(0xFFB3B7FF)),
)

private val nobody = Tone(Color(0xFF19222B), Color(0xFF55636F), Color(0xFFBCCBD8))

/** For what the user records by hand, which belongs to nobody. */
val VoiceTone = Tone(Color(0xFF2A0F0A), Color(0xFFC93A20), Color(0xFFFFA48F))

val Recording.tone get() = if (voice) VoiceTone else toneOf(caller ?: name)

fun toneOf(name: String?): Tone = if (name == null) nobody else tones[(name.hashCode() * 0x9E3779B1.toInt() ushr 16).mod(tones.size)]

private val Ink = Color(0xFF111816)

private val Light = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E6E4),
    onPrimaryContainer = Ink,
    secondaryContainer = Color(0xFFE1E6E4),
    onSecondaryContainer = Ink,
    background = Color(0xFFF0F2F1),
    onBackground = Ink,
    surface = Color(0xFFF0F2F1),
    onSurface = Ink,
    surfaceVariant = Color(0xFFE4E8E6),
    onSurfaceVariant = Color(0xFF5C6663),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE4E8E6),
    outline = Color(0xFF7B8582),
    outlineVariant = Color(0xFFDADFDD),
    error = Color(0xFFC4351C),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF1F4F3),
    onPrimary = Ink,
    primaryContainer = Color(0xFF2A302E),
    onPrimaryContainer = Color(0xFFF1F4F3),
    secondaryContainer = Color(0xFF2A302E),
    onSecondaryContainer = Color(0xFFF1F4F3),
    background = Color(0xFF0C0F0E),
    onBackground = Color(0xFFF1F4F3),
    surface = Color(0xFF0C0F0E),
    onSurface = Color(0xFFF1F4F3),
    surfaceVariant = Color(0xFF242A28),
    onSurfaceVariant = Color(0xFFA0AAA7),
    surfaceContainerLow = Color(0xFF181C1B),
    surfaceContainer = Color(0xFF1C2120),
    surfaceContainerHigh = Color(0xFF212725),
    surfaceContainerHighest = Color(0xFF2A302E),
    outline = Color(0xFF7D8784),
    outlineVariant = Color(0xFF2A302E),
    error = Color(0xFFFF8A73),
    onError = Color(0xFF3B0B02),
)

@OptIn(ExperimentalTextApi::class)
private fun family(font: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val Text = family(R.font.onest, 400, 500, 600, 700)

private val Type = Typography().run {
    fun display(size: Int, line: Int, tight: Double) = TextStyle(
        fontFamily = Text, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tight.sp,
        fontFeatureSettings = "tnum",
    )

    fun text(size: Int, line: Int, weight: Int = 400) =
        TextStyle(fontFamily = Text, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

    copy(
        displaySmall = display(38, 44, -1.4),
        headlineMedium = display(30, 36, -0.9),
        headlineSmall = display(22, 28, -0.4),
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
