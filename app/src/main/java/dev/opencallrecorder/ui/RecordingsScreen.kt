package dev.opencallrecorder.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.CallService
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Recording
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingsScreen(
    recordings: List<Recording>?,
    onOpen: (Recording) -> Unit,
    onSettings: () -> Unit,
    onSetup: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val ready = rememberSetupState().ready
    val recordingSince by CallService.recordingSince.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recordings)) },
                actions = {
                    IconButton(onClick = onSettings) { AppIcon(R.drawable.ic_settings, stringResource(R.string.settings)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!ready) SetupBanner(onSetup)
            recordingSince?.let { LiveBanner(it) }

            when {
                recordings == null -> Unit
                recordings.isEmpty() -> Message(stringResource(R.string.empty_title), stringResource(R.string.empty_text))
                else -> {
                    SearchField(query) { query = it }
                    val shown = remember(recordings, query) { recordings.filter { it.matches(query) } }
                    if (shown.isEmpty()) {
                        Message(null, stringResource(R.string.no_matches, query.trim()))
                    } else {
                        RecordingList(shown, onOpen)
                    }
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
private fun RecordingList(recordings: List<Recording>, onOpen: (Recording) -> Unit) {
    val zone = ZoneId.systemDefault()
    val days = remember(recordings) { recordings.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() } }
    LazyColumn(Modifier.fillMaxSize()) {
        days.forEach { (day, calls) ->
            item(key = day.toString()) {
                Text(
                    dayTitle(day),
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val direction = recording.kind()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(
                when {
                    recording.app != null -> R.drawable.ic_app_call
                    recording.incoming -> R.drawable.ic_incoming
                    else -> R.drawable.ic_outgoing
                },
            ),
            contentDescription = null,
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f)) {
            Text(
                recording.title(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.call_details, direction, time),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatDuration(recording.durationMs), style = MaterialTheme.typography.bodyMedium)
            if (!recording.heard) {
                Text(
                    stringResource(R.string.silent),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
fun SearchField(query: String, hint: Int = R.string.search, onChange: (String) -> Unit) = TextField(
    value = query,
    onValueChange = onChange,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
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
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    ),
)

@Composable
private fun SetupBanner(onSetup: () -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.primaryContainer,
) {
    Row(
        Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.setup_needed), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onSetup) { Text(stringResource(R.string.finish_setup)) }
    }
}

@Composable
private fun LiveBanner(since: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_record), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
        Text(stringResource(R.string.recording_now), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(formatDuration((now - since).coerceAtLeast(0)), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Message(title: String?, text: String) = Column(
    Modifier.fillMaxSize().padding(40.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    if (title != null) Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
