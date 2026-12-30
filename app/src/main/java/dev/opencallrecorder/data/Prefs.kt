package dev.opencallrecorder.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.opencallrecorder.CallTracker
import dev.opencallrecorder.audio.AudioSources
import dev.opencallrecorder.audio.Quality
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object Prefs {
    private lateinit var prefs: SharedPreferences
    private var knownSource: Int? = null

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        knownSource = AudioSources.knownForThisPhone(context)
        _look.value = Look.entries.firstOrNull { it.name == prefs.getString("look", null) } ?: Look.PHONE
    }

    var recordAutomatically: Boolean
        get() = prefs.getBoolean("auto", true)
        set(value) = prefs.edit { putBoolean("auto", value) }

    enum class Look { PHONE, LIGHT, DARK }

    private val _look = MutableStateFlow(Look.PHONE)
    val look: StateFlow<Look> = _look

    fun setLook(value: Look) {
        prefs.edit { putString("look", value.name) }
        _look.value = value
    }

    /** Also save every recording where file managers and music apps can see it. */
    var folderCopy: Boolean
        get() = prefs.getBoolean("folder_copy", false)
        set(value) = prefs.edit { putBoolean("folder_copy", value) }

    /** Jump over the parts of a recording where nobody speaks. */
    var skipSilence: Boolean
        get() = prefs.getBoolean("skip_silence", false)
        set(value) = prefs.edit { putBoolean("skip_silence", value) }

    /** Ask GitHub once a day whether there is a new version. */
    var checkUpdates: Boolean
        get() = prefs.getBoolean("check_updates", false)
        set(value) = prefs.edit { putBoolean("check_updates", value) }

    /** The version the user was last notified about. */
    var updateTold: String?
        get() = prefs.getString("update_told", null)
        set(value) = prefs.edit { putString("update_told", value) }

    /** Also record internet calls, such as WhatsApp's. */
    var recordApps: Boolean
        get() = prefs.getBoolean("apps", true)
        set(value) = prefs.edit { putBoolean("apps", value) }

    /** Record only the people in [chosen] instead of everyone. */
    var onlyChosen: Boolean
        get() = prefs.getBoolean("only_chosen", false)
        set(value) = prefs.edit { putBoolean("only_chosen", value) }

    var chosen: List<Person>
        get() = prefs.getString("chosen", null)?.let(Person::fromJson).orEmpty()
        set(value) = prefs.edit { putString("chosen", Person.toJson(value)) }

    /** Whether to record this call without being asked. */
    fun wants(call: CallTracker.Call): Boolean =
        recordAutomatically && (!onlyChosen || chosen.any { it.isOnCall(call.number, call.name) })

    var boost: Boolean
        get() = prefs.getBoolean("boost", true)
        set(value) = prefs.edit { putBoolean("boost", value) }

    var quality: Quality
        get() = Quality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: Quality.CLEAR
        set(value) = prefs.edit { putString("quality", value.name) }

    /** The microphone mode the user settled on, or null for automatic. */
    var source: Int?
        get() = prefs.getInt("source", -1).takeIf { it >= 0 }
        set(value) {
            prefs.edit { putInt("source", value ?: -1) }
            if (value != null) blockedSources -= value
        }

    /** Modes that Android muted in an earlier call where another one worked. Trying them again would lose the start of the call. */
    private var blockedSources: Set<Int>
        get() = prefs.getStringSet("blocked", null).orEmpty().map { it.toInt() }.toSet()
        set(value) = prefs.edit { putStringSet("blocked", value.map { it.toString() }.toSet()) }

    fun rememberBlocked(sources: Set<Int>) {
        if (sources.isEmpty()) return
        blockedSources += sources
        if (source in sources) prefs.edit { remove("source") }
    }

    var setupSeen: Boolean
        get() = prefs.getBoolean("setup_seen", false)
        set(value) = prefs.edit { putBoolean("setup_seen", value) }

    /** The call in progress, kept so that it can be resumed if Android restarts the app during it. */
    var ongoingCall: CallTracker.Call?
        get() = if (prefs.contains("call_incoming")) {
            CallTracker.Call(
                prefs.getBoolean("call_incoming", false), prefs.getString("call_number", null),
                prefs.getString("call_app", null), prefs.getString("call_name", null),
            )
        } else {
            null
        }
        set(value) = prefs.edit {
            if (value == null) {
                remove("call_incoming")
                remove("call_number")
                remove("call_app")
                remove("call_name")
            } else {
                putBoolean("call_incoming", value.incoming)
                putString("call_number", value.number)
                putString("call_app", value.app)
                putString("call_name", value.name)
            }
        }

    fun sourcesToTry(): List<Int> {
        val all = AudioSources.startingWith(source ?: knownSource)
        return (all - blockedSources).ifEmpty { all }
    }
}
