package dev.opencallrecorder.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.CallService
import dev.opencallrecorder.R

private val required = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE)

private val wanted = buildList {
    addAll(required)
    add(Manifest.permission.READ_CALL_LOG)
    add(Manifest.permission.READ_CONTACTS)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}

class SetupState(val requiredGranted: Boolean, val allGranted: Boolean, val serviceOn: Boolean, val batteryOk: Boolean) {
    val ready get() = requiredGranted && serviceOn
}

/** Re-read whenever the user returns from a settings screen. */
@Composable
fun rememberSetupState(): SetupState {
    val context = LocalContext.current
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    val serviceOn by CallService.running.collectAsStateWithLifecycle()
    return remember(resumed, serviceOn) {
        SetupState(
            requiredGranted = required.all(context::isGranted),
            allGranted = wanted.all(context::isGranted),
            serviceOn = serviceOn,
            batteryOk = context.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName),
        )
    }
}

private fun Context.isGranted(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val state = rememberSetupState()
    var blocked by remember { mutableStateOf(false) }
    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Android stops showing the question after it was refused twice; only app info helps then.
        blocked = activity != null && result.any { (name, granted) -> !granted && !activity.canAskAgain(name) }
    }

    val brandScreen = autostartScreens[Build.MANUFACTURER.lowercase()]
    val current = listOf(state.allGranted, state.serviceOn, state.batteryOk).indexOf(false)
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(if (current < 0) R.string.setup_ready else R.string.setup_title))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge)) {
            Note(stringResource(R.string.setup_intro), MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(32.dp))

            Step(1, stringResource(R.string.step_permissions), state.allGranted, current == 0) {
                Note(stringResource(R.string.step_permissions_text))
                Button(onClick = { if (blocked) context.openAppInfo() else askPermissions.launch(wanted.toTypedArray()) }) {
                    Text(stringResource(if (blocked) R.string.open_app_info else R.string.allow))
                }
            }
            Step(2, stringResource(R.string.step_service), state.serviceOn, current == 1) {
                Note(stringResource(R.string.step_service_text))
                Button(onClick = { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                    Text(stringResource(R.string.open_settings))
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    Note(stringResource(R.string.step_service_restricted))
                    TextButton(onClick = { context.openAppInfo() }, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.open_app_info))
                    }
                }
            }
            Step(3, stringResource(R.string.step_battery), state.batteryOk, current == 2, last = true) {
                Note(stringResource(R.string.step_battery_text))
                Button(onClick = { context.askToIgnoreBatterySaving() }) { Text(stringResource(R.string.allow)) }
            }
            brandScreen?.let { screen ->
                Note(stringResource(R.string.step_battery_brand, Build.MANUFACTURER.replaceFirstChar { it.uppercase() }))
                TextButton(onClick = { context.open(Intent().setComponent(screen)) }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.autostart))
                }
            }

            if (state.ready) {
                Text(stringResource(R.string.test_title), Modifier.padding(top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
                Note(stringResource(R.string.test_text))
                Spacer(Modifier.height(12.dp))
            }
            Note(stringResource(R.string.law_text))
            Spacer(Modifier.height(24.dp))
        }
        val wide = Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp).height(56.dp)
        if (state.ready) {
            Button(onClick = onDone, wide) { Text(stringResource(R.string.done)) }
        } else {
            TextButton(onClick = onDone, wide) { Text(stringResource(R.string.skip)) }
        }
    }
}

/** Only the step to do now is open. Tapping another unfinished one opens it too. */
@Composable
private fun Step(number: Int, title: String, done: Boolean, current: Boolean, last: Boolean = false, content: @Composable () -> Unit) {
    var opened by rememberSaveable { mutableStateOf(false) }
    val open = !done && (current || opened)
    val line = MaterialTheme.colorScheme.outlineVariant
    val filled = done || current
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(
            enabled = !done && !current, interactionSource = null, indication = null,
        ) { opened = !opened },
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(36.dp).background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                if (done) {
                    Icon(painterResource(R.drawable.ic_check), stringResource(R.string.step_done), Modifier.size(20.dp), tint = tint)
                } else {
                    Text(number.toString(), style = MaterialTheme.typography.titleSmall, color = tint)
                }
            }
            if (!last) Box(Modifier.padding(vertical = 6.dp).width(2.dp).weight(1f).background(line, CircleShape))
        }
        Column(Modifier.weight(1f).animateContentSize(Springs.calm()).padding(top = 6.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (filled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (open) content()
        }
    }
}

@Composable
private fun Note(text: String, style: TextStyle = MaterialTheme.typography.bodyMedium) = Text(
    text,
    style = style,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

private fun Activity.canAskAgain(permission: String) =
    ActivityCompat.shouldShowRequestPermissionRationale(this, permission)

private fun Context.openAppInfo() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))

/** Not every phone has every settings screen, so fall back to app info. */
private fun Context.open(intent: Intent) = try {
    startActivity(intent)
} catch (e: ActivityNotFoundException) {
    openAppInfo()
} catch (e: SecurityException) {
    openAppInfo()
}

@SuppressLint("BatteryLife") // A recorder that is asleep when the call comes is no use.
private fun Context.askToIgnoreBatterySaving() =
    open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri()))

/** Brands that stop apps in the background unless they are allowed on a screen of their own. */
private val autostartScreens = buildMap {
    val xiaomi = ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
    put("xiaomi", xiaomi)
    put("redmi", xiaomi)
    put("poco", xiaomi)
    val oppo = ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")
    put("oppo", oppo)
    put("realme", oppo)
    put("vivo", ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"))
    val huawei = ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
    put("huawei", huawei)
    put("honor", huawei)
}
