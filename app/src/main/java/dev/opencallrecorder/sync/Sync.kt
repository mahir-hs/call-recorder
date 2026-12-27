package dev.opencallrecorder.sync

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import dev.opencallrecorder.Notifications
import dev.opencallrecorder.data.PhoneFolder
import dev.opencallrecorder.data.Recording
import dev.opencallrecorder.data.Store
import dev.opencallrecorder.data.person
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Copies recordings to the user's cloud. Nothing here runs until they connect one. */
object Sync {
    private const val TAG = "Sync"
    private const val AUTOMATIC = 1
    private const val NOW = 2

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private val turn = Mutex()

    /** After the app starts. Jobs outlive the app, so this only repairs one that went missing. */
    fun init(context: Context) {
        if (scheduler(context).getPendingJob(AUTOMATIC) == null) schedule(context)
    }

    /** Plans the next automatic sync, replacing the one planned before. */
    fun schedule(context: Context) {
        val plan = SyncPrefs.plan.value
        val status = SyncPrefs.status.value
        val delay = if (status.kind == null) null else plan.delay(ZonedDateTime.now(), status.lastRun)
        if (delay == null) return scheduler(context).cancel(AUTOMATIC)
        scheduler(context).schedule(
            job(context, AUTOMATIC)
                .setMinimumLatency(delay)
                .setRequiredNetworkType(if (plan.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                .setRequiresCharging(plan.chargingOnly)
                .setRequiresBatteryNotLow(plan.batteryOk)
                .setPersisted(true)
                .build(),
        )
    }

    fun recordingSaved(context: Context) {
        // A sync that is under way picks up the new recording by itself.
        if (SyncPrefs.plan.value.whenTo == SyncWhen.AFTER_CALL && !running.value) schedule(context)
    }

    /** The user asked, so do not wait for Wi-Fi or a charger. */
    fun now(context: Context) {
        scheduler(context).schedule(job(context, NOW).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
    }

    fun connected(context: Context, kind: CloudKind, account: String) {
        SyncPrefs.setPlan(SyncPrefs.plan.value.copy(since = System.currentTimeMillis()))
        SyncPrefs.setStatus(SyncStatus(kind, account, 0, null, 0))
        Store.forgetSynced()
        schedule(context)
    }

    fun disconnect(context: Context) {
        scheduler(context).cancel(AUTOMATIC)
        scheduler(context).cancel(NOW)
        SyncPrefs.webDav = null
        SyncPrefs.setStatus(SyncStatus(null, "", 0, null, 0))
        Store.forgetSynced()
    }

    /** Asks Google for access to this app's own Drive files. Blocks. With a resolution, the user must agree first. */
    fun askDrive(context: Context): AuthorizationResult = Tasks.await(
        Identity.getAuthorizationClient(context).authorize(
            AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build(),
        ),
    )

    private fun cloud(context: Context): Cloud? = when (SyncPrefs.status.value.kind) {
        null -> null
        CloudKind.WEBDAV -> SyncPrefs.webDav?.let { WebDav(Cloud.http, it.address, it.user, it.password) }
            ?: throw CloudException(CloudProblem.SIGN_IN, "The login could not be read")
        CloudKind.DRIVE -> {
            val answer = try {
                askDrive(context)
            } catch (e: java.util.concurrent.ExecutionException) {
                throw CloudException(CloudProblem.SERVER, e.toString())
            }
            Drive(Cloud.http, answer.accessToken.takeUnless { answer.hasResolution() } ?: throw CloudException(CloudProblem.SIGN_IN, "Access was withdrawn"))
        }
    }

    /** Uploads everything that waits. Returns true if it should be tried again soon. */
    internal suspend fun run(context: Context): Boolean = turn.withLock {
        _running.value = true
        try {
            val cloud = cloud(context) ?: return false
            while (true) {
                val next = SyncPrefs.plan.value.waiting(Store.recordings.filterNotNull().first()).firstOrNull() ?: break
                kotlin.coroutines.coroutineContext.ensureActive()
                if (next.file.exists()) cloud.upload(next.file, cloudName(next), next.id)
                Store.setSynced(next)
                Store.recordings.first { all -> all.orEmpty().none { it.id == next.id && it.syncedAt == null } }
            }
            finished(null, 0)
            return false
        } catch (e: CloudException) {
            Log.w(TAG, "Sync failed", e)
            val failures = SyncPrefs.status.value.failures + 1
            finished(e.problem, failures)
            // Problems that only the user can solve are told at once, others when they last.
            if (failures == if (e.problem.passes) 4 else 1) Notifications.syncProblem(context, e.problem)
            return e.problem.passes
        } finally {
            _running.value = false
        }
    }

    private fun finished(problem: CloudProblem?, failures: Int) {
        val status = SyncPrefs.status.value
        if (status.kind != null) SyncPrefs.setStatus(status.copy(lastRun = System.currentTimeMillis(), problem = problem, failures = failures))
    }

    /** With seconds, so that two calls never share a name. */
    private fun cloudName(recording: Recording) =
        PhoneFolder.fileName(recording.person ?: recording.app?.ifEmpty { null } ?: "Call", recording.startedAt, "yyyy-MM-dd HH-mm-ss")

    private fun job(context: Context, id: Int) = JobInfo.Builder(id, ComponentName(context, SyncJob::class.java))

    private fun scheduler(context: Context) = context.getSystemService(JobScheduler::class.java)

    fun isAutomatic(jobId: Int) = jobId == AUTOMATIC
}

class SyncJob : JobService() {
    private val work = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        work[params.jobId] = CoroutineScope(Dispatchers.IO).launch {
            val again = Sync.run(applicationContext)
            jobFinished(params, again)
            // Trying again keeps the job. Otherwise plan the next one, which replaces it.
            if (!again && Sync.isAutomatic(params.jobId) && SyncPrefs.plan.value.whenTo != SyncWhen.AFTER_CALL) Sync.schedule(applicationContext)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work.remove(params.jobId)?.cancel()
        return true
    }
}
