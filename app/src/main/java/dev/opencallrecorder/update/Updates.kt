package dev.opencallrecorder.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import dev.opencallrecorder.BuildConfig
import dev.opencallrecorder.Notifications
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.sync.Cloud
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONObject

data class Release(val version: String, val notes: String, val apk: String, val sums: String)

sealed interface UpdateState {
    data object Unknown : UpdateState
    data object Checking : UpdateState
    data object Newest : UpdateState
    data object Failed : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val part: Float) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
}

/** New versions from this project's GitHub page. Asks GitHub only when the user checks or turned daily checks on. */
object Updates {
    private const val TAG = "Updates"
    private const val JOB = 3
    private const val LATEST = "https://api.github.com/repos/mahir-hs/call-recorder/releases/latest"

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    val state: StateFlow<UpdateState> = _state
    private val scope = CoroutineScope(Dispatchers.IO)

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (!Prefs.checkUpdates) return scheduler.cancel(JOB)
        if (scheduler.getPendingJob(JOB) != null) return
        scheduler.schedule(
            JobInfo.Builder(JOB, ComponentName(context, UpdateJob::class.java))
                .setPeriodic(24 * 3_600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build(),
        )
    }

    fun checkNow() {
        if (state.value is UpdateState.Checking || state.value is UpdateState.Downloading) return
        scope.launch { check() }
    }

    internal fun check(): Release? {
        // A daily check must not disturb a version that is being looked at, downloaded or installed.
        when (val now = state.value) {
            is UpdateState.Downloading -> return now.release
            is UpdateState.Ready -> return now.release
            is UpdateState.Available -> Unit
            else -> _state.value = UpdateState.Checking
        }
        return try {
            val release = parse(text(LATEST))
            val newer = release.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
            _state.value = if (newer == null) UpdateState.Newest else UpdateState.Available(newer)
            newer
        } catch (e: Exception) {
            Log.w(TAG, "Could not check for a new version", e)
            _state.value = UpdateState.Failed
            null
        }
    }

    fun download(context: Context, release: Release) {
        if (state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(release, 0f)
        scope.launch {
            try {
                val folder = File(context.cacheDir, "update").apply { mkdirs() }
                folder.listFiles()?.forEach { it.delete() }
                val file = File(folder, "open-call-recorder.apk")
                val expected = text(release.sums).trim().substringBefore(' ')
                if (!save(release, file).equals(expected, ignoreCase = true)) throw IOException("The download is damaged")
                _state.value = UpdateState.Ready(release, file)
            } catch (e: Exception) {
                Log.w(TAG, "Could not download the new version", e)
                _state.value = UpdateState.Failed
            }
        }
    }

    /** Android asks the user, and refuses a file that is not signed with this app's key. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Returns the SHA-256 of what was saved. */
    private fun save(release: Release, file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        get(release.apk).use { response ->
            val body = response.body!!
            val total = body.contentLength().coerceAtLeast(1)
            var done = 0L
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                val input = body.byteStream()
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    out.write(buffer, 0, size)
                    hash.update(buffer, 0, size)
                    done += size
                    _state.value = UpdateState.Downloading(release, (done.toFloat() / total).coerceAtMost(1f))
                }
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    private fun text(url: String) = get(url).use { it.body!!.string() }

    private fun get(url: String) = Cloud.http.newCall(Request.Builder().url(url).build()).execute().also {
        if (!it.isSuccessful) {
            it.close()
            throw IOException("HTTP ${it.code} from $url")
        }
    }

    internal fun parse(json: String): Release {
        val release = JSONObject(json)
        val assets = release.getJSONArray("assets")
        val links = (0 until assets.length()).map(assets::getJSONObject).associate { it.getString("name") to it.getString("browser_download_url") }
        return Release(
            release.getString("tag_name").removePrefix("v"),
            release.optString("body"),
            links.getValue("open-call-recorder.apk"),
            links.getValue("SHA256SUMS.txt"),
        )
    }

    internal fun isNewer(version: String, current: String): Boolean {
        val a = version.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        return (0 until maxOf(a.size, b.size)).map { a.getOrElse(it) { 0 }.compareTo(b.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } == 1
    }
}

class UpdateJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.IO).launch {
            val release = Updates.check()
            // Once for each version is enough.
            if (release != null && Prefs.updateTold != release.version) {
                Notifications.update(applicationContext, release.version)
                Prefs.updateTold = release.version
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
