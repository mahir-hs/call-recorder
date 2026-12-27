package dev.opencallrecorder.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.CallService
import dev.opencallrecorder.R
import dev.opencallrecorder.audio.CallRecorder
import dev.opencallrecorder.data.CallFilter
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.data.person
import dev.opencallrecorder.update.UpdateState
import dev.opencallrecorder.update.Updates
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

@Composable
fun RecordingsScreen(
    recordings: List<Recording>?,
    onOpen: (Recording) -> Unit,
    onSettings: () -> Unit,
    onSetup: () -> Unit,
    onUpdate: () -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable(stateSaver = filterSaver) { mutableStateOf(CallFilter()) }
    val update by Updates.state.collectAsStateWithLifecycle()
    val ready = rememberSetupState().ready
    val recordingSince by CallService.recordingSince.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.recordings)) {
            if (!recordings.isNullOrEmpty()) {
                IconButton(onClick = {
                    searching = !searching
                    filter = filter.copy(query = "")
                }) {
                    if (searching) AppIcon(R.drawable.ic_close, stringResource(R.string.close_search))
                    else AppIcon(R.drawable.ic_search, stringResource(R.string.search))
                }
            }
            IconButton(onClick = onSettings) { AppIcon(R.drawable.ic_settings, stringResource(R.string.settings)) }
        }
        AnimatedVisibility(searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            SearchField(filter.query, Modifier.focusRequester(focus)) { filter = filter.copy(query = it) }
        }
        if (!ready) Banner(stringResource(R.string.setup_needed), R.string.finish_setup, onSetup)
        recordingSince?.let { LivePanel(it) }
        (update as? UpdateState.Available)?.let {
            Banner(stringResource(R.string.update_available, it.release.version), R.string.update_view, onUpdate)
        }
        if (!recordings.isNullOrEmpty()) Filters(recordings, filter) { filter = it }

        when {
            recordings == null -> Unit
            recordings.isEmpty() -> Empty()
            else -> {
                val shown = remember(recordings, filter) { recordings.filter { filter.fits(it) } }
                if (shown.isEmpty()) {
                    Text(
                        stringResource(R.string.no_matches),
                        Modifier.padding(horizontal = Edge, vertical = 32.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    RecordingList(shown, counted = filter.isEmpty, onOpen)
                }
            }
        }
    }
}

private val filterSaver = listSaver<CallFilter, String?>(
    save = { listOf(it.query, it.person, it.app, it.starred.toString(), it.from?.toString(), it.to?.toString()) },
    restore = { CallFilter(it[0]!!, it[1], it[2], it[3].toBoolean(), it[4]?.let(LocalDate::parse), it[5]?.let(LocalDate::parse)) },
)

/** One quiet row. A filter that is on is filled in, and shows what it is set to. */
@Composable
private fun Filters(recordings: List<Recording>, filter: CallFilter, onChange: (CallFilter) -> Unit) {
    var pickDates by rememberSaveable { mutableStateOf(false) }
    val people = remember(recordings) { recordings.mapNotNull { it.person }.distinct().sortedBy { it.lowercase() } }
    val apps = remember(recordings) { recordings.map { it.app ?: CallFilter.SIM }.distinct().sortedWith(compareBy({ it != CallFilter.SIM }, { it.isEmpty() }, { it })) }
    val today = LocalDate.now()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Chip(stringResource(R.string.starred), filter.starred) { onChange(filter.copy(starred = !filter.starred)) }
        MenuChip(R.string.person, filter.person, { onChange(filter.copy(person = null)) }) { close ->
            people.forEach { MenuItem(it) { onChange(filter.copy(person = it)); close() } }
        }
        MenuChip(R.string.app, filter.app?.let { appName(it) }, { onChange(filter.copy(app = null)) }) { close ->
            apps.forEach { MenuItem(appName(it)) { onChange(filter.copy(app = it)); close() } }
        }
        val dates = when {
            filter.from == null && filter.to == null -> null
            filter.to != null -> shortDates(filter.from ?: filter.to, filter.to)
            filter.from == today -> stringResource(R.string.today)
            else -> stringResource(R.string.last_days, (today.toEpochDay() - filter.from!!.toEpochDay() + 1).toInt())
        }
        MenuChip(R.string.date, dates, { onChange(filter.copy(from = null, to = null)) }) { close ->
            MenuItem(stringResource(R.string.today)) { onChange(filter.copy(from = today, to = null)); close() }
            listOf(7, 30).forEach { days ->
                MenuItem(stringResource(R.string.last_days, days)) { onChange(filter.copy(from = today.minusDays(days - 1L), to = null)); close() }
            }
            MenuItem(stringResource(R.string.choose_dates)) { pickDates = true; close() }
        }
        if (!filter.copy(query = "").isEmpty) {
            TextButton(onClick = { onChange(CallFilter(filter.query)) }) { Text(stringResource(R.string.clear_filters)) }
        }
    }
    if (pickDates) DatesDialog({ pickDates = false }) { from, to -> onChange(filter.copy(from = from, to = to)) }
}

@Composable
private fun appName(app: String) = when (app) {
    CallFilter.SIM -> stringResource(R.string.sim_calls)
    "" -> stringResource(R.string.other_app)
    else -> app
}

private fun shortDates(from: LocalDate, to: LocalDate): String {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
    return if (from == to) from.format(format) else "${from.format(format)} – ${to.format(format)}"
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) = FilterChip(
    selected = on,
    onClick = onClick,
    label = { Text(text, Modifier.padding(vertical = 8.dp).widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    shape = CircleShape,
    border = null,
    colors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        labelColor = MaterialTheme.colorScheme.onSurface,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)

@Composable
private fun MenuChip(label: Int, value: String?, onClear: () -> Unit, items: @Composable ColumnScope.(close: () -> Unit) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    Chip(value ?: stringResource(label), value != null) { open = true }
    DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp), shape = RoundedCornerShape(20.dp)) {
        if (value != null) {
            MenuItem(stringResource(R.string.show_all)) {
                onClear()
                open = false
            }
        }
        items { open = false }
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(text, style = MaterialTheme.typography.bodyLarge) }, onClick = onClick)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatesDialog(onClose: () -> Unit, onPick: (LocalDate, LocalDate) -> Unit) {
    val state = rememberDateRangePickerState()
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val from = LocalDate.ofEpochDay(state.selectedStartDateMillis!! / 86_400_000)
                    onPick(from, state.selectedEndDateMillis?.let { LocalDate.ofEpochDay(it / 86_400_000) } ?: from)
                    onClose()
                },
            ) { Text(stringResource(R.string.show)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    ) {
        DateRangePicker(state, Modifier.weight(1f), title = null, showModeToggle = false)
    }
}

@Composable
private fun RecordingList(recordings: List<Recording>, counted: Boolean, onOpen: (Recording) -> Unit) {
    val zone = ZoneId.systemDefault()
    val days = remember(recordings) { recordings.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() } }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 24.dp)) {
        if (counted) {
            item(key = "count") {
                Text(
                    pluralStringResource(R.plurals.calls_saved, recordings.size, recordings.size),
                    Modifier.padding(horizontal = Edge),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        days.forEach { (day, calls) ->
            item(key = day.toString()) {
                Text(
                    dayTitle(day),
                    Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(calls, key = { it.id }) { RecordingRow(it) { onOpen(it) } }
        }
    }
}

@Composable
private fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    }
}

@Composable
private fun RecordingRow(recording: Recording, onClick: () -> Unit) {
    val time = DateUtils.formatDateTime(LocalContext.current, recording.startedAt, DateUtils.FORMAT_SHOW_TIME)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Edge, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(recording.name, if (recording.app != null) R.drawable.ic_app_call else R.drawable.ic_person)
        Column(Modifier.weight(1f)) {
            Text(
                recording.title(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.call_details, recording.kind(), time),
                style = MaterialTheme.typography.bodyMedium,
                color = quiet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (recording.heard) {
                SoundWave(
                    recording.bars, bars = 13,
                    played = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    modifier = Modifier.width(58.dp).height(22.dp),
                )
            } else {
                Text(stringResource(R.string.silent), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                if (recording.starred) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.starred), Modifier.size(14.dp), tint = quiet)
                if (recording.syncedAt != null) Icon(painterResource(R.drawable.ic_cloud), stringResource(R.string.in_cloud), Modifier.size(14.dp), tint = quiet)
                Text(formatDuration(recording.durationMs), style = MaterialTheme.typography.labelMedium, color = quiet)
            }
        }
    }
}

@Composable
fun SearchField(query: String, modifier: Modifier = Modifier, hint: Int = R.string.search, onChange: (String) -> Unit) = TextField(
    value = query,
    onValueChange = onChange,
    modifier = modifier.fillMaxWidth().padding(start = Edge, end = Edge, bottom = 12.dp),
    placeholder = { Text(stringResource(hint)) },
    leadingIcon = { AppIcon(R.drawable.ic_search, null) },
    trailingIcon = {
        if (query.isNotEmpty()) {
            IconButton(onClick = { onChange("") }) { AppIcon(R.drawable.ic_close, stringResource(R.string.clear_search)) }
        }
    },
    singleLine = true,
    shape = CircleShape,
    colors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    ),
)

@Composable
private fun Banner(text: String, button: Int, onClick: () -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.primaryContainer,
) {
    Row(
        Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Button(onClick = onClick) { Text(stringResource(button)) }
    }
}

/** The call being recorded right now, with its sound as it comes in. */
@Composable
private fun LivePanel(since: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val levels = remember(since) { mutableStateListOf<Int>().apply { addAll(List(40) { 0 }) } }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            levels.removeAt(0)
            levels.add(CallRecorder.level)
            delay(100)
        }
    }
    Surface(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        shape = RoundedCornerShape(28.dp),
        color = Brand.Bottle,
        contentColor = Color.White,
    ) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
            Text(stringResource(R.string.recording_now), style = MaterialTheme.typography.bodyMedium, color = Brand.Mist)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(formatDuration((now - since).coerceAtLeast(0)), style = MaterialTheme.typography.headlineMedium)
                SoundWave(levels, bars = 40, played = Brand.Red, modifier = Modifier.weight(1f).height(44.dp))
            }
        }
    }
}

@Composable
private fun Empty() = Column(
    Modifier.fillMaxSize().padding(horizontal = 40.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Mark(Modifier.padding(bottom = 20.dp).size(96.dp, 88.dp))
    Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(
        stringResource(R.string.empty_text),
        Modifier.padding(bottom = 96.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
