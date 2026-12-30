package dev.opencallrecorder.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Backup
import java.time.LocalDate

/** Everything in one file, for a new phone or in case this one is lost. */
@Composable
fun BackupScreen(hasRecordings: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by Backup.state.collectAsStateWithLifecycle()
    val working = state is Backup.State.Working
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { if (it != null) Backup.save(context, it) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) Backup.restore(context, it) }
    val view = LocalView.current
    DisposableEffect(working) {
        view.keepScreenOn = working
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(Unit) { onDispose { Backup.seen() } }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.backup), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedContent(state, contentKey = { it::class }, label = "backup") { now -> if (now != Backup.State.Idle) Group { Status(now) } }
            Group {
                Choice(R.string.backup_save, R.string.backup_save_text, R.string.backup_choose_place, !working && hasRecordings) {
                    save.launch("Open Call Recorder ${LocalDate.now()}.zip")
                }
            }
            Group {
                // Some file managers do not know what a zip is.
                Choice(R.string.backup_restore, R.string.backup_restore_text, R.string.backup_choose_file, !working) { open.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }
            }
            Text(stringResource(R.string.backup_note), Modifier.padding(horizontal = 36.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Choice(title: Int, text: Int, button: Int, enabled: Boolean, onClick: () -> Unit) = Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
    TwoLines(stringResource(title), stringResource(text))
    Button(onClick, Modifier.padding(top = 14.dp), enabled) { Text(stringResource(button)) }
}

@Composable
private fun Status(state: Backup.State) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
    val title = MaterialTheme.typography.titleMedium
    when (state) {
        Backup.State.Idle -> Unit
        is Backup.State.Working -> {
            TwoLines(stringResource(if (state.restoring) R.string.backup_restoring else R.string.backup_saving), stringResource(R.string.backup_progress, state.done, state.total))
            LinearProgressIndicator({ if (state.total == 0) 0f else state.done.toFloat() / state.total }, Modifier.fillMaxWidth().padding(top = 14.dp))
            TextButton({ Backup.cancel() }) { Text(stringResource(R.string.cancel)) }
        }
        is Backup.State.Saved -> Text(pluralStringResource(R.plurals.backup_saved, state.count, state.count), style = title)
        is Backup.State.Restored -> {
            Text(pluralStringResource(R.plurals.backup_restored, state.count, state.count), style = title)
            if (state.alreadyHere > 0) Text(stringResource(R.string.backup_already, state.alreadyHere), style = MaterialTheme.typography.bodyMedium)
        }
        is Backup.State.Failed -> Text(
            stringResource(if (state.wrongFile) R.string.backup_wrong_file else if (state.restoring) R.string.backup_restore_failed else R.string.backup_save_failed),
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error,
        )
    }
}
