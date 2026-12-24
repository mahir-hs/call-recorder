package dev.opencallrecorder.ui

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlayerScreen(recording: Recording, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = recording.title()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)!!.use { out ->
                        recording.file.inputStream().use { it.copyTo(out) }
                    }
                }.isSuccess
            }
            Toast.makeText(context, if (saved) R.string.copy_saved else R.string.copy_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(topBar = { BackBar(title, onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            val direction = stringResource(if (recording.incoming) R.string.incoming else R.string.outgoing)
            val time = DateUtils.formatDateTime(
                context, recording.startedAt,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
            )
            Column {
                if (recording.name != null && recording.number != null) {
                    Text(recording.number, style = MaterialTheme.typography.bodyLarge)
                }
                Text(
                    stringResource(R.string.call_details, direction, time),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Playback(recording)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { share(context, recording, title) }) { Text(stringResource(R.string.share)) }
                OutlinedButton(onClick = { saveCopy.launch(recording.fileName(title)) }) {
                    Text(stringResource(R.string.save_copy))
                }
                TextButton(onClick = { confirmDelete = true }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }

            BothVoices(recording)
            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    Store.delete(recording)
                    onBack()
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun Playback(recording: Recording) {
    val player = remember(recording.id) {
        val player = MediaPlayer()
        runCatching {
            player.setDataSource(recording.file.path)
            player.prepare()
            player
        }.onFailure { player.release() }.getOrNull()
    }
    if (player == null) {
        Text(stringResource(R.string.cannot_play), color = MaterialTheme.colorScheme.error)
        return
    }

    var playing by remember(player) { mutableStateOf(false) }
    var position by remember(player) { mutableIntStateOf(0) }
    var dragging by remember(player) { mutableStateOf(false) }

    DisposableEffect(player) {
        player.setOnCompletionListener {
            playing = false
            position = 0
            it.seekTo(0)
        }
        onDispose { player.release() }
    }
    LifecycleStartEffect(player) {
        onStopOrDispose {
            if (playing) {
                player.pause()
                playing = false
            }
        }
    }
    LaunchedEffect(playing, dragging) {
        while (playing && !dragging) {
            position = player.currentPosition
            delay(50)
        }
    }

    val length = recording.durationMs.toFloat().coerceAtLeast(1f)
    val positionLabel = stringResource(R.string.position)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Bars(recording.bars, position / length)
            // The waveform is the seek bar: this slider sits on top of it with an invisible track.
            Slider(
                value = position.toFloat().coerceIn(0f, length),
                onValueChange = {
                    dragging = true
                    position = it.toInt()
                },
                onValueChangeFinished = {
                    player.seekTo(position)
                    dragging = false
                },
                valueRange = 0f..length,
                modifier = Modifier.fillMaxWidth().height(96.dp).semantics {
                    contentDescription = positionLabel
                    stateDescription = formatDuration(position.toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.error,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(position.toLong()), style = MaterialTheme.typography.bodyMedium)
            Text(formatDuration(recording.durationMs), style = MaterialTheme.typography.bodyMedium)
        }
        FilledIconButton(
            onClick = {
                if (playing) player.pause() else player.start()
                playing = !playing
            },
            modifier = Modifier.size(72.dp),
        ) {
            if (playing) AppIcon(R.drawable.ic_pause, stringResource(R.string.pause))
            else AppIcon(R.drawable.ic_play, stringResource(R.string.play))
        }
    }
}

@Composable
private fun Bars(bars: List<Int>, progress: Float) {
    val played = MaterialTheme.colorScheme.primary
    val ahead = MaterialTheme.colorScheme.outlineVariant
    // A recovered recording has no waveform, so draw an even line.
    val heights = bars.ifEmpty { List(72) { 0 } }
    Canvas(Modifier.fillMaxWidth().height(96.dp).padding(horizontal = 2.dp)) {
        val step = size.width / heights.size
        heights.forEachIndexed { i, level ->
            val x = step * (i + 0.5f)
            val half = (size.height / 2 * 0.9f * level / 255f).coerceAtLeast(1.dp.toPx())
            drawLine(
                color = if ((i + 0.5f) / heights.size <= progress) played else ahead,
                start = Offset(x, size.height / 2 - half),
                end = Offset(x, size.height / 2 + half),
                strokeWidth = step * 0.55f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** The app cannot tell by itself whether the other person was caught, so the user's answer picks the microphone mode. */
@Composable
private fun BothVoices(recording: Recording) {
    if (recording.source < 0) return
    val next = Prefs.sourceAfter(recording.source)
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (recording.bothVoices) {
                null -> {
                    Text(stringResource(R.string.both_question), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            Prefs.source = recording.source
                            Store.answerBothVoices(recording, true)
                        }) { Text(stringResource(R.string.yes)) }
                        OutlinedButton(onClick = {
                            Prefs.source = next
                            Store.answerBothVoices(recording, false)
                        }) { Text(stringResource(R.string.no)) }
                    }
                }
                true -> Text(stringResource(R.string.both_yes))
                false -> Text(stringResource(if (next != null) R.string.both_next else R.string.both_none))
            }
        }
    }
}

private fun Recording.fileName(title: String): String {
    val time = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date(startedAt))
    return "${title.replace(Regex("""[\\/:*?"<>|]"""), "_")} $time.m4a"
}

private fun share(context: Context, recording: Recording, title: String) {
    val uri = FileProvider.getUriForFile(
        context, "${BuildConfig.APPLICATION_ID}.files", recording.file, recording.fileName(title),
    )
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}
