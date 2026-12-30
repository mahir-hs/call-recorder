package dev.opencallrecorder.ui

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.sync.SyncPrefs

/** Whether a recording would survive losing the phone. */
class Kept(val icon: Int, val text: String, val safe: Boolean)

@Composable
fun kept(recording: Recording): Kept {
    val status by SyncPrefs.status.collectAsStateWithLifecycle()
    val plan by SyncPrefs.plan.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun day(at: Long) = DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    return when {
        recording.syncedAt != null -> Kept(R.drawable.ic_cloud_done, stringResource(R.string.kept_cloud, day(recording.syncedAt)), true)
        status.kind != null && plan.wants(recording) -> Kept(R.drawable.ic_cloud_wait, stringResource(R.string.kept_waiting), false)
        recording.backedUpAt != null -> Kept(R.drawable.ic_cloud_done, stringResource(R.string.kept_file, day(recording.backedUpAt)), true)
        else -> Kept(R.drawable.ic_cloud_off, stringResource(R.string.kept_phone), false)
    }
}
