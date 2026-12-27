package dev.opencallrecorder

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Parcelable
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat
import dev.opencallrecorder.data.Prefs

/** What a calling app's notification said about a call. */
data class CallNote(val app: String, val name: String?, val seenAt: Long)

object CallApps {
    /** Only these apps' notifications are ever delivered to us. Calls in other apps are recorded without a name. */
    val names = mapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "com.facebook.orca" to "Messenger",
        "com.facebook.mlite" to "Messenger Lite",
        "com.instagram.android" to "Instagram",
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X",
        "org.thoughtcrime.securesms" to "Signal",
        "com.viber.voip" to "Viber",
        "com.imo.android.imoim" to "imo",
        "com.google.android.apps.tachyon" to "Google Meet",
        "com.google.android.apps.meetings" to "Google Meet",
        "com.microsoft.teams" to "Teams",
        "us.zoom.videomeetings" to "Zoom",
        "com.discord" to "Discord",
        "com.snapchat.android" to "Snapchat",
        "com.skype.raider" to "Skype",
        "jp.naver.line.android" to "LINE",
        "com.tencent.mm" to "WeChat",
        "com.kakao.talk" to "KakaoTalk",
        "com.zing.zalo" to "Zalo",
        "im.thebot.messenger" to "BOTIM",
        "com.Slack" to "Slack",
    )

    /** Reads who a call is with. Returns null for every notification that is not about a call. */
    fun read(event: AccessibilityEvent, now: Long): CallNote? =
        read(event.packageName?.toString(), event.parcelableData as? Notification ?: return null, now)

    fun read(packageName: String?, notification: Notification, now: Long): CallNote? {
        val app = names[packageName] ?: return null
        val extras = notification.extras
        val callStyle = extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("CallStyle") == true
        // Some apps do not mark the notification of a call that is under way, but it stays and counts the time.
        val counting = notification.flags and Notification.FLAG_ONGOING_EVENT != 0 && extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        if (notification.category != Notification.CATEGORY_CALL && !callStyle && !counting) return null
        val person = if (Build.VERSION.SDK_INT >= 31) {
            @Suppress("DEPRECATION") // The typed version crashes on Android 13.
            (extras.getParcelable<Parcelable>(Notification.EXTRA_CALL_PERSON) as? Person)?.name
        } else {
            null
        }
        val candidates = listOf(person, extras.getCharSequence(Notification.EXTRA_TITLE), extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))
        return CallNote(app, candidates.firstNotNullOfOrNull { nameIn(it?.toString(), app) }, now)
    }

    /** Some titles only say that there is a call. A wrong name is worse than none. */
    fun nameIn(title: String?, app: String): String? {
        val text = title?.filterNot { Character.getType(it) == Character.FORMAT.toInt() }?.trim().orEmpty()
        val generic = text.equals(app, ignoreCase = true) || about.containsMatchIn(text)
        return text.takeIf { it.isNotEmpty() && !generic }
    }

    private val about = Regex("""\b(call|calls|calling|ringing|connecting|ongoing)\b""", RegexOption.IGNORE_CASE)
}

/**
 * Optional, for names that [CallService] misses: Android tells accessibility services about new notifications only,
 * and many apps name the caller in an update to an older one. With this the current notifications can be looked up.
 */
class CallNames : NotificationListenerService() {
    override fun onListenerConnected() {
        connected = this
    }

    override fun onListenerDisconnected() {
        connected = null
    }

    override fun onNotificationPosted(posted: StatusBarNotification) {
        if (Prefs.recordApps) CallApps.read(posted.packageName, posted.notification, System.currentTimeMillis())?.let { onNote?.invoke(it) }
    }

    companion object {
        private var connected: CallNames? = null

        /** Set by [CallService]. Called on the main thread. */
        var onNote: ((CallNote) -> Unit)? = null

        /** What the notifications say about a call now, preferring one that names somebody. */
        fun now(): CallNote? = runCatching {
            connected?.activeNotifications.orEmpty()
                .sortedByDescending { it.postTime }
                .mapNotNull { CallApps.read(it.packageName, it.notification, System.currentTimeMillis()) }
                .let { notes -> notes.firstOrNull { it.name != null } ?: notes.firstOrNull() }
        }.getOrNull()

        fun isAllowed(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        fun settings(context: Context): Intent = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, CallNames::class.java).flattenToString())
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
    }
}

/**
 * Notices internet calls in any app. Android tells every app that the phone is in a voice call mode, but not
 * which app asked for it.
 */
class AppCallWatcher(context: Context, private val handler: Handler, private val onChange: (Boolean) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var watching = false
    private var scheduled = false
    private var quietChecks = 0

    var talking = false
        private set

    val inCallMode get() = audio.mode == AudioManager.MODE_IN_COMMUNICATION

    private val check = Runnable {
        scheduled = false
        // A SIM call that rings during an internet call takes over the mode until it is answered or declined.
        val now = inCallMode || (talking && audio.mode == AudioManager.MODE_RINGTONE)
        when {
            now == talking -> quietChecks = 0
            // Apps can leave the mode for a moment when the sound moves to another device.
            !now && ++quietChecks < 2 -> Unit
            else -> {
                quietChecks = 0
                talking = now
                onChange(now)
            }
        }
        if (talking) schedule(1500)
    }

    private val modeListener: Any? = if (Build.VERSION.SDK_INT >= 31) newModeListener() else null

    // Before Android 12 the mode itself cannot be watched, but a call always starts using the microphone or speaker.
    private val recordingListener = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>?) = schedule(800)
    }
    private val playbackListener = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>?) = schedule(800)
    }

    @RequiresApi(31)
    private fun newModeListener() = AudioManager.OnModeChangedListener { schedule(800) }

    /** Give [alreadyTalking] when resuming a call that was being recorded before a restart. */
    fun start(alreadyTalking: Boolean = false) {
        if (watching) return
        watching = true
        talking = alreadyTalking
        if (Build.VERSION.SDK_INT >= 31) {
            audio.addOnModeChangedListener({ handler.post(it) }, modeListener as AudioManager.OnModeChangedListener)
        } else {
            audio.registerAudioRecordingCallback(recordingListener, handler)
            audio.registerAudioPlaybackCallback(playbackListener, handler)
        }
        schedule(800)
    }

    fun stop() {
        if (!watching) return
        watching = false
        if (Build.VERSION.SDK_INT >= 31) {
            audio.removeOnModeChangedListener(modeListener as AudioManager.OnModeChangedListener)
        } else {
            audio.unregisterAudioRecordingCallback(recordingListener)
            audio.unregisterAudioPlaybackCallback(playbackListener)
        }
        handler.removeCallbacks(check)
        scheduled = false
        talking = false
        quietChecks = 0
    }

    private fun schedule(delay: Long) {
        if (scheduled || !watching) return
        scheduled = true
        handler.postDelayed(check, delay)
    }
}
