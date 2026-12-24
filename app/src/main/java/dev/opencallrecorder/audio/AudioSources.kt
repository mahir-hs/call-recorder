package dev.opencallrecorder.audio

import android.content.Context
import android.media.MediaRecorder.AudioSource
import android.os.Build
import org.json.JSONArray

/** Android's microphone modes. Which one hears the other person best differs from phone to phone. */
object AudioSources {
    /** In the order we try them. Android 10+ only lets an accessibility service listen in a call through VOICE_RECOGNITION. */
    fun candidates(sdk: Int = Build.VERSION.SDK_INT): List<Int> = buildList {
        // Both sides directly. Works on some phones up to Android 9; blocked for normal apps after that.
        if (sdk < 29) add(AudioSource.VOICE_CALL)
        add(AudioSource.VOICE_RECOGNITION)
        add(AudioSource.MIC)
        add(AudioSource.VOICE_COMMUNICATION)
        add(AudioSource.CAMCORDER)
    }

    fun startingWith(preferred: Int?, all: List<Int> = candidates()): List<Int> =
        if (preferred == null || preferred !in all) all else listOf(preferred) + (all - preferred)

    /** The one to try after [source] did not catch both voices, or null when none are left. */
    fun after(source: Int, all: List<Int> = candidates(), blocked: Set<Int> = emptySet()): Int? =
        all.drop(all.indexOf(source) + 1).firstOrNull { it !in blocked }

    /** The best mode reported for this phone in assets/phones.json, if someone has tested it. */
    fun knownForThisPhone(context: Context): Int? = runCatching {
        val phones = JSONArray(context.assets.open("phones.json").bufferedReader().use { it.readText() })
        (0 until phones.length()).map(phones::getJSONObject).firstOrNull {
            it.getString("manufacturer").equals(Build.MANUFACTURER, ignoreCase = true) &&
                it.getString("model").equals(Build.MODEL, ignoreCase = true)
        }?.let { byName(it.getString("source")) }
    }.getOrNull()

    private fun byName(name: String): Int? = when (name) {
        "VOICE_CALL" -> AudioSource.VOICE_CALL
        "VOICE_RECOGNITION" -> AudioSource.VOICE_RECOGNITION
        "MIC" -> AudioSource.MIC
        "VOICE_COMMUNICATION" -> AudioSource.VOICE_COMMUNICATION
        "CAMCORDER" -> AudioSource.CAMCORDER
        else -> null
    }
}
