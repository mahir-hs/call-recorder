package dev.opencallrecorder.ui

import android.content.Intent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Store
import dev.opencallrecorder.sync.SyncPrefs
import dev.opencallrecorder.update.UpdateState
import dev.opencallrecorder.update.Updates

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Otherwise Android paints a white block behind the three navigation buttons.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (savedInstanceState == null) asked.value = intent.action
        setContent { AppTheme { Surface { AppScreens(asked) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        asked.value = intent.action
    }

    /** The screen a notification leads to, until it is shown. */
    private val asked = mutableStateOf<String?>(null)

    companion object {
        const val UPDATE = "dev.opencallrecorder.UPDATE"
        const val SYNC = "dev.opencallrecorder.SYNC"
    }
}

private enum class Screen(val depth: Int) { LIST(0), PLAYER(1), SETTINGS(1), SETUP(2), PEOPLE(2), SYNC(2), UPDATE(2), SYNC_PEOPLE(3) }

@Composable
private fun AppScreens(asked: MutableState<String?>) {
    var screen by rememberSaveable { mutableStateOf(if (Prefs.setupSeen) Screen.LIST else Screen.SETUP) }
    var openId by rememberSaveable { mutableLongStateOf(0) }
    val recordings by Store.recordings.collectAsStateWithLifecycle()

    val toList = { screen = Screen.LIST }
    LaunchedEffect(asked.value) {
        when (asked.value) {
            MainActivity.UPDATE -> {
                if (Updates.state.value == UpdateState.Unknown) Updates.checkNow()
                screen = Screen.UPDATE
            }
            MainActivity.SYNC -> screen = Screen.SYNC
        }
        asked.value = null
    }
    BackHandler(enabled = screen != Screen.LIST) {
        Prefs.setupSeen = true
        when (screen) {
            Screen.PEOPLE, Screen.SYNC, Screen.UPDATE -> screen = Screen.SETTINGS
            Screen.SYNC_PEOPLE -> screen = Screen.SYNC
            else -> toList()
        }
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
                onUpdate = { screen = Screen.UPDATE },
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
                onSync = { screen = Screen.SYNC },
                onUpdate = { screen = Screen.UPDATE },
            )
            Screen.PEOPLE -> PeopleScreen(Prefs.chosen, { Prefs.chosen = it }, onBack = { screen = Screen.SETTINGS })
            Screen.SYNC -> SyncScreen(recordings.orEmpty(), onBack = { screen = Screen.SETTINGS }, onPeople = { screen = Screen.SYNC_PEOPLE })
            Screen.SYNC_PEOPLE -> PeopleScreen(
                remember { SyncPrefs.plan.value.people }, { SyncPrefs.setPlan(SyncPrefs.plan.value.copy(people = it)) }, onBack = { screen = Screen.SYNC },
            )
            Screen.UPDATE -> UpdateScreen(onBack = { screen = Screen.SETTINGS })
        }
    }
}
