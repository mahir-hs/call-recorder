package dev.opencallrecorder.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Store

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Otherwise Android paints a white block behind the three navigation buttons.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent { AppTheme { Surface { AppScreens() } } }
    }
}

private enum class Screen(val depth: Int) { LIST(0), PLAYER(1), SETTINGS(1), SETUP(2), PEOPLE(2) }

@Composable
private fun AppScreens() {
    var screen by rememberSaveable { mutableStateOf(if (Prefs.setupSeen) Screen.LIST else Screen.SETUP) }
    var openId by rememberSaveable { mutableLongStateOf(0) }
    val recordings by Store.recordings.collectAsStateWithLifecycle()

    val toList = { screen = Screen.LIST }
    BackHandler(enabled = screen != Screen.LIST) {
        Prefs.setupSeen = true
        if (screen == Screen.PEOPLE) screen = Screen.SETTINGS else toList()
    }

    AnimatedContent(
        screen,
        transitionSpec = {
            // Deeper screens come in from the right, and leave the same way.
            val way = if (targetState.depth >= initialState.depth) 1 else -1
            fadeIn(tween(220)) + slideInHorizontally(tween(260)) { way * it / 12 } togetherWith fadeOut(tween(120))
        },
        label = "screen",
    ) { shown ->
        when (shown) {
            Screen.SETUP -> SetupScreen(onDone = {
                Prefs.setupSeen = true
                toList()
            })
            Screen.LIST -> RecordingsScreen(
                recordings = recordings,
                onOpen = {
                    openId = it.id
                    screen = Screen.PLAYER
                },
                onSettings = { screen = Screen.SETTINGS },
                onSetup = { screen = Screen.SETUP },
            )
            Screen.PLAYER -> recordings?.let { all ->
                val recording = all.firstOrNull { it.id == openId }
                if (recording == null) toList() else PlayerScreen(recording, onBack = toList)
            }
            Screen.SETTINGS -> SettingsScreen(
                usedBytes = recordings.orEmpty().sumOf { it.file.length() },
                onBack = toList,
                onPeople = { screen = Screen.PEOPLE },
                onSetup = { screen = Screen.SETUP },
            )
            Screen.PEOPLE -> PeopleScreen(onBack = { screen = Screen.SETTINGS })
        }
    }
}
