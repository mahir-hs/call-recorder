package dev.opencallrecorder.ui

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.CallNames
import dev.opencallrecorder.R
import dev.opencallrecorder.audio.Levels
import dev.opencallrecorder.audio.M4a
import dev.opencallrecorder.data.Bookmark
import dev.opencallrecorder.data.PhoneFolder
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.data.Store
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val speeds = listOf(1f, 1.5f, 2f, 0.5f)

/** Always bottle green, in light and dark mode: the recording is the one thing to look at. */
@Composable
fun PlayerScreen(recording: Recording, onBack: () -> Unit) {
    val context = LocalContext.current
    val title = recording.title()
    var part by remember(recording.id) { mutableStateOf<IntRange?>(null) }
    LightStatusIcons()

    Column(Modifier.fillMaxSize().background(Brand.Bottle)) {
        PlayerBar(recording, title, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = Edge)) {
                Text(
                    title,
                    Modifier.padding(top = 12.dp),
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
                if (recording.app != null && recording.name == null && !CallNames.isAllowed(context)) {
                    TextButton(onClick = { runCatching { context.startActivity(CallNames.settings(context)) } }, contentPadding = PaddingValues(vertical = 8.dp)) {
                        Text(stringResource(R.string.show_names), color = Brand.Sky)
                    }
                }
            }
            Playback(recording, title, part) { part = it }
        }
        // Trimming needs the room, with the wave still in view.
        if (part == null) BothVoices(recording) else Spacer(Modifier.navigationBarsPadding())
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
    var rename by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null) scope.launch { copyTo(context, recording.file, uri) }
    }

    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
        PlainButton(R.drawable.ic_back, R.string.back, onClick = onBack)
        Spacer(Modifier.weight(1f))
        PlainButton(
            if (recording.starred) R.drawable.ic_star else R.drawable.ic_star_outline,
            if (recording.starred) R.string.remove_star else R.string.add_star,
        ) { Store.setStarred(recording, !recording.starred) }
        PlainButton(R.drawable.ic_share, R.string.share) { share(context, recording.file, PhoneFolder.fileName(title, recording.startedAt)) }
        Box {
            PlainButton(R.drawable.ic_more, R.string.more) { menu = true }
            DropdownMenu(menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(20.dp)) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename), style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        menu = false
                        rename = true
                    },
                )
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

    if (rename) {
        TextDialog(
            stringResource(R.string.rename), recording.name.orEmpty(), R.string.rename_hint,
            onClose = { rename = false },
        ) { Store.rename(recording, it) }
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

/** Plays one recording. [stopAt] ends the preview of a part. */
private class Sound(private val player: MediaPlayer, val length: Int) {
    var playing by mutableStateOf(false)
        private set
    var position by mutableIntStateOf(0)
    var dragging by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)
        private set
    var stopAt by mutableStateOf<Int?>(null)

    init {
        player.setOnCompletionListener {
            playing = false
            go(0)
        }
    }

    fun play() {
        player.start()
        player.playbackParams = player.playbackParams.setSpeed(speed)
        playing = true
    }

    fun pause() {
        if (playing) player.pause()
        playing = false
        stopAt = null
    }

    fun go(to: Int) {
        position = to.coerceIn(0, length)
        player.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun changeSpeed() {
        speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
        // Setting it on a paused player would start it.
        if (playing) player.playbackParams = player.playbackParams.setSpeed(speed)
    }

    fun follow() {
        position = player.currentPosition
        stopAt?.let { if (position >= it) pause() }
    }

    fun close() = player.release()
}

@Composable
private fun Playback(recording: Recording, title: String, part: IntRange?, onPart: (IntRange?) -> Unit) {
    val sound = remember(recording.id) {
        val player = MediaPlayer()
        runCatching {
            player.setDataSource(recording.file.path)
            player.prepare()
            Sound(player, player.duration.coerceAtLeast(1))
        }.onFailure { player.release() }.getOrNull()
    }
    if (sound == null) {
        Text(stringResource(R.string.cannot_play), Modifier.padding(Edge), style = MaterialTheme.typography.bodyLarge, color = Color.White)
        return
    }
    DisposableEffect(sound) { onDispose { sound.close() } }
    LifecycleStartEffect(sound) { onStopOrDispose { sound.pause() } }
    LaunchedEffect(sound.playing, sound.dragging) {
        while (sound.playing && !sound.dragging) {
            sound.follow()
            delay(16)
        }
    }

    val levels by produceState(WaveLevels(ByteArray(0), recording.bars, sound.length), recording.id) {
        withContext(Dispatchers.IO) {
            runCatching {
                value = WaveLevels(Levels.load(recording.file) { value = WaveLevels(it, recording.bars, sound.length) }, recording.bars, sound.length)
            }
        }
    }
    var span by rememberSaveable(recording.id) { mutableFloatStateOf(firstSpan(sound.length)) }
    var bookmark by remember { mutableStateOf<Bookmark?>(null) }
    var editNote by remember { mutableStateOf(false) }

    PreciseWave(
        levels, sound.length, sound.position, span,
        marks = recording.bookmarks.map { it.atMs },
        part = part,
        onZoom = { span = zoomed(span, it, sound.length) },
        onMove = {
            sound.dragging = true
            sound.position = it
        },
        onMoved = {
            sound.go(sound.position)
            sound.dragging = false
        },
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp).height(196.dp).clearAndSetSemantics {}, // The overview below is the one for screen readers.
    )

    Column(Modifier.padding(horizontal = Edge)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(formatPrecise(sound.position), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Color.White)
            PlainButton(R.drawable.ic_remove, R.string.zoom_out, 20) { span = zoomed(span, 0.5f, sound.length) }
            PlainButton(R.drawable.ic_add, R.string.zoom_in, 20) { span = zoomed(span, 2f, sound.length) }
        }
        Overview(recording, sound)
        Controls(sound)

        if (part != null) {
            PartPanel(recording, title, sound, part, onChange = onPart, onClose = { onPart(null) })
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(R.drawable.ic_bookmark, R.string.bookmark) {
                    sound.pause()
                    bookmark = Bookmark(sound.position, "")
                }
                Action(R.drawable.ic_note, if (recording.note == null) R.string.add_note else R.string.edit_note) { editNote = true }
                Action(R.drawable.ic_cut, R.string.trim) {
                    sound.pause()
                    val start = sound.position.coerceAtMost((sound.length - 1000).coerceAtLeast(0))
                    onPart(start..(start + 15_000).coerceAtMost(sound.length))
                }
            }
            recording.note?.let {
                Text(
                    it,
                    Modifier.fillMaxWidth().clickable { editNote = true }.padding(vertical = 16.dp),
                    style = MaterialTheme.typography.bodyLarge, color = Color.White,
                )
            }
            recording.bookmarks.forEach { mark ->
                Row(
                    Modifier.fillMaxWidth().clickable { sound.go(mark.atMs) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(formatPrecise(mark.atMs), style = MaterialTheme.typography.labelLarge, color = Brand.Sky)
                    Text(
                        mark.text.ifEmpty { stringResource(R.string.bookmark) }, Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge, color = Color.White,
                    )
                    PlainButton(R.drawable.ic_note, R.string.edit_bookmark, 18) { bookmark = mark }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    bookmark?.let { mark ->
        val others = recording.bookmarks - mark
        TextDialog(
            stringResource(R.string.bookmark_at, formatPrecise(mark.atMs)), mark.text, R.string.bookmark_hint,
            onDelete = if (mark in recording.bookmarks) ({ Store.setBookmarks(recording, others) }) else null,
            onClose = { bookmark = null },
        ) { Store.setBookmarks(recording, others + mark.copy(text = it.trim())) }
    }
    if (editNote) {
        TextDialog(
            stringResource(R.string.note), recording.note.orEmpty(), R.string.note_hint, lines = 4,
            onClose = { editNote = false },
        ) { Store.setNote(recording, it) }
    }
}

/** The whole call at once, for big jumps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Overview(recording: Recording, sound: Sound) {
    val label = stringResource(R.string.position)
    val length = sound.length.toFloat()
    Slider(
        value = sound.position.toFloat().coerceIn(0f, length),
        onValueChange = {
            sound.dragging = true
            sound.position = it.toInt()
        },
        onValueChangeFinished = {
            sound.go(sound.position)
            sound.dragging = false
        },
        valueRange = 0f..length,
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = label
            stateDescription = formatDuration(sound.position.toLong())
        },
        thumb = { Spacer(Modifier.size(1.dp, 36.dp)) },
        track = {
            SoundWave(
                recording.bars, bars = 72,
                played = Color.White.copy(alpha = 0.75f),
                ahead = Color.White.copy(alpha = 0.25f),
                progress = sound.position / length,
                playhead = Brand.Red,
                modifier = Modifier.fillMaxWidth().height(36.dp),
            )
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatDuration(0), style = MaterialTheme.typography.labelMedium, color = Brand.Mist)
        Text(formatDuration(sound.length.toLong()), style = MaterialTheme.typography.labelMedium, color = Brand.Mist)
    }
}

@Composable
private fun Controls(sound: Sound) = Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        PlainButton(R.drawable.ic_rewind, R.string.back_ten, 30) { sound.go(sound.position - 10_000) }
        FilledIconButton(
            onClick = { if (sound.playing) sound.pause() else sound.play() },
            modifier = Modifier.size(80.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Brand.Bottle),
        ) {
            Icon(
                painterResource(if (sound.playing) R.drawable.ic_pause else R.drawable.ic_play),
                stringResource(if (sound.playing) R.string.pause else R.string.play),
                Modifier.size(38.dp),
            )
        }
        PlainButton(R.drawable.ic_forward, R.string.forward_ten, 30) { sound.go(sound.position + 10_000) }
    }
    val label = stringResource(R.string.speed)
    TextButton(onClick = sound::changeSpeed, modifier = Modifier.align(Alignment.CenterEnd).semantics { contentDescription = label }) {
        val speed = sound.speed
        Text("${if (speed % 1 == 0f) speed.toInt() else speed}×", style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

@Composable
private fun Action(icon: Int, label: Int, onClick: () -> Unit) = TextButton(onClick, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
    Icon(painterResource(icon), null, Modifier.size(18.dp), tint = Color.White)
    Text(stringResource(label), Modifier.padding(start = 8.dp), color = Color.White)
}

/** Picks a part with the red line, which is far more exact than dragging its ends with a finger. */
@Composable
private fun PartPanel(recording: Recording, title: String, sound: Sound, part: IntRange, onChange: (IntRange) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = PhoneFolder.fileName(stringResource(R.string.part_name, title), recording.startedAt)
    fun make(then: (File) -> Unit) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val folder = File(context.cacheDir, "parts").apply { mkdirs() }
                    // Another app may still be reading the last one it was given.
                    folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.deleteRecursively() }
                    // Its own folder, so that the file keeps a readable name.
                    val own = File(folder, System.nanoTime().toString()).apply { mkdirs() }
                    File(own, name).also { M4a.cut(recording.file, it, part.first, part.last) }
                }.getOrNull()
            }
            if (file == null) Toast.makeText(context, R.string.part_failed, Toast.LENGTH_SHORT).show() else then(file)
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null) make { scope.launch { copyTo(context, it, uri) } }
    }

    Surface(Modifier.fillMaxWidth().padding(top = 4.dp), shape = RoundedCornerShape(24.dp), color = Color.White.copy(alpha = 0.10f), contentColor = Color.White) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.trim_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                PlainButton(R.drawable.ic_close, R.string.close, 20, onClose)
            }
            Text(stringResource(R.string.trim_help), style = MaterialTheme.typography.bodyMedium, color = Brand.Mist)
            // The shortest part is half a second.
            Row(Modifier.padding(top = 12.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                End(R.string.part_start, part.first, Modifier.weight(1f), { sound.go(part.first) }) {
                    val start = sound.position.coerceIn(0, (sound.length - 500).coerceAtLeast(0))
                    onChange(start..maxOf(part.last, start + 500).coerceAtMost(sound.length))
                }
                End(R.string.part_end, part.last, Modifier.weight(1f), { sound.go(part.last) }) {
                    val end = sound.position.coerceAtLeast(500).coerceAtMost(sound.length)
                    onChange(minOf(part.first, end - 500).coerceAtLeast(0)..end)
                }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    sound.pause()
                    sound.go(part.first)
                    sound.stopAt = part.last
                    sound.play()
                }) { Text(stringResource(R.string.listen), color = Color.White) }
                TextButton(onClick = { save.launch(name) }) { Text(stringResource(R.string.save), color = Color.White) }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { make { share(context, it, name) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Brand.Bottle),
                ) { Text(stringResource(R.string.share)) }
            }
        }
    }
}

/** Tapping the time goes there. */
@Composable
private fun End(label: Int, at: Int, modifier: Modifier, onShow: () -> Unit, onSet: () -> Unit) =
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClick = onShow).padding(start = 14.dp, top = 10.dp, bottom = 10.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = Brand.Mist)
            Text(formatPrecise(at), style = MaterialTheme.typography.titleMedium)
        }
        TextButton(onSet, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(stringResource(R.string.set_here), color = Color.White) }
    }

@Composable
private fun TextDialog(
    title: String, text: String, hint: Int, lines: Int = 1, onDelete: (() -> Unit)? = null, onClose: () -> Unit, onSave: (String) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(text) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(stringResource(hint)) },
                minLines = lines, maxLines = lines.coerceAtLeast(3), shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(value)
                onClose()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = {
                        onDelete()
                        onClose()
                    }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** The app cannot tell by itself whether the other person was caught, so the user's answer picks the microphone mode. */
@Composable
private fun BothVoices(recording: Recording) {
    if (recording.source < 0) return Spacer(Modifier.navigationBarsPadding())
    // An answer from an earlier visit is no longer news.
    val answered = remember(recording.id) { recording.bothVoices != null }
    if (answered) return Spacer(Modifier.navigationBarsPadding())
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

private suspend fun copyTo(context: Context, file: File, target: Uri) {
    val saved = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openOutputStream(target)!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
    }
    Toast.makeText(context, if (saved) R.string.copy_saved else R.string.copy_failed, Toast.LENGTH_SHORT).show()
}

private fun share(context: Context, file: File, name: String) {
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file, name)
    val send = Intent(Intent.ACTION_SEND)
        .setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}
