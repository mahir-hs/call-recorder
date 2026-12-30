package dev.opencallrecorder.ui

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.media.MediaRecorder.AudioSource
import android.os.Build
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon as Symbol
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.CallNames
import dev.opencallrecorder.CallService
import dev.opencallrecorder.R
import dev.opencallrecorder.RecordTile
import dev.opencallrecorder.RecordWidget
import dev.opencallrecorder.audio.AudioSources
import dev.opencallrecorder.audio.Quality
import dev.opencallrecorder.data.PhoneFolder
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.sync.SyncPrefs

@Composable
fun SettingsScreen(
    usedBytes: Long,
    onPeople: () -> Unit,
    onSetup: () -> Unit,
    onSync: () -> Unit,
    onUpdate: () -> Unit,
    onBackup: () -> Unit,
) {
    val context = LocalContext.current
    var auto by remember { mutableStateOf(Prefs.recordAutomatically) }
    var apps by remember { mutableStateOf(Prefs.recordApps) }
    var onlyChosen by remember { mutableStateOf(Prefs.onlyChosen) }
    var boost by remember { mutableStateOf(Prefs.boost) }
    var quality by remember { mutableStateOf(Prefs.quality) }
    var source by remember { mutableStateOf(Prefs.source) }
    var folderCopy by remember { mutableStateOf(Prefs.folderCopy) }
    val look by Prefs.look.collectAsStateWithLifecycle()
    var names by remember { mutableStateOf(CallNames.isAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        names = CallNames.isAllowed(context)
        onPauseOrDispose {}
    }
    val sync by SyncPrefs.status.collectAsStateWithLifecycle()
    val chosen = remember { Prefs.chosen.size }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.settings))
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = UnderBar)) {
            Group {
                Toggle(R.string.record_automatically, R.string.record_automatically_text, auto) {
                    auto = it
                    Prefs.recordAutomatically = it
                }
                Toggle(R.string.record_apps, R.string.record_apps_text, apps) {
                    apps = it
                    Prefs.recordApps = it
                    CallService.settingsChanged(context)
                }
                AnimatedVisibility(apps) {
                    LinkRow(stringResource(R.string.names), stringResource(if (names) R.string.names_on else R.string.names_off)) {
                        runCatching { context.startActivity(CallNames.settings(context)) }
                    }
                }
            }

            Header(R.string.who)
            Group {
                Segments(listOf(R.string.who_everyone, R.string.who_chosen), if (onlyChosen) 1 else 0) {
                    onlyChosen = it == 1
                    Prefs.onlyChosen = onlyChosen
                }
                AnimatedVisibility(onlyChosen) {
                    Column {
                        LinkRow(stringResource(R.string.choose_people), pluralStringResource(R.plurals.people_chosen, chosen, chosen), onPeople)
                        Text(
                            stringResource(R.string.who_note),
                            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Header(R.string.sound)
            Group {
                Toggle(R.string.boost, R.string.boost_text, boost) {
                    boost = it
                    Prefs.boost = it
                }
                ChoiceRow(R.string.quality, null, Quality.entries.toList(), quality, { stringResource(qualityName(it)) }) {
                    quality = it
                    Prefs.quality = it
                }
                ChoiceRow(R.string.source, R.string.source_text, listOf<Int?>(null) + AudioSources.candidates(), source, { stringResource(sourceName(it)) }) {
                    source = it
                    Prefs.source = it
                }
            }

            Header(R.string.where_kept)
            Group {
                TwoLines(
                    stringResource(R.string.in_app),
                    stringResource(R.string.in_app_text, Formatter.formatShortFileSize(context, usedBytes)),
                    Modifier.padding(20.dp, 14.dp),
                )
                if (PhoneFolder.available) {
                    Toggle(stringResource(R.string.folder_copy), stringResource(R.string.folder_copy_text, PhoneFolder.path), folderCopy) {
                        folderCopy = it
                        Prefs.folderCopy = it
                    }
                }
                val cloud = sync.kind
                LinkRow(
                    stringResource(R.string.sync),
                    if (cloud == null) stringResource(R.string.off) else stringResource(sync.problem?.text ?: cloud.title),
                    onSync,
                )
                LinkRow(stringResource(R.string.backup), stringResource(R.string.backup_row), onBackup)
            }

            val widgets = remember { AppWidgetManager.getInstance(context) }
            val canPin = remember { widgets.isRequestPinAppWidgetSupported }
            if (Build.VERSION.SDK_INT >= 33 || canPin) {
                Header(R.string.quick)
                Group {
                    if (Build.VERSION.SDK_INT >= 33) LinkRow(stringResource(R.string.add_tile), stringResource(R.string.add_tile_text)) {
                        context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                            ComponentName(context, RecordTile::class.java), context.getString(R.string.record), Icon.createWithResource(context, R.drawable.ic_mic), context.mainExecutor,
                        ) {}
                    }
                    if (canPin) LinkRow(stringResource(R.string.add_widget), stringResource(R.string.widget_text)) {
                        widgets.requestPinAppWidget(ComponentName(context, RecordWidget::class.java), null, null)
                    }
                }
            }

            Header(R.string.app)
            Group {
                ChoiceRow(R.string.look, null, Prefs.Look.entries.toList(), look, { stringResource(lookName(it)) }, Prefs::setLook)
                LinkRow(stringResource(R.string.setup), stringResource(R.string.setup_row), onSetup)
                LinkRow(stringResource(R.string.updates), stringResource(R.string.updates_text, BuildConfig.VERSION_NAME), onUpdate)
            }
            Text(
                stringResource(R.string.about),
                Modifier.padding(horizontal = 36.dp, vertical = 20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun lookName(look: Prefs.Look): Int = when (look) {
    Prefs.Look.PHONE -> R.string.look_phone
    Prefs.Look.LIGHT -> R.string.look_light
    Prefs.Look.DARK -> R.string.look_dark
}

private fun qualityName(quality: Quality): Int = when (quality) {
    Quality.CLEAR -> R.string.quality_clear
    Quality.SMALL -> R.string.quality_small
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
internal fun Header(text: Int) = Text(
    stringResource(text),
    Modifier.padding(start = 36.dp, end = 36.dp, top = 28.dp, bottom = 10.dp),
    style = MaterialTheme.typography.titleSmall,
)

@Composable
internal fun Group(content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    shape = RoundedCornerShape(28.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
) { Column(Modifier.padding(vertical = 6.dp), content = content) }

@Composable
internal fun TwoLines(title: String, text: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Toggle(title: Int, text: Int, checked: Boolean, onChange: (Boolean) -> Unit) =
    Toggle(stringResource(title), stringResource(text), checked, onChange)

@Composable
internal fun Toggle(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth()
        .toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    TwoLines(title, text, Modifier.weight(1f).padding(end = 16.dp))
    Switch(checked, onCheckedChange = null)
}

@Composable
internal fun LinkRow(title: String, text: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    TwoLines(title, text, Modifier.weight(1f))
    Symbol(painterResource(R.drawable.ic_chevron), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Shows the current choice, and the others in a dialog. */
@Composable
internal fun <T> ChoiceRow(title: Int, help: Int?, options: List<T>, selected: T, name: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LinkRow(stringResource(title), name(selected)) { open = true }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                if (help != null) Text(stringResource(help), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(option == selected, role = Role.RadioButton) {
                                onSelect(option)
                                open = false
                            }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(option == selected, onClick = null)
                        Text(name(option), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun Segments(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) = BoxWithConstraints(
    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape).padding(4.dp),
) {
    val each = maxWidth / options.size
    val at by animateDpAsState(each * selected, Springs.bouncy(), label = "segment")
    Box(Modifier.offset { IntOffset(at.roundToPx(), 0) }.width(each).height(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
    Row(Modifier.selectableGroup()) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, label = "segment")
            Box(
                Modifier.weight(1f).height(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(option), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1) }
        }
    }
}
