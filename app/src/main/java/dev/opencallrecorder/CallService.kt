package dev.opencallrecorder

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.opencallrecorder.audio.CallRecorder
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Watches for calls and records them.
 *
 * It is an accessibility service because Android silences the microphone for every other kind of app during
 * a call. It asks for no accessibility events and cannot read the screen.
 */
class CallService : AccessibilityService() {
    private class Active(val startedAt: Long, val recorder: CallRecorder)

    private val handler = Handler(Looper.getMainLooper())
    private val tracker = CallTracker()
    private var active: Active? = null
    private var registered = false

    private val phoneState = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            @Suppress("DEPRECATION") // The replacement needs us to be the call screening app.
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_RINGING -> tracker.update(CallTracker.State.RINGING, number)
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    handler.removeCallbacks(endCall)
                    val started = tracker.update(CallTracker.State.OFFHOOK, number)
                    Prefs.ongoingCall = tracker.call
                    if (started) onCallStarted() else reportNumber()
                }
                TelephonyManager.EXTRA_STATE_IDLE -> endCall.run()
            }
        }
    }

    private val buttons = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (tracker.call == null) return
            when (intent.action) {
                ACTION_RECORD -> startRecording()
                ACTION_STOP -> {
                    stopRecording()
                    Notifications.show(context, Notifications.CALL_ID, Notifications.notRecording(context))
                }
            }
        }
    }

    /** With two SIMs, one can report idle while the other is still in a call, so ask before stopping. */
    private val endCall = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            if (tracker.call != null && isInCall()) {
                handler.postDelayed(this, 1000)
                return
            }
            stopRecording()
            tracker.update(CallTracker.State.IDLE, null)
            Prefs.ongoingCall = null
            Notifications.cancelCall(this@CallService)
        }
    }

    override fun onServiceConnected() {
        if (!registered) {
            ContextCompat.registerReceiver(
                this, phoneState, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
                // The sender is the phone process. Android does not let other apps send this broadcast.
                ContextCompat.RECEIVER_EXPORTED,
            )
            ContextCompat.registerReceiver(
                this, buttons, IntentFilter(ACTION_RECORD).apply { addAction(ACTION_STOP) },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            registered = true
            resumeAfterRestart()
        }
        _running.value = true
    }

    /** Android restarts us if it killed the app during a call, and still shows the old notification. */
    private fun resumeAfterRestart() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        Notifications.cancelCall(this)
        val interrupted = Prefs.ongoingCall ?: return
        if (isInCall()) {
            tracker.resume(interrupted)
            onCallStarted()
        } else {
            Prefs.ongoingCall = null
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(endCall)
        stopRecording()
        Notifications.cancelCall(this)
        if (registered) {
            unregisterReceiver(phoneState)
            unregisterReceiver(buttons)
        }
        _running.value = false
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    private fun onCallStarted() {
        if (Prefs.recordAutomatically) {
            startRecording()
        } else {
            Notifications.show(this, Notifications.CALL_ID, Notifications.notRecording(this))
        }
    }

    private fun reportNumber() {
        val number = tracker.call?.number ?: return
        active?.let { Store.setNumber(it.startedAt, number) }
    }

    private fun startRecording() {
        val call = tracker.call ?: return
        if (active != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Notifications.problem(this, R.string.problem_not_recorded, R.string.problem_no_microphone)
            return
        }

        val startedAt = System.currentTimeMillis()
        goForeground(startedAt)
        Store.begin(startedAt, call.incoming, call.number)
        val app = applicationContext
        val recorder = CallRecorder(
            Store.rawFile(startedAt), Prefs.sourcesToTry(), Prefs.quality, Prefs.boost,
        ) { result ->
            handler.post { onRecorderFinished(app, startedAt, result) }
        }
        active = Active(startedAt, recorder)
        recorder.start()
        _recordingSince.value = startedAt
    }

    private fun stopRecording() {
        val current = active ?: return
        active = null
        current.recorder.finish()
        _recordingSince.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    /** Also reached when the recorder gives up by itself, for example because the storage is full. */
    private fun onRecorderFinished(app: Context, startedAt: Long, result: CallRecorder.Result) {
        if (active?.startedAt == startedAt) stopRecording()
        if (result.heard) Prefs.rememberBlocked(result.blocked)
        Store.finish(startedAt, result) { saved ->
            when {
                !saved || result.error != null ->
                    Notifications.problem(app, R.string.problem_not_recorded, R.string.problem_failed)
                !result.heard ->
                    Notifications.problem(app, R.string.problem_silent, R.string.problem_silent_text)
            }
        }
    }

    /**
     * Android binds accessibility services with microphone access, so recording works either way. Being in the
     * foreground also protects the call from being cut short, but some versions refuse it from the background.
     */
    private fun goForeground(startedAt: Long) {
        val notification = Notifications.recording(this, startedAt)
        try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, Notifications.CALL_ID, notification, type)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not enter the foreground", e)
            Notifications.show(this, Notifications.CALL_ID, notification)
        }
    }

    private fun isInCall(): Boolean = try {
        getSystemService(TelecomManager::class.java).isInManagedCall
    } catch (e: SecurityException) {
        false
    }

    companion object {
        const val ACTION_RECORD = "dev.opencallrecorder.RECORD"
        const val ACTION_STOP = "dev.opencallrecorder.STOP"
        private const val TAG = "CallService"

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running

        private val _recordingSince = MutableStateFlow<Long?>(null)

        /** When the current recording began, or null. */
        val recordingSince: StateFlow<Long?> = _recordingSince
    }
}
