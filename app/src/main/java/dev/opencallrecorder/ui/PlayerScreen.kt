package dev.opencallrecorder.ui

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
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
import dev.opencallrecorder.audio.Silence
import dev.opencallrecorder.data.Bookmark
import dev.opencallrecorder.data.PhoneFolder
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.data.Store
import dev.opencallrecorder.data.person
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val speeds = listOf(1f, 1.5f, 2f, 0.5f)

/** Always dark and in the person's colour: the voice is the one thing to look at. */
@Composable
fun PlayerScreen(recording: Recording, startAt: Int, onPerson: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val title = recording.title()
    val tone = recording.tone
    val sound = remember(recording.id) {
        val player = MediaPlayer()
        runCatching {
            player.setDataSource(recording.file.path)
            player.prepare()
            Sound(player, player.duration.coerceAtLeast(1))
        }.onFailure { player.release() }.getOrNull()
    }
    val length = sound?.length ?: 1
    val levels by produceState(WaveLevels(ByteArray(0), recording.bars, length), recording.id) {
        withContext(Dispatchers.IO) {
            runCatching {
                val measured = Levels.load(recording.file) { value = WaveLevels(it, recording.bars, length) }
                value = WaveLevels(measured, recording.bars, length)
                val gaps = Silence.find(measured)
                withContext(Dispatchers.Main) { sound?.gaps = gaps }
            }
        }
    }
    LightStatusIcons()

    Box(Modifier.flies("card" + recording.id, 28.dp).fillMaxSize().background(tone.deep)) {
        Glow(tone, recording.bars) { if (sound == null || !sound.playing) null else levels.near(sound.position) }
        Column(Modifier.fillMaxSize()) {
            PlayerBar(recording, title, onBack)
            val person = recording.person
            val seePerson = person?.let { stringResource(R.string.see_person, it) }
            Row(
                Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp).clip(RoundedCornerShape(28.dp))
                    .clickable(person != null, seePerson) { person?.let(onPerson) }.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                VoiceMark(recording, 76.dp, Modifier.flies("face" + recording.id))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val time = DateUtils.formatDateTime(context, recording.startedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
                    val soft = lerp(tone.glow, Color.White, 0.45f)
                    Text(if (recording.voice && recording.name == null) time else stringResource(R.string.call_details, recording.kind(), time), style = MaterialTheme.typography.bodyMedium, color = soft)
                    if (recording.name != null && recording.number != null) Text(recording.number, style = MaterialTheme.typography.bodyMedium, color = soft)
                    kept(recording).let {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(painterResource(it.icon), null, Modifier.size(16.dp), tint = if (it.safe) tone.glow else soft)
                            Text(it.text, style = MaterialTheme.typography.labelMedium, color = if (it.safe) tone.glow else soft)
                        }
                    }
                }
                if (person != null) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(22.dp), tint = Color.White.copy(alpha = 0.6f))
            }
            if (recording.app != null && recording.name == null && !CallNames.isAllowed(context)) {
                TextButton(
                    onClick = { runCatching { context.startActivity(CallNames.settings(context)) } },
                    Modifier.padding(horizontal = Edge), contentPadding = PaddingValues(vertical = 8.dp),
                ) { Text(stringResource(R.string.show_names), color = tone.glow) }
            }
            if (sound == null) {
                Text(stringResource(R.string.cannot_play), Modifier.padding(Edge), style = MaterialTheme.typography.bodyLarge, color = Color.White)
            } else {
                LaunchedEffect(sound) { if (startAt > 0) sound.go(startAt) }
                Playback(recording, title, tone, sound, levels)
            }
        }
    }
}

/** The shape of this call, very large behind it. It swells with the voices. [level] is 0 to 1, or null while nothing plays. */
@Composable
internal fun Glow(tone: Tone, bars: List<Int>, level: () -> Float?) {
    val now by remember { derivedStateOf { level() ?: 0.2f } }
    val swell by animateFloatAsState(now, spring(dampingRatio = 0.7f, stiffness = 110f), label = "swell")
    var turn by remember { mutableFloatStateOf(0f) }
    val moving by remember { derivedStateOf { level() != null } }
    LaunchedEffect(moving) {
        var last = 0L
        while (moving) withFrameMillis {
            if (last != 0L) turn += (it - last) * 0.00012f
            last = it
        }
    }
    val bloom = remember(bars) { Bloom(bars) }
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val middle = Offset(size.width * 0.5f, size.height * 0.40f)
        val reach = size.width * 0.62f
        fun layer(scale: Float, depth: Float, way: Float, strength: Float) {
            val radius = reach * scale
            bloom.into(path, middle, radius, depth, turn * way)
            drawPath(path, Brush.radialGradient(listOf(tone.base.copy(alpha = strength), tone.base.copy(alpha = strength * 0.35f)), middle, radius))
        }
        layer(1.02f + 0.42f * swell, 0.34f, 1f, 0.30f + 0.15f * swell)
        layer(0.78f + 0.34f * swell, 0.36f, -1f, 0.38f + 0.20f * swell)
        layer(0.50f + 0.26f * swell, 0.38f, 1.6f, 0.45f + 0.30f * swell)
    }
}

private var darkScreens = 0

/** White clock and battery icons while a dark screen is open. */
@Composable
internal fun LightStatusIcons() {
    val window = LocalActivity.current?.window ?: return
    val dark = LocalDark.current
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = false
        darkScreens++
        // The next dark screen arrives before this one is gone.
        onDispose { if (--darkScreens == 0) bars.isAppearanceLightStatusBars = !dark }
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
internal fun PlainButton(icon: Int, label: Int, size: Int = 24, room: Int = 48, onClick: () -> Unit) = IconButton(onClick, Modifier.size(room.dp)) {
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

    /** Stretches of silence. Null until the recording is measured. */
    var gaps by mutableStateOf<List<IntRange>?>(null)
    var skipping by mutableStateOf(Prefs.skipSilence)
        private set

    /** After a jump the player reports the old place for a moment. */
    private var landing = -1
    private var jumpedAt = 0L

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

    fun skip(on: Boolean) {
        skipping = on
        Prefs.skipSilence = on
    }

    fun go(to: Int) {
        landing = -1
        position = to.coerceIn(0, length)
        player.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun changeSpeed() {
        speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
        // Setting it on a paused player would start it.
        if (playing) player.playbackParams = player.playbackParams.setSpeed(speed)
    }

    fun follow() {
        val now = player.currentPosition
        if (landing >= 0 && now < landing - 100 && SystemClock.elapsedRealtime() - jumpedAt < 700) return
        landing = -1
        position = now
        // A part is played as it will be shared.
        val gap = if (skipping && stopAt == null) gaps?.firstOrNull { now in it.first until it.last - 150 } else null
        if (gap != null) {
            go(gap.last.coerceAtMost(length - 50))
            landing = position
            jumpedAt = SystemClock.elapsedRealtime()
        }
        stopAt?.let { if (position >= it) pause() }
    }

    fun close() = player.release()
}

@Composable
private fun ColumnScope.Playback(recording: Recording, title: String, tone: Tone, sound: Sound, levels: WaveLevels) {
    val touch = LocalHapticFeedback.current
    var part by remember(recording.id) { mutableStateOf<IntRange?>(null) }
    var span by rememberSaveable(recording.id) { mutableFloatStateOf(firstSpan(sound.length)) }
    var bookmark by remember { mutableStateOf<Bookmark?>(null) }
    var editNote by remember { mutableStateOf(false) }

    DisposableEffect(sound) { onDispose { sound.close() } }
    LifecycleStartEffect(sound) { onStopOrDispose { sound.pause() } }
    LaunchedEffect(sound.playing, sound.dragging) {
        while (sound.playing && !sound.dragging) {
            sound.follow()
            delay(16)
        }
    }
    BackHandler(part != null) { part = null }
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 90f)) }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        PreciseWave(
            levels, sound.length, sound.position, span, tone,
            marks = recording.bookmarks.map { it.atMs },
            part = part,
            grown = grown.value,
            onZoom = { span = zoomed(span, it, sound.length) },
            onMove = {
                sound.dragging = true
                sound.position = it
            },
            onMoved = {
                sound.go(sound.position)
                sound.dragging = false
            },
            modifier = Modifier.fillMaxWidth().padding(top = 26.dp).height(210.dp).clearAndSetSemantics {}, // The overview below is the one for screen readers.
        )
        Column(Modifier.padding(horizontal = Edge)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                PlainButton(R.drawable.ic_remove, R.string.zoom_out, 20) { span = zoomed(span, 0.5f, sound.length) }
                Text(formatPrecise(sound.position), Modifier.weight(1f), style = MaterialTheme.typography.displaySmall, color = Color.White, textAlign = TextAlign.Center)
                PlainButton(R.drawable.ic_add, R.string.zoom_in, 20) { span = zoomed(span, 2f, sound.length) }
            }
            Overview(recording, sound, tone)
            AnimatedVisibility(sound.skipping && sound.gaps != null) {
                val saved = sound.gaps.orEmpty().sumOf { it.last - it.first }.toLong()
                Text(
                    if (saved == 0L) stringResource(R.string.no_gaps) else stringResource(R.string.skips, formatDuration(saved)),
                    Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = tone.glow, textAlign = TextAlign.Center,
                )
            }
            // While trimming, its own panel has what is needed, and needs the room.
            AnimatedVisibility(part == null) { Controls(sound, tone) }
            recording.note?.let {
                Panel(Modifier.clickable { editNote = true }) {
                    Text(stringResource(R.string.note), style = MaterialTheme.typography.labelMedium, color = tone.glow)
                    Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (recording.bookmarks.isNotEmpty()) {
                Panel(Modifier.animateContentSize(Springs.calm())) {
                    recording.bookmarks.forEach { mark ->
                        Row(
                            Modifier.fillMaxWidth().clip(CircleShape).clickable {
                                touch.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                sound.go(mark.atMs)
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(formatPrecise(mark.atMs), style = MaterialTheme.typography.labelLarge, color = tone.glow)
                            Text(mark.text.ifEmpty { stringResource(R.string.bookmark) }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            PlainButton(R.drawable.ic_note, R.string.edit_bookmark, 18) { bookmark = mark }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    AnimatedContent(
        part != null,
        Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        transitionSpec = {
            (fadeIn(Springs.calm()) + slideInVertically(Springs.calm()) { it / 3 }) togetherWith fadeOut(Springs.quick()) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.BottomCenter,
        label = "tools",
    ) { trimming ->
        val chosen = part
        if (trimming && chosen != null) {
            PartPanel(recording, title, tone, sound, chosen, onChange = { part = it }, onClose = { part = null })
        } else if (!trimming) {
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(32.dp), Color.White.copy(alpha = 0.12f), Color.White) {
                Row(Modifier.padding(6.dp)) {
                    Tool(R.string.bookmark, {
                        touch.performHapticFeedback(HapticFeedbackType.LongPress)
                        sound.pause()
                        bookmark = Bookmark(sound.position, "")
                    }) { AppIcon(R.drawable.ic_bookmark, null) }
                    Tool(R.string.note, { editNote = true }) { AppIcon(R.drawable.ic_note, null) }
                    Tool(R.string.trim, {
                        sound.pause()
                        val start = sound.position.coerceAtMost((sound.length - 1000).coerceAtLeast(0))
                        part = start..(start + 15_000).coerceAtMost(sound.length)
                    }) { AppIcon(R.drawable.ic_cut, null) }
                    Tool(R.string.skip_silence, {
                        touch.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        sound.skip(!sound.skipping)
                    }, on = sound.skipping) { AppIcon(R.drawable.ic_skip, null) }
                    Tool(R.string.speed_short, {
                        touch.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        sound.changeSpeed()
                    }) {
                        AnimatedContent(sound.speed, transitionSpec = { slideInVertically(Springs.bouncy()) { it } + fadeIn() togetherWith slideOutVertically { -it } + fadeOut() }, label = "speed") {
                            Text("${if (it % 1 == 0f) it.toInt() else it}×", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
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

@Composable
private fun Panel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(bottom = 10.dp), RoundedCornerShape(24.dp), Color.White.copy(alpha = 0.09f), Color.White,
) { Column(modifier.padding(horizontal = 18.dp, vertical = 12.dp), content = content) }

/** An icon over its name, so that nobody has to guess. */
@Composable
internal fun RowScope.Tool(label: Int, onClick: () -> Unit, on: Boolean? = null, icon: @Composable () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val back by animateColorAsState(if (on == true) Color.White.copy(alpha = 0.2f) else Color.Transparent, label = "tool")
    Column(
        Modifier.weight(1f).gives(touch, 0.88f).clip(RoundedCornerShape(26.dp)).background(back)
            .clickable(touch, LocalIndication.current, role = Role.Button, onClick = onClick).semantics { if (on != null) toggleableState = ToggleableState(on) }.padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) { icon() }
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The whole call at once, for big jumps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Overview(recording: Recording, sound: Sound, tone: Tone) {
    val label = stringResource(R.string.position)
    val length = sound.length.toFloat()
    val soft = lerp(tone.glow, Color.White, 0.45f)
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
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics {
            contentDescription = label
            stateDescription = formatDuration(sound.position.toLong())
        },
        thumb = { Spacer(Modifier.size(1.dp, 34.dp)) },
        track = {
            SoundWave(
                recording.bars, bars = 64,
                played = tone.glow,
                ahead = Color.White.copy(alpha = 0.25f),
                progress = sound.position / length,
                modifier = Modifier.fillMaxWidth().height(34.dp),
            )
        },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatDuration(sound.position.toLong()), style = MaterialTheme.typography.labelMedium, color = soft)
        Text("−" + formatDuration((sound.length - sound.position).toLong()), style = MaterialTheme.typography.labelMedium, color = soft)
    }
}

@Composable
private fun Controls(sound: Sound, tone: Tone) = Row(
    Modifier.fillMaxWidth().padding(vertical = 18.dp),
    horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { MutableInteractionSource() }
    PlainButton(R.drawable.ic_rewind, R.string.back_ten, 32, 56) { sound.go(sound.position - 10_000) }
    // Round when it waits, squarer while it plays.
    val corner by animateDpAsState(if (sound.playing) 28.dp else 44.dp, Springs.bouncy(), label = "play")
    val wide by animateDpAsState(if (sound.playing) 104.dp else 88.dp, Springs.bouncy(), label = "play")
    Surface(
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (sound.playing) sound.pause() else sound.play()
        },
        Modifier.size(wide, 88.dp).gives(touch, 0.9f),
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)), color = Color.White, contentColor = tone.deep, interactionSource = touch,
    ) {
        AnimatedContent(
            sound.playing, contentAlignment = Alignment.Center,
            transitionSpec = { scaleIn(Springs.bouncy(), 0.5f) + fadeIn() togetherWith scaleOut(targetScale = 0.5f) + fadeOut() }, label = "icon",
        ) { playing ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play), stringResource(if (playing) R.string.pause else R.string.play), Modifier.size(42.dp))
            }
        }
    }
    PlainButton(R.drawable.ic_forward, R.string.forward_ten, 32, 56) { sound.go(sound.position + 10_000) }
}

/** Picks a part with the middle line, which is far more exact than dragging its ends with a finger. */
@Composable
private fun PartPanel(recording: Recording, title: String, tone: Tone, sound: Sound, part: IntRange, onChange: (IntRange) -> Unit, onClose: () -> Unit) {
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

    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = Color.White.copy(alpha = 0.12f), contentColor = Color.White) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.trim_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                PlainButton(R.drawable.ic_close, R.string.close, 20, onClick = onClose)
            }
            Text(stringResource(R.string.trim_help), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f))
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
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = tone.deep),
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
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f))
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
