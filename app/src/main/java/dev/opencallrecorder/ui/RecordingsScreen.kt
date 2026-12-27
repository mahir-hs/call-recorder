package dev.opencallrecorder.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.launch

/** The three tabs, under one floating bar. */
@Composable
fun HomeScreen(
    recordings: List<Recording>?,
    tab: Tab,
    onTab: (Tab) -> Unit,
    onOpen: (Recording) -> Unit,
    onSetup: () -> Unit,
    onPeople: () -> Unit,
    onSync: () -> Unit,
    onUpdate: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable(stateSaver = filterSaver) { mutableStateOf(CallFilter()) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    BackHandler(tab != Tab.CALLS) { onTab(Tab.CALLS) }
    BackHandler(!filter.isEmpty) { filter = CallFilter() }
    BackHandler(query != null) { query = null }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            tab == Tab.SETTINGS,
            transitionSpec = {
                val way = if (targetState) 1 else -1
                fadeIn(Springs.calm()) + slideInHorizontally(Springs.calm()) { way * it / 8 } togetherWith fadeOut(Springs.quick())
            },
            label = "tab",
        ) { settings ->
            if (settings) {
                SettingsScreen(recordings.orEmpty().sumOf { it.file.length() }, onPeople, onSetup, onSync, onUpdate)
            } else {
                Calls(recordings, tab == Tab.STARRED, filter, { filter = it }, query.orEmpty(), list, onOpen, onSetup, onUpdate)
            }
        }
        // The list fades out beneath the clock and the bar instead of being cut off.
        val back = MaterialTheme.colorScheme.background
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Box(Modifier.fillMaxWidth().height(top + 10.dp).background(Brush.verticalGradient(0.6f to back, 1f to back.copy(alpha = 0f))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(back.copy(alpha = 0f), back))))
        FloatingBar(
            tab,
            {
                if (it == tab) scope.launch { list.animateScrollToItem(0) }
                onTab(it)
            },
            query, { query = it }, canSearch = tab != Tab.SETTINGS && !recordings.isNullOrEmpty(),
            Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun Calls(
    recordings: List<Recording>?,
    starred: Boolean,
    filter: CallFilter,
    onFilter: (CallFilter) -> Unit,
    query: String,
    list: LazyListState,
    onOpen: (Recording) -> Unit,
    onSetup: () -> Unit,
    onUpdate: () -> Unit,
) {
    val update by Updates.state.collectAsStateWithLifecycle()
    val ready = rememberSetupState().ready
    val recordingSince by CallService.recordingSince.collectAsStateWithLifecycle()
    val all = recordings ?: return
    val shown = remember(all, filter, query, starred) {
        val now = filter.copy(query = query, starred = starred)
        all.filter { now.fits(it) }
    }
    val zone = ZoneId.systemDefault()
    val days = remember(shown) { shown.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() } }
    // Those spoken to last come first.
    val people = remember(all) { all.filter { it.person != null }.sortedByDescending { it.startedAt }.distinctBy { it.person } }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = bottom + UnderBar)) {
        item(key = "title") {
            Column(Modifier.statusBarsPadding().padding(start = Edge, end = Edge, top = 28.dp, bottom = 14.dp)) {
                AnimatedContent(starred, transitionSpec = { fadeIn(Springs.calm()) togetherWith fadeOut(Springs.quick()) }, label = "title") {
                    Text(stringResource(if (it) R.string.starred else R.string.calls), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                }
                if (ready && recordingSince == null) Ready()
            }
        }
        if (!ready) item(key = "setup") { Banner(stringResource(R.string.setup_needed), R.string.finish_setup, onSetup) }
        recordingSince?.let { since -> item(key = "live") { LivePanel(since, Modifier.animateItem()) } }
        (update as? UpdateState.Available)?.let {
            item(key = "update") { Banner(stringResource(R.string.update_available, it.release.version), R.string.update_view, onUpdate) }
        }
        if (all.isEmpty()) {
            item(key = "empty") { Empty(R.string.empty_title, R.string.empty_text, Modifier.fillParentMaxHeight(0.6f)) }
            return@LazyColumn
        }
        if (people.size > 1) item(key = "people") { Faces(people, filter.person) { onFilter(filter.copy(person = it)) } }
        item(key = "filters") { Filters(all, filter, onFilter) }
        if (shown.isEmpty()) {
            val none = starred && filter.isEmpty && query.isEmpty()
            item(key = "none") {
                Empty(if (none) R.string.no_stars else R.string.no_matches, if (none) R.string.no_stars_text else R.string.no_matches_text, Modifier.fillParentMaxHeight(0.45f))
            }
        }
        days.forEach { (day, calls) ->
            item(key = day.toString()) {
                Text(
                    dayTitle(day),
                    Modifier.animateItem().padding(start = Edge, end = Edge, top = 22.dp, bottom = 10.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(calls, key = { _, it -> it.id }) { i, it ->
                CallCard(it, first = i == 0, last = i == calls.lastIndex, Modifier.animateItem()) { onOpen(it) }
            }
        }
    }
}

/** The one thing to know at a glance: the next call will be recorded. */
@Composable
private fun Ready() {
    // A few beats on arrival. Going on forever would only use up the battery.
    val beat = remember { Animatable(0f) }
    LaunchedEffect(Unit) { beat.animateTo(3f, tween(4500, easing = LinearEasing)) }
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(16.dp).drawBehind {
                val pulse = if (beat.value < 3f) beat.value % 1 else 1f
                drawCircle(Brand.Live.copy(alpha = 0.45f * (1 - pulse)), 4.dp.toPx() + 5.dp.toPx() * pulse)
                drawCircle(Brand.Live, 4.dp.toPx())
            },
        )
        Text(stringResource(R.string.ready), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Tap a face to see only that person's calls, and again to see everyone's. */
@Composable
private fun Faces(people: List<Recording>, chosen: String?, onChoose: (String?) -> Unit) = LazyRow(
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
) {
    items(people, key = { it.person!! }) { latest ->
        val person = latest.person!!
        val on = person == chosen
        val touch = remember { MutableInteractionSource() }
        val size by animateDpAsState(if (on) 72.dp else 62.dp, Springs.bouncy(), label = "face")
        val seen by animateFloatAsState(if (chosen == null || on) 1f else 0.4f, label = "seen")
        Column(
            Modifier.width(78.dp).gives(touch, 0.9f).graphicsLayer { alpha = seen }
                .selectable(on, touch, null, role = Role.Checkbox) { onChoose(if (on) null else person) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) { VoiceMark(latest.name, latest.bars, latest.symbol, size) }
            // The end of a number tells more than its country code.
            Text(latest.name?.substringBefore(' ') ?: ("…" + person.takeLast(4)), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val apps = remember(recordings) { recordings.map { it.app ?: CallFilter.SIM }.distinct().sortedWith(compareBy({ it != CallFilter.SIM }, { it.isEmpty() }, { it })) }
    val today = LocalDate.now()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
private fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    }
}

/** The calls of a day hold together as one block, with its outer corners rounder. */
@Composable
private fun CallCard(recording: Recording, first: Boolean, last: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val time = DateUtils.formatDateTime(LocalContext.current, recording.startedAt, DateUtils.FORMAT_SHOW_TIME)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val top by animateDpAsState(if (first || pressed) 28.dp else 8.dp, Springs.bouncy(), label = "corner")
    val foot by animateDpAsState(if (last || pressed) 28.dp else 8.dp, Springs.bouncy(), label = "corner")
    Surface(
        onClick,
        modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 3.dp).gives(touch, 0.98f).flies("card" + recording.id, 28.dp),
        shape = RoundedCornerShape(top.coerceAtLeast(0.dp), top.coerceAtLeast(0.dp), foot.coerceAtLeast(0.dp), foot.coerceAtLeast(0.dp)),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        interactionSource = touch,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 20.dp, top = 11.dp, bottom = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VoiceMark(recording.name, recording.bars, recording.symbol, 56.dp, Modifier.flies("face" + recording.id))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(recording.title(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (recording.starred) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.starred), Modifier.size(15.dp), tint = Color(0xFFE0A21B))
                }
                Text(
                    stringResource(R.string.call_details, recording.kind(), time),
                    style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!recording.heard) {
                    Text(stringResource(R.string.silent), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (recording.syncedAt != null) Icon(painterResource(R.drawable.ic_cloud), stringResource(R.string.in_cloud), Modifier.size(14.dp), tint = quiet)
                    Text(formatDuration(recording.durationMs), style = MaterialTheme.typography.labelMedium, color = quiet)
                }
            }
        }
    }
}

val Recording.symbol get() = if (app != null) R.drawable.ic_app_call else R.drawable.ic_phone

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
    shape = RoundedCornerShape(28.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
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
private fun LivePanel(since: Long, modifier: Modifier) {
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
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        shape = RoundedCornerShape(32.dp),
        color = Color(0xFF2A0F0A),
        contentColor = Color.White,
    ) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
            Text(stringResource(R.string.recording_now), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFC2B5))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(formatDuration((now - since).coerceAtLeast(0)), style = MaterialTheme.typography.headlineMedium)
                SoundWave(levels, bars = 40, played = Brand.Red, modifier = Modifier.weight(1f).height(44.dp))
            }
        }
    }
}

@Composable
private fun Empty(title: Int, text: Int, modifier: Modifier) = Column(
    modifier.fillMaxWidth().padding(horizontal = 40.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Mark(Modifier.padding(bottom = 16.dp).size(76.dp, 70.dp))
    Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}
