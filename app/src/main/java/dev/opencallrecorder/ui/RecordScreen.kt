package dev.opencallrecorder.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.R
import dev.opencallrecorder.VoiceService
import dev.opencallrecorder.data.Recording
import kotlinx.coroutines.delay

/** Starts a recording by hand, asking for the microphone first if needed. [onStarted] also runs when one is under way. */
@Composable
fun rememberRecord(onStarted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    fun start() {
        if (VoiceService.start(context)) onStarted()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it[Manifest.permission.RECORD_AUDIO] == true) start() else Toast.makeText(context, R.string.voice_no_microphone, Toast.LENGTH_LONG).show()
    }
    return {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            start()
        } else {
            // The notification shows that the microphone is on, and stops it.
            ask.launch(listOfNotNull(Manifest.permission.RECORD_AUDIO, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null).toTypedArray())
        }
    }
}

/** A recording being made by hand. When it stops, from here or anywhere else, [onSaved] gets it. */
@Composable
fun RecordScreen(recordings: List<Recording>, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val voice by VoiceService.state.collectAsStateWithLifecycle()
    var id by rememberSaveable { mutableLongStateOf(0) }
    val tone = VoiceTone
    LaunchedEffect(voice?.startedAt) { voice?.let { id = it.startedAt } }
    val saved = voice == null && recordings.any { it.id == id }
    LaunchedEffect(saved) { if (saved) onSaved(id) }
    LaunchedEffect(voice == null) {
        if (voice == null) {
            // It is starting or being saved. If neither works out, there is nothing to show here.
            delay(if (id == 0L) 2_000 else 10_000)
            onBack()
        }
    }
    val (levels, time) = rememberLive(44) { VoiceService.elapsedMs }
    val paused = voice?.paused == true
    LightStatusIcons()

    Box(Modifier.flies("record", 32.dp).fillMaxSize().background(tone.deep)) {
        Glow(tone, emptyList()) { if (voice == null || paused) null else levels.takeLast(3).max() / 160f }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) { PlainButton(R.drawable.ic_back, R.string.back, onClick = onBack) }
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(if (voice?.forCall == true) R.string.voice_waits else if (paused) R.string.voice_paused else R.string.voice_recording),
                style = MaterialTheme.typography.titleMedium, color = tone.glow,
            )
            val ink by animateColorAsState(Color.White.copy(alpha = if (paused) 0.55f else 1f), label = "time")
            Text(
                formatDuration(time.value), Modifier.fillMaxWidth().padding(top = 6.dp),
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 76.sp, lineHeight = 84.sp, letterSpacing = (-3).sp), color = ink, textAlign = TextAlign.Center, maxLines = 1,
            )
            SoundWave(levels, bars = 44, played = tone.glow, modifier = Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 28.dp).height(120.dp))
            Row(
                Modifier.height(40.dp).horizontalScroll(rememberScrollState()).padding(horizontal = Edge).animateContentSize(Springs.bouncy()),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                voice?.bookmarks.orEmpty().asReversed().forEach {
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.12f), contentColor = Color.White) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_bookmark), null, Modifier.size(14.dp), tint = tone.glow)
                            Text(formatDuration(it.toLong()), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            fun send(action: String) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                VoiceService.send(context, action)
            }
            Surface(Modifier.fillMaxWidth().padding(16.dp), RoundedCornerShape(44.dp), Color.White.copy(alpha = 0.12f), Color.White) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tool(R.string.bookmark, { send(VoiceService.BOOKMARK) }) { AppIcon(R.drawable.ic_bookmark, null) }
                    val touch = remember { MutableInteractionSource() }
                    Surface(
                        { send(VoiceService.STOP) }, Modifier.size(104.dp, 76.dp).gives(touch, 0.9f), enabled = voice != null,
                        shape = CircleShape, color = Color.White, contentColor = Brand.Record, interactionSource = touch,
                    ) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_stop), stringResource(R.string.stop), Modifier.size(44.dp)) } }
                    Tool(if (paused) R.string.resume else R.string.pause, {
                        if (voice?.forCall == true) Toast.makeText(context, R.string.voice_during_call, Toast.LENGTH_LONG).show()
                        else send(if (paused) VoiceService.RESUME else VoiceService.PAUSE)
                    }) {
                        AppIcon(if (paused) R.drawable.ic_mic else R.drawable.ic_pause, null)
                    }
                }
            }
        }
    }
}
