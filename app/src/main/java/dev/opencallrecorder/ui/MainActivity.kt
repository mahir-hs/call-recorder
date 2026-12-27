package dev.opencallrecorder.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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

private enum class Screen(val depth: Int) { HOME(0), PLAYER(1), SETUP(2), PEOPLE(2), SYNC(2), UPDATE(2), SYNC_PEOPLE(3) }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AppScreens(asked: MutableState<String?>) {
    var screen by rememberSaveable { mutableStateOf(if (Prefs.setupSeen) Screen.HOME else Screen.SETUP) }
    var tab by rememberSaveable { mutableStateOf(Tab.CALLS) }
    var openId by rememberSaveable { mutableLongStateOf(0) }
    val recordings by Store.recordings.collectAsStateWithLifecycle()
    val kept = rememberSaveableStateHolder()

    val toHome = { screen = Screen.HOME }
    LaunchedEffect(asked.value) {
        when (asked.value) {
            MainActivity.UPDATE -> {
                if (Updates.state.value == UpdateState.Unknown) Updates.checkNow()
                tab = Tab.SETTINGS
                screen = Screen.UPDATE
            }
            MainActivity.SYNC -> {
                tab = Tab.SETTINGS
                screen = Screen.SYNC
            }
        }
        asked.value = null
    }
    BackHandler(enabled = screen != Screen.HOME) {
        Prefs.setupSeen = true
        if (screen == Screen.SYNC_PEOPLE) screen = Screen.SYNC else toHome()
    }

    SharedTransitionLayout {
        AnimatedContent(
            screen,
            transitionSpec = {
                if (Screen.PLAYER in listOf(initialState, targetState)) {
                    // The card itself grows into the player.
                    fadeIn(Springs.calm()) togetherWith fadeOut(Springs.calm())
                } else {
                    val way = if (targetState.depth >= initialState.depth) 1 else -1
                    fadeIn(Springs.calm()) + slideInHorizontally(Springs.calm()) { way * it / 6 } togetherWith
                        fadeOut(Springs.quick()) + slideOutHorizontally(Springs.calm()) { -way * it / 10 }
                }
            },
            label = "screen",
        ) { shown ->
            CompositionLocalProvider(LocalFlight provides this@SharedTransitionLayout, LocalStage provides this@AnimatedContent) {
                when (shown) {
                    Screen.SETUP -> SetupScreen(onDone = {
                        Prefs.setupSeen = true
                        toHome()
                    })
                    // Keeps its place in the list, and what was searched for.
                    Screen.HOME -> kept.SaveableStateProvider("home") {
                        HomeScreen(
                            recordings = recordings,
                            tab = tab,
                            onTab = { tab = it },
                            onOpen = {
                                openId = it.id
                                screen = Screen.PLAYER
                            },
                            onSetup = { screen = Screen.SETUP },
                            onPeople = { screen = Screen.PEOPLE },
                            onSync = { screen = Screen.SYNC },
                            onUpdate = { screen = Screen.UPDATE },
                        )
                    }
                    Screen.PLAYER -> recordings?.let { all ->
                        val recording = all.firstOrNull { it.id == openId }
                        if (recording == null) LaunchedEffect(Unit) { toHome() } else PlayerScreen(recording, onBack = toHome)
                    }
                    Screen.PEOPLE -> PeopleScreen(Prefs.chosen, { Prefs.chosen = it }, onBack = toHome)
                    Screen.SYNC -> SyncScreen(recordings.orEmpty(), onBack = toHome, onPeople = { screen = Screen.SYNC_PEOPLE })
                    Screen.SYNC_PEOPLE -> PeopleScreen(
                        remember { SyncPrefs.plan.value.people }, { SyncPrefs.setPlan(SyncPrefs.plan.value.copy(people = it)) }, onBack = { screen = Screen.SYNC },
                    )
                    Screen.UPDATE -> UpdateScreen(onBack = toHome)
                }
            }
        }
    }
}
