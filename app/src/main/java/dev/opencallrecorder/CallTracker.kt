package dev.opencallrecorder

/** Turns Android's phone-state broadcasts into "a call started" and "the call ended". */
class CallTracker {
    enum class State { IDLE, RINGING, OFFHOOK }

    /** [app] is null for a SIM call, and empty for an internet call in an app we do not know. */
    data class Call(val incoming: Boolean, val number: String?, val app: String? = null, val name: String? = null)

    var call: Call? = null
        private set

    private var ringingNumber: String? = null
    private var wasRinging = false

    /** Picks up a call that was already under way, after Android restarted the app in the middle of it. */
    fun resume(ongoing: Call) {
        call = ongoing
    }

    fun startAppCall(note: CallNote?) {
        call = Call(incoming = false, number = null, app = note?.app.orEmpty(), name = note?.name)
    }

    /** Adds what a notification says during the call. Returns true if it was news. A second caller does not rename the call. */
    fun describeAppCall(note: CallNote): Boolean {
        val current = call ?: return false
        val fits = current.app == "" || current.app == note.app
        if (!fits || current.name != null || (current.app == note.app && note.name == null)) return false
        call = current.copy(app = note.app, name = note.name)
        return true
    }

    /** Keeps what is known about a SIM call that may be ringing at the same time. */
    fun endAppCall() {
        call = null
    }

    /**
     * Returns true when the call has just started. The same state arrives twice (once without the number),
     * and a second caller can ring during a call; neither starts a new call.
     */
    fun update(state: State, number: String?): Boolean {
        val known = number?.takeIf { it.isNotBlank() }
        val current = call
        return when (state) {
            State.RINGING -> {
                if (current == null || current.app != null) {
                    wasRinging = true
                    ringingNumber = known ?: ringingNumber
                }
                false
            }
            State.OFFHOOK -> {
                if (current == null) {
                    call = Call(incoming = wasRinging, number = known ?: ringingNumber)
                    true
                } else {
                    if (current.number == null && known != null) call = current.copy(number = known)
                    false
                }
            }
            State.IDLE -> {
                if (current?.app == null) call = null
                wasRinging = false
                ringingNumber = null
                false
            }
        }
    }
}
