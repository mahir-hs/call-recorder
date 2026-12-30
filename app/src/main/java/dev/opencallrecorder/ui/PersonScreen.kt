package dev.opencallrecorder.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.opencallrecorder.R
import dev.opencallrecorder.data.CallFilter
import dev.opencallrecorder.data.Recording

/** Everything with one person: how much you talked, what you noted down, and every call. [calls] is not empty, newest first. */
@Composable
fun PersonScreen(person: String, calls: List<Recording>, onBack: () -> Unit, onOpen: (Recording, Int) -> Unit) {
    var filter by rememberSaveable(stateSaver = filterSaver) { mutableStateOf(CallFilter()) }
    val shown = remember(calls, filter) { calls.filter { filter.fits(it) } }
    val days = remember(shown) { byDay(shown) }
    val notes = remember(calls) {
        calls.flatMap { call -> listOfNotNull(call.note?.let { Triple(call, 0, it) }) + call.bookmarks.filter { it.text.isNotEmpty() }.map { Triple(call, it.atMs, it.text) } }
    }
    LightStatusIcons()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "person") { Head(person, calls, onBack) }
        if (notes.isNotEmpty()) item(key = "notes") {
            Column(Modifier.animateItem()) {
                Header(R.string.notes)
                Group {
                    notes.forEach { (call, at, text) -> NoteRow(call, at, text) { onOpen(call, at) } }
                }
            }
        }
        item(key = "filters") { Box(Modifier.padding(top = 14.dp)) { Filters(calls, filter) { filter = it } } }
        byDay(days, calls.any { it.syncedAt != null || it.backedUpAt != null }) { onOpen(it, 0) }
    }
}

@Composable
private fun Head(person: String, calls: List<Recording>, onBack: () -> Unit) {
    val context = LocalContext.current
    val latest = calls.first()
    val tone = latest.tone
    val soft = lerp(tone.glow, Color.White, 0.45f)
    val number = calls.firstNotNullOfOrNull { it.number }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp)).background(tone.deep)) {
        Box(Modifier.matchParentSize()) { Glow(tone, latest.bars) { null } }
        Column(Modifier.statusBarsPadding().fillMaxWidth().padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) { PlainButton(R.drawable.ic_back, R.string.back, onClick = onBack) }
            VoiceMark(latest, 112.dp, Modifier.flies("person$person"))
            Text(
                latest.caller ?: person, Modifier.padding(start = Edge, end = Edge, top = 16.dp),
                style = MaterialTheme.typography.headlineMedium, color = Color.White, textAlign = TextAlign.Center,
            )
            if (number != null && latest.caller != null) Text(number, style = MaterialTheme.typography.bodyMedium, color = soft)
            Text(
                stringResource(R.string.talked, pluralStringResource(R.plurals.recordings_count, calls.size, calls.size), formatDuration(calls.sumOf { it.durationMs })),
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = soft,
            )
            if (number != null) {
                Button(
                    // Opens the dialler with the number filled in. It does not call by itself.
                    { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) } },
                    Modifier.padding(top = 18.dp), colors = ButtonDefaults.buttonColors(Color.White, tone.deep), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_phone), null, Modifier.padding(end = 10.dp).size(20.dp))
                    Text(stringResource(R.string.call_person))
                }
            }
        }
    }
}

@Composable
private fun NoteRow(call: Recording, at: Int, text: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Icon(painterResource(if (at > 0) R.drawable.ic_bookmark else R.drawable.ic_note), null, Modifier.padding(top = 3.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    val day = DateUtils.formatDateTime(LocalContext.current, call.startedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    TwoLines(text, if (at > 0) stringResource(R.string.call_details, day, formatDuration(at.toLong())) else day, Modifier.weight(1f))
}
