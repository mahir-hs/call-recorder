package dev.opencallrecorder

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder.AudioSource
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.opencallrecorder.audio.CallRecorder
import dev.opencallrecorder.data.Bookmark
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A recording the user started by hand. [forCall] means that it waits for a call to end. */
data class Voice(val startedAt: Long, val paused: Boolean = false, val forCall: Boolean = false, val bookmarks: List<Int> = emptyList())

/** Records meetings, lectures and thoughts with the Record button. It has nothing to do with calls, except that it makes way for them. */
class VoiceService : Service() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = _state.value
        when (intent?.action) {
            START -> if (now == null) begin()
            STOP -> finish()
            PAUSE -> if (now != null) change(now.copy(paused = true))
            RESUME -> if (now != null && !callGoing) change(now.copy(paused = false, forCall = false))
            BOOKMARK -> if (now != null) {
                change(now.copy(bookmarks = now.bookmarks + elapsedMs.toInt()))
                Store.setLiveBookmarks(now.startedAt, _state.value!!.bookmarks.map { Bookmark(it, "") })
            }
        }
        if (_state.value == null) stopSelf()
        return START_NOT_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        finish()
        instance = null
        super.onDestroy()
    }

    private fun begin() {
        val voice = Voice(System.currentTimeMillis())
        try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, Notifications.VOICE_ID, Notifications.voice(this, voice, 0), type)
        } catch (e: RuntimeException) {
            Log.e("VoiceService", "Could not start", e)
            Notifications.problem(this, R.string.voice_not_recorded, R.string.problem_failed)
            return
        }
        Store.beginVoice(voice.startedAt)
        val app = applicationContext
        recorder = CallRecorder(Store.rawFile(voice.startedAt), sources, Prefs.quality, Prefs.boost) { result ->
            handler.post {
                if (_state.value?.startedAt == voice.startedAt) finish() // It gave up by itself.
                Store.finish(voice.startedAt, result) { saved ->
                    if (!saved || result.error != null) Notifications.problem(app, R.string.voice_not_recorded, R.string.problem_failed)
                }
            }
        }.also { it.start() }
        _state.value = voice
        RecordWidget.refresh(this)
    }

    private fun change(voice: Voice) {
        recorder?.paused = voice.paused
        _state.value = voice
        Notifications.show(this, Notifications.VOICE_ID, Notifications.voice(this, voice, elapsedMs))
        RecordWidget.refresh(this)
    }

    private fun finish() {
        if (_state.value == null) return
        recorder?.finish()
        recorder = null
        _state.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        RecordWidget.refresh(this)
        stopSelf()
    }

    companion object {
        private const val START = "start"
        const val STOP = "stop"
        const val PAUSE = "pause"
        const val RESUME = "resume"
        const val BOOKMARK = "bookmark"

        private val sources = listOf(AudioSource.MIC, AudioSource.VOICE_RECOGNITION, AudioSource.CAMCORDER)

        private var instance: VoiceService? = null
        private var recorder: CallRecorder? = null
        private var callGoing = false

        private val _state = MutableStateFlow<Voice?>(null)

        /** The recording under way, or null. */
        val state: StateFlow<Voice?> = _state

        /** How much is recorded so far, without the pauses. */
        val elapsedMs: Long get() = recorder?.recordedMs ?: 0

        /** Only while the app is on the screen, or Android refuses the microphone. Returns false if it cannot start now. */
        fun start(context: Context): Boolean {
            if (_state.value != null) return true
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
            if (callGoing) {
                Toast.makeText(context, R.string.voice_during_call, Toast.LENGTH_LONG).show()
                return false
            }
            ContextCompat.startForegroundService(context, intent(context, START))
            return true
        }

        fun send(context: Context, action: String) {
            // Without a recording there is nothing to do, and Android may refuse to start the service.
            if (_state.value != null) context.startService(intent(context, action))
        }

        fun intent(context: Context, action: String): Intent = Intent(context, VoiceService::class.java).setAction(action)

        /** Android gives the microphone to the call, so this would only record silence. */
        fun callStarted() {
            callGoing = true
            val now = _state.value ?: return
            if (!now.paused) instance?.change(now.copy(paused = true, forCall = true))
        }

        fun callEnded() {
            callGoing = false
            val now = _state.value ?: return
            if (now.forCall) instance?.change(now.copy(paused = false, forCall = false))
        }
    }
}
