package dev.opencallrecorder.ui

import android.media.MediaRecorder.AudioSource
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.CallService
import dev.opencallrecorder.R
import dev.opencallrecorder.audio.AudioSources
import dev.opencallrecorder.audio.Quality
import dev.opencallrecorder.data.Prefs

@Composable
fun SettingsScreen(usedBytes: Long, onBack: () -> Unit, onPeople: () -> Unit, onSetup: () -> Unit) {
    var auto by remember { mutableStateOf(Prefs.recordAutomatically) }
    var apps by remember { mutableStateOf(Prefs.recordApps) }
    var onlyChosen by remember { mutableStateOf(Prefs.onlyChosen) }
    val chosen = remember { Prefs.chosen.size }
    val context = LocalContext.current
    var boost by remember { mutableStateOf(Prefs.boost) }
    var quality by remember { mutableStateOf(Prefs.quality) }
    var source by remember { mutableStateOf(Prefs.source) }

    Scaffold(topBar = { BackBar(stringResource(R.string.settings), onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Toggle(R.string.record_automatically, R.string.record_automatically_text, auto) {
                auto = it
                Prefs.recordAutomatically = it
            }
            Toggle(R.string.record_apps, R.string.record_apps_text, apps) {
                apps = it
                Prefs.recordApps = it
                CallService.settingsChanged(context)
            }
            Toggle(R.string.boost, R.string.boost_text, boost) {
                boost = it
                Prefs.boost = it
            }

            Header(stringResource(R.string.who))
            Choice(stringResource(R.string.who_everyone), !onlyChosen) {
                onlyChosen = false
                Prefs.onlyChosen = false
            }
            Choice(stringResource(R.string.who_chosen), onlyChosen) {
                onlyChosen = true
                Prefs.onlyChosen = true
            }
            if (onlyChosen) {
                Detail(pluralStringResource(R.plurals.people_chosen, chosen, chosen))
                TextButton(onClick = onPeople, Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.choose_people)) }
                Detail(stringResource(R.string.who_note))
            }

            Header(stringResource(R.string.quality))
            Choice(stringResource(R.string.quality_clear), quality == Quality.CLEAR) {
                quality = Quality.CLEAR
                Prefs.quality = quality
            }
            Choice(stringResource(R.string.quality_small), quality == Quality.SMALL) {
                quality = Quality.SMALL
                Prefs.quality = quality
            }

            Header(stringResource(R.string.source))
            Detail(stringResource(R.string.source_text))
            (listOf<Int?>(null) + AudioSources.candidates()).forEach { option ->
                Choice(stringResource(sourceName(option)), source == option) {
                    source = option
                    Prefs.source = option
                }
            }

            Header(stringResource(R.string.storage_used))
            Text(
                Formatter.formatShortFileSize(context, usedBytes),
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            Detail(stringResource(R.string.storage_note))

            TextButton(onClick = onSetup, Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
                Text(stringResource(R.string.setup))
            }
            Detail(stringResource(R.string.about, BuildConfig.VERSION_NAME))
        }
    }
}

private fun sourceName(source: Int?): Int = when (source) {
    AudioSource.VOICE_CALL -> R.string.source_call
    AudioSource.VOICE_RECOGNITION -> R.string.source_recognition
    AudioSource.MIC -> R.string.source_mic
    AudioSource.VOICE_COMMUNICATION -> R.string.source_communication
    AudioSource.CAMCORDER -> R.string.source_camcorder
    else -> R.string.source_auto
}

@Composable
private fun Header(text: String) = Text(
    text,
    Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Detail(text: String) = Text(
    text,
    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Toggle(title: Int, text: Int, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth()
        .toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Switch(checked, onCheckedChange = null)
}

@Composable
private fun Choice(text: String, selected: Boolean, onSelect: () -> Unit) = Row(
    Modifier.fillMaxWidth()
        .selectable(selected, role = Role.RadioButton, onClick = onSelect)
        .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(selected, onClick = null)
    Text(text, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
}
