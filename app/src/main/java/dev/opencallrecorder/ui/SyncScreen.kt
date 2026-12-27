package dev.opencallrecorder.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.sync.Cloud
import dev.opencallrecorder.sync.CloudException
import dev.opencallrecorder.sync.CloudKind
import dev.opencallrecorder.sync.CloudProblem
import dev.opencallrecorder.sync.Drive
import dev.opencallrecorder.sync.Sync
import dev.opencallrecorder.sync.SyncCalls
import dev.opencallrecorder.sync.SyncPlan
import dev.opencallrecorder.sync.SyncPrefs
import dev.opencallrecorder.sync.SyncStatus
import dev.opencallrecorder.sync.SyncWhen
import dev.opencallrecorder.sync.WebDav
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val CloudKind.title: Int
    get() = when (this) {
        CloudKind.DRIVE -> R.string.drive
        CloudKind.WEBDAV -> R.string.webdav
    }

val CloudProblem.text: Int
    get() = when (this) {
        CloudProblem.OFFLINE -> R.string.sync_offline
        CloudProblem.SERVER -> R.string.sync_server
        CloudProblem.SIGN_IN -> R.string.sync_sign_in
        CloudProblem.FULL -> R.string.sync_full
        CloudProblem.FOLDER -> R.string.sync_folder
    }

@Composable
fun SyncScreen(recordings: List<Recording>, onBack: () -> Unit, onPeople: () -> Unit) {
    val status by SyncPrefs.status.collectAsStateWithLifecycle()
    val plan by SyncPrefs.plan.collectAsStateWithLifecycle()
    val kind = status.kind
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.sync), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            if (kind == null) {
                Quiet(R.string.sync_intro, Modifier.padding(start = Edge, end = Edge, bottom = 20.dp))
                Connect()
            } else {
                Connected(kind, status, plan, recordings, onPeople)
            }
        }
    }
}

@Composable
private fun Quiet(text: Int, modifier: Modifier) =
    Text(stringResource(text), modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Connect() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<Int?>(null) }
    var askLogin by rememberSaveable { mutableStateOf(false) }

    fun finish(access: AuthorizationResult) {
        scope.launch {
            busy = true
            val account = withContext(Dispatchers.IO) { runCatching { Drive(Cloud.http, access.accessToken!!).connect() } }
            busy = false
            account.onSuccess { Sync.connected(context, CloudKind.DRIVE, it) }.onFailure { failed = problem(it) }
        }
    }
    val agree = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        busy = false
        runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data) }
            .onSuccess(::finish).onFailure { failed = driveProblem(it) }
    }

    // Offered only where it can work: Google must know this app, and the phone must have Google Play services.
    val driveKnown by produceState(false) {
        value = withContext(Dispatchers.IO) {
            val refusal = runCatching { Sync.askDrive(context) }.exceptionOrNull()
            val cause = refusal?.cause ?: refusal
            if (cause != null) Log.w("SyncScreen", "Drive check", cause)
            !cause.isHopeless()
        }
    }
    Group {
        AnimatedVisibility(driveKnown) { LinkRow(stringResource(R.string.drive), stringResource(R.string.drive_text)) {
            if (!busy) scope.launch {
                busy = true
                failed = null
                val access = withContext(Dispatchers.IO) { runCatching { Sync.askDrive(context) } }
                val question = access.getOrNull()?.pendingIntent
                when {
                    access.isFailure -> failed = driveProblem(access.exceptionOrNull()!!)
                    question != null -> return@launch agree.launch(IntentSenderRequest.Builder(question.intentSender).build())
                    else -> finish(access.getOrThrow())
                }
                busy = false
            }
        } }
        LinkRow(stringResource(R.string.webdav), stringResource(R.string.webdav_text)) {
            failed = null
            askLogin = true
        }
    }
    if (busy) CircularProgressIndicator(Modifier.padding(Edge).size(28.dp))
    failed?.let { Text(stringResource(it), Modifier.padding(horizontal = 36.dp, vertical = 16.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    if (askLogin) LoginDialog { askLogin = false }
}

private fun Throwable?.isHopeless() =
    (this as? ApiException)?.statusCode in listOf(CommonStatusCodes.DEVELOPER_ERROR, CommonStatusCodes.API_NOT_CONNECTED)

private fun driveProblem(error: Throwable): Int {
    Log.w("SyncScreen", "Drive", error)
    return if ((error.cause ?: error).isHopeless() || "28444" in error.toString()) R.string.drive_unregistered else R.string.drive_failed
}

private fun problem(error: Throwable) = (error as? CloudException)?.problem?.text ?: R.string.sync_server

@Composable
private fun LoginDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<Int?>(null) }

    fun connect() {
        val full = address.trim().let { if ("://" in it) it else "https://$it" }
        // The password and the calls would be readable on the way.
        if (!full.startsWith("https://") && !BuildConfig.DEBUG) {
            failed = R.string.webdav_https
            return
        }
        scope.launch {
            busy = true
            failed = null
            val account = withContext(Dispatchers.IO) { runCatching { WebDav(Cloud.http, full, user.trim(), password).connect() } }
            busy = false
            account.onSuccess {
                SyncPrefs.webDav = SyncPrefs.Login(full, user.trim(), password)
                Sync.connected(context, CloudKind.WEBDAV, it)
                onClose()
            }.onFailure { 
                failed = when {
                    it is IllegalArgumentException -> R.string.webdav_address_wrong
                    (it as? CloudException)?.problem == CloudProblem.SIGN_IN -> R.string.webdav_wrong
                    else -> problem(it)
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.webdav), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.webdav_help), style = MaterialTheme.typography.bodyMedium)
                Field(address, R.string.webdav_address, KeyboardType.Uri) { address = it }
                Field(user, R.string.webdav_user, KeyboardType.Email) { user = it }
                Field(password, R.string.webdav_password, KeyboardType.Password) { password = it }
                failed?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            TextButton(onClick = ::connect, enabled = !busy && address.isNotBlank() && user.isNotBlank()) {
                Text(stringResource(if (busy) R.string.connecting else R.string.connect))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Field(value: String, label: Int, type: KeyboardType, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(),
    label = { Text(stringResource(label)) },
    singleLine = true,
    shape = RoundedCornerShape(16.dp),
    keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
    visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
)

@Composable
private fun Connected(kind: CloudKind, status: SyncStatus, plan: SyncPlan, recordings: List<Recording>, onPeople: () -> Unit) {
    val context = LocalContext.current
    val running by Sync.running.collectAsStateWithLifecycle()
    val waiting = remember(plan, recordings) { plan.waiting(recordings).size }
    var disconnect by rememberSaveable { mutableStateOf(false) }
    fun change(new: SyncPlan) {
        SyncPrefs.setPlan(new)
        Sync.schedule(context)
    }

    Group {
        TwoLines(stringResource(kind.title), status.account, Modifier.padding(20.dp, 14.dp))
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(
                when {
                    running -> stringResource(R.string.syncing)
                    waiting > 0 -> pluralStringResource(R.plurals.calls_waiting, waiting, waiting)
                    else -> stringResource(R.string.all_synced)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (status.problem != null && !running) {
                Text(stringResource(status.problem.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            } else if (status.lastRun > 0) {
                val ago = DateUtils.getRelativeTimeSpanString(status.lastRun, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                Text(stringResource(R.string.last_sync, ago), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { Sync.now(context) }, enabled = !running) { Text(stringResource(R.string.sync_now)) }
                TextButton(onClick = { disconnect = true }) { Text(stringResource(R.string.disconnect)) }
            }
        }
    }

    Header(R.string.sync_when)
    Group {
        ChoiceRow(R.string.sync_automatically, null, SyncWhen.entries.toList(), plan.whenTo, { stringResource(it.label) }) { change(plan.copy(whenTo = it)) }
        AnimatedVisibility(plan.whenTo == SyncWhen.EVERY) {
            ChoiceRow(R.string.how_often, null, listOf(1, 2, 3, 6, 12, 24), plan.hours, { pluralStringResource(R.plurals.every_hours, it, it) }) { change(plan.copy(hours = it)) }
        }
        AnimatedVisibility(plan.whenTo == SyncWhen.AT_TIME) {
            Column {
                TimeRow(plan.time) { change(plan.copy(time = it)) }
                Days(plan.days) { change(plan.copy(days = it)) }
            }
        }
    }

    AnimatedVisibility(plan.whenTo != SyncWhen.MANUAL) {
        Column {
            Header(R.string.sync_only_when)
            Group {
                Toggle(R.string.on_wifi, R.string.on_wifi_text, plan.wifiOnly) { change(plan.copy(wifiOnly = it)) }
                Toggle(R.string.charging, R.string.charging_text, plan.chargingOnly) { change(plan.copy(chargingOnly = it)) }
                Toggle(R.string.battery_ok, R.string.battery_ok_text, plan.batteryOk) { change(plan.copy(batteryOk = it)) }
            }
        }
    }

    Header(R.string.sync_what)
    Group {
        Segments(listOf(R.string.who_everyone, R.string.who_chosen), if (plan.onlyPeople) 1 else 0) { change(plan.copy(onlyPeople = it == 1)) }
        AnimatedVisibility(plan.onlyPeople) {
            LinkRow(stringResource(R.string.choose_people), pluralStringResource(R.plurals.people_chosen, plan.people.size, plan.people.size), onPeople)
        }
        ChoiceRow(R.string.sync_calls, null, SyncCalls.entries.toList(), plan.calls, { stringResource(it.label) }) { change(plan.copy(calls = it)) }
        ChoiceRow(R.string.sync_length, null, listOf(0, 10, 30, 60, 300), plan.minSeconds, {
            if (it == 0) stringResource(R.string.any_length) else stringResource(R.string.at_least, formatDuration(it * 1000L))
        }) { change(plan.copy(minSeconds = it)) }
        Toggle(R.string.sync_older, R.string.sync_older_text, plan.since == 0L) { change(plan.copy(since = if (it) 0 else System.currentTimeMillis())) }
    }
    Quiet(R.string.sync_note, Modifier.padding(horizontal = 36.dp, vertical = 20.dp))

    if (disconnect) {
        AlertDialog(
            onDismissRequest = { disconnect = false },
            title = { Text(stringResource(R.string.disconnect_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.disconnect_text), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton(onClick = { Sync.disconnect(context) }) { Text(stringResource(R.string.disconnect)) } },
            dismissButton = { TextButton(onClick = { disconnect = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val SyncWhen.label: Int
    get() = when (this) {
        SyncWhen.AFTER_CALL -> R.string.when_after_call
        SyncWhen.EVERY -> R.string.when_every
        SyncWhen.AT_TIME -> R.string.when_at_time
        SyncWhen.MANUAL -> R.string.when_manual
    }

private val SyncCalls.label: Int
    get() = when (this) {
        SyncCalls.ALL -> R.string.calls_all
        SyncCalls.SIM -> R.string.sim_calls
        SyncCalls.INTERNET -> R.string.calls_internet
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeRow(time: LocalTime, onChange: (LocalTime) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    LinkRow(stringResource(R.string.sync_time), time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) { open = true }
    if (!open) return
    val state = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = { open = false },
        text = { TimePicker(state) },
        confirmButton = {
            TextButton(onClick = {
                onChange(LocalTime.of(state.hour, state.minute))
                open = false
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Days(days: Set<DayOfWeek>, onChange: (Set<DayOfWeek>) -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
) {
    DayOfWeek.entries.forEach { day ->
        val on = day in days
        val name = day.getDisplayName(TextStyle.FULL, Locale.getDefault())
        Box(
            Modifier.size(42.dp).clip(CircleShape)
                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                // At least one day, or nothing would ever sync.
                .toggleable(on, enabled = !on || days.size > 1, role = Role.Checkbox) { onChange(if (it) days + day else days - day) }
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.labelLarge,
                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
