package dev.opencallrecorder.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import dev.opencallrecorder.data.Recording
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
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val ready = rememberSetupState().ready
    val recordingSince by CallService.recordingSince.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.recordings)) {
            if (!recordings.isNullOrEmpty()) {
                IconButton(onClick = {
                    searching = !searching
                    query = ""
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
            SearchField(query, Modifier.focusRequester(focus)) { query = it }
        }
        if (!ready) SetupBanner(onSetup)
        recordingSince?.let { LivePanel(it) }

        when {
            recordings == null -> Unit
            recordings.isEmpty() -> Empty()
            else -> {
                val shown = remember(recordings, query) { recordings.filter { it.matches(query) } }
                if (shown.isEmpty()) {
                    Text(
                        stringResource(R.string.no_matches, query.trim()),
                        Modifier.padding(horizontal = Edge, vertical = 32.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    RecordingList(shown, counted = query.isBlank(), onOpen)
                }
            }
        }
    }
}

private fun Recording.matches(query: String): Boolean {
    val text = query.trim()
    if (text.isEmpty() || listOfNotNull(name, app).any { it.contains(text, ignoreCase = true) }) return true
    val digits = text.filter { it.isDigit() }
    return digits.isNotEmpty() && number?.filter { it.isDigit() }?.contains(digits) == true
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
            Text(formatDuration(recording.durationMs), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium, color = quiet)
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
private fun SetupBanner(onSetup: () -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.primaryContainer,
) {
    Row(
        Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.setup_needed), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Button(onClick = onSetup) { Text(stringResource(R.string.finish_setup)) }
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
