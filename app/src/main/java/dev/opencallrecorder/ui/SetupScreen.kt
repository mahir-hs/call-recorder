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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.setup)) }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))

            Step(stringResource(R.string.step_permissions), state.allGranted) {
                Note(stringResource(R.string.step_permissions_text))
                Button(onClick = { if (blocked) context.openAppInfo() else askPermissions.launch(wanted.toTypedArray()) }) {
                    Text(stringResource(if (blocked) R.string.open_app_info else R.string.allow))
                }
            }

            Step(stringResource(R.string.step_service), state.serviceOn) {
                Note(stringResource(R.string.step_service_text))
                Button(onClick = { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                    Text(stringResource(R.string.open_settings))
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    Note(stringResource(R.string.step_service_restricted))
                    TextButton(onClick = { context.openAppInfo() }) { Text(stringResource(R.string.open_app_info)) }
                }
            }

            Step(stringResource(R.string.step_battery), state.batteryOk) {
                Note(stringResource(R.string.step_battery_text))
                Button(onClick = { context.askToIgnoreBatterySaving() }) { Text(stringResource(R.string.allow)) }
            }
            autostartScreens[Build.MANUFACTURER.lowercase()]?.let { screen ->
                Note(stringResource(R.string.step_battery_brand, Build.MANUFACTURER.replaceFirstChar { it.uppercase() }))
                TextButton(onClick = { context.open(Intent().setComponent(screen)) }) {
                    Text(stringResource(R.string.autostart))
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.test_title), style = MaterialTheme.typography.titleMedium)
            Note(stringResource(R.string.test_text))
            Note(stringResource(R.string.law_text))
            if (state.ready) {
                Button(onClick = onDone, Modifier.fillMaxWidth()) { Text(stringResource(R.string.done)) }
            } else {
                TextButton(onClick = onDone, Modifier.fillMaxWidth()) { Text(stringResource(R.string.skip)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Step(title: String, done: Boolean, content: @Composable () -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (done) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    stringResource(R.string.step_done),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (!done) content()
    }
}

@Composable
private fun Note(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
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
