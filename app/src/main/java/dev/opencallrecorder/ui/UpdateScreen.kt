package dev.opencallrecorder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.CallService
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.update.Release
import dev.opencallrecorder.update.UpdateState
import dev.opencallrecorder.update.Updates

@Composable
fun UpdateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val state by Updates.state.collectAsStateWithLifecycle()
    val recording by CallService.recordingSince.collectAsStateWithLifecycle()
    var daily by remember { mutableStateOf(Prefs.checkUpdates) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.updates), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Group {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val now = state
                    TwoLines(stringResource(now.title), stringResource(R.string.you_have, BuildConfig.VERSION_NAME))
                    when (now) {
                        is UpdateState.Available -> {
                            Notes(now.release)
                            Button(onClick = { Updates.download(context, now.release) }) { Text(stringResource(R.string.download_version, now.release.version)) }
                        }
                        is UpdateState.Downloading -> LinearProgressIndicator({ now.part }, Modifier.fillMaxWidth())
                        is UpdateState.Ready -> {
                            Notes(now.release)
                            // Installing closes the app, which would end the recording.
                            Button(onClick = { Updates.install(context, now.file) }, enabled = recording == null) { Text(stringResource(R.string.install)) }
                            if (recording != null) Text(stringResource(R.string.install_after_call), style = MaterialTheme.typography.bodyMedium)
                        }
                        else -> Button(onClick = Updates::checkNow, enabled = now != UpdateState.Checking) { Text(stringResource(R.string.check_now)) }
                    }
                }
            }
            Box(Modifier.height(16.dp))
            Group {
                Toggle(R.string.check_daily, R.string.check_daily_text, daily) {
                    daily = it
                    Prefs.checkUpdates = it
                    Updates.schedule(context)
                }
            }
            Text(
                stringResource(R.string.updates_note),
                Modifier.padding(horizontal = 36.dp, vertical = 20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val UpdateState.title: Int
    get() = when (this) {
        UpdateState.Unknown -> R.string.update_unknown
        UpdateState.Checking -> R.string.update_checking
        UpdateState.Newest -> R.string.update_newest
        UpdateState.Failed -> R.string.update_failed
        is UpdateState.Available -> R.string.update_new
        is UpdateState.Downloading -> R.string.update_downloading
        is UpdateState.Ready -> R.string.update_ready
    }

/** What the release page says, without its formatting marks. */
@Composable
private fun Notes(release: Release) {
    val text = remember(release) {
        // The rest is for people who read it on the web.
        release.notes.substringBefore("**Install:**").replace("**", "").replace("`", "").replace(Regex("(?m)^- "), "• ").trim()
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
