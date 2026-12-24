package dev.opencallrecorder.ui

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.R
import dev.opencallrecorder.data.PhoneFolder
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val speeds = listOf(1f, 1.5f, 2f)

/** Always bottle green, in light and dark mode: the recording is the one thing to look at. */
@Composable
fun PlayerScreen(recording: Recording, onBack: () -> Unit) {
    val context = LocalContext.current
    val title = recording.title()
    LightStatusIcons()

    Column(Modifier.fillMaxSize().background(Brand.Bottle)) {
        PlayerBar(recording, title, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.padding(horizontal = Edge)) {
                Text(
                    title,
                    Modifier.padding(top = 20.dp),
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val time = DateUtils.formatDateTime(
                    context, recording.startedAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
                )
                if (recording.name != null && recording.number != null) {
                    Text(recording.number, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge, color = Color.White)
                }
                Text(
                    stringResource(R.string.call_details, recording.kind(), time),
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Brand.Mist,
                )
            }
            Playback(recording)
        }
        BothVoices(recording)
    }
}

/** White clock and battery icons while the green screen is open. */
@Composable
private fun LightStatusIcons() {
    val window = LocalActivity.current?.window ?: return
    val dark = LocalDark.current
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = false
        onDispose { bars.isAppearanceLightStatusBars = !dark }
    }
}

@Composable
private fun PlayerBar(recording: Recording, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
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

    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
        PlainButton(R.drawable.ic_back, R.string.back, onClick = onBack)
        Spacer(Modifier.weight(1f))
        PlainButton(R.drawable.ic_share, R.string.share) { share(context, recording, title) }
        Box {
            PlainButton(R.drawable.ic_more, R.string.more) { menu = true }
            DropdownMenu(menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(20.dp)) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.save_copy), style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        menu = false
                        saveCopy.launch(PhoneFolder.fileName(title, recording.startedAt))
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.delete), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                    },
                    onClick = {
                        menu = false
                        confirmDelete = true
                    },
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.delete_text), style = MaterialTheme.typography.bodyLarge) },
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
private fun PlainButton(icon: Int, label: Int, size: Int = 24, onClick: () -> Unit) = IconButton(onClick) {
    Icon(painterResource(icon), stringResource(label), Modifier.size(size.dp), tint = Color.White)
}

@OptIn(ExperimentalMaterial3Api::class)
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
        Text(stringResource(R.string.cannot_play), Modifier.padding(Edge), style = MaterialTheme.typography.bodyLarge, color = Color.White)
        return
    }

    var playing by remember(player) { mutableStateOf(false) }
    var position by remember(player) { mutableIntStateOf(0) }
    var dragging by remember(player) { mutableStateOf(false) }
    var speed by remember(player) { mutableFloatStateOf(1f) }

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
            delay(33)
        }
    }
    val grown = remember(player) { Animatable(0f) }
    LaunchedEffect(player) { grown.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }

    fun jump(by: Int) {
        position = (position + by).coerceIn(0, recording.durationMs.toInt())
        player.seekTo(position)
    }

    val length = recording.durationMs.toFloat().coerceAtLeast(1f)
    val positionLabel = stringResource(R.string.position)
    Column(Modifier.padding(horizontal = Edge)) {
        // The waveform is the seek bar.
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
            modifier = Modifier.fillMaxWidth().padding(top = 32.dp).semantics {
                contentDescription = positionLabel
                stateDescription = formatDuration(position.toLong())
            },
            thumb = { Spacer(Modifier.size(1.dp, 176.dp)) },
            track = {
                SoundWave(
                    recording.bars, bars = 48,
                    played = Color.White,
                    ahead = Color.White.copy(alpha = 0.28f),
                    progress = position / length,
                    playhead = Brand.Red,
                    grown = grown.value,
                    modifier = Modifier.fillMaxWidth().height(176.dp),
                )
            },
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(position.toLong()), style = MaterialTheme.typography.labelLarge, color = Color.White)
            Text(formatDuration(recording.durationMs), style = MaterialTheme.typography.labelLarge, color = Brand.Mist)
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                PlainButton(R.drawable.ic_rewind, R.string.back_ten, 30) { jump(-10_000) }
                FilledIconButton(
                    onClick = {
                        if (playing) {
                            player.pause()
                        } else {
                            player.start()
                            player.playbackParams = player.playbackParams.setSpeed(speed)
                        }
                        playing = !playing
                    },
                    modifier = Modifier.size(84.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Brand.Bottle),
                ) {
                    Icon(
                        painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                        stringResource(if (playing) R.string.pause else R.string.play),
                        Modifier.size(38.dp),
                    )
                }
                PlainButton(R.drawable.ic_forward, R.string.forward_ten, 30) { jump(10_000) }
            }
            val speedLabel = stringResource(R.string.speed)
            TextButton(
                onClick = {
                    speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                    // Setting it on a paused player would start it.
                    if (playing) player.playbackParams = player.playbackParams.setSpeed(speed)
                },
                modifier = Modifier.align(Alignment.CenterEnd).semantics { contentDescription = speedLabel },
            ) {
                Text("${if (speed % 1 == 0f) speed.toInt() else speed}×", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
    }
}

/** The app cannot tell by itself whether the other person was caught, so the user's answer picks the microphone mode. */
@Composable
private fun BothVoices(recording: Recording) {
    if (recording.source < 0) return Spacer(Modifier.navigationBarsPadding())
    val next = Prefs.sourceAfter(recording.source)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = Edge, vertical = 24.dp)) {
            when (recording.bothVoices) {
                null -> {
                    Text(stringResource(R.string.both_question), style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val quiet = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Button(onClick = {
                            Prefs.source = recording.source
                            Store.answerBothVoices(recording, true)
                        }, Modifier.weight(1f).height(52.dp)) { Text(stringResource(R.string.yes)) }
                        Button(onClick = {
                            Prefs.source = next
                            Store.answerBothVoices(recording, false)
                        }, Modifier.weight(1f).height(52.dp), colors = quiet) { Text(stringResource(R.string.no)) }
                    }
                }
                true -> Answer(R.string.both_yes)
                false -> Answer(if (next != null) R.string.both_next else R.string.both_none)
            }
        }
    }
}

@Composable
private fun Answer(text: Int) =
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun share(context: Context, recording: Recording, title: String) {
    val uri = FileProvider.getUriForFile(
        context, "${BuildConfig.APPLICATION_ID}.files", recording.file, PhoneFolder.fileName(title, recording.startedAt),
    )
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}
