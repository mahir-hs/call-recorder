package dev.opencallrecorder

/** Turns Android's phone-state broadcasts into "a call started" and "the call ended". */
class CallTracker {
    enum class State { IDLE, RINGING, OFFHOOK }

    data class Call(val incoming: Boolean, val number: String?)

    var call: Call? = null
        private set

    private var ringingNumber: String? = null
    private var wasRinging = false

    /** Picks up a call that was already under way, after Android restarted the app in the middle of it. */
    fun resume(ongoing: Call) {
        call = ongoing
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
                if (current == null) {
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
                call = null
                wasRinging = false
                ringingNumber = null
                false
            }
        }
    }
}
