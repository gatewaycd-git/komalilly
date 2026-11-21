// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The steps of going back online from offline mode, by hand ("Go online") or by itself (the app went offline at
 * start-up and the server answers again). Kept apart from the main screen so they can be tested.
 *
 * The server is asked once first: if it doesn't answer, the app stays offline (by hand, with a notice), so a
 * failed attempt never bounces the user to the login screen. Otherwise offline mode is switched off and the login
 * screen signs in again.
 */
class GoOnline(
    /** Pings the server once; true when it answered. Null when there is no heartbeat (the check is skipped). */
    private val checkServer: (suspend () -> Boolean)?,
    private val setOfflineMode: suspend (Boolean) -> Unit,
    private val notify: suspend (Notice) -> Unit,
    /** Opens the login screen; waits until the app's navigation is ready. */
    private val openLogin: suspend () -> Unit,
) {
    enum class Notice {
        /** By hand, and the server still doesn't answer. */
        STILL_UNREACHABLE,

        /** By itself: the server answered and the app is online again. */
        BACK_ONLINE,
    }

    private val checking = MutableStateFlow(false)

    /** A check is running; another "Go online" is ignored meanwhile. */
    val isChecking: StateFlow<Boolean> = checking.asStateFlow()

    /** Returns true when the app went online, false when it stayed offline or a check was already running. */
    suspend fun run(automatic: Boolean): Boolean {
        if (!checking.compareAndSet(expect = false, update = true)) return false
        try {
            val answered = checkServer?.invoke() ?: true
            if (answered) {
                setOfflineMode(false)
                if (automatic) notify(Notice.BACK_ONLINE)
                openLogin()
            } else if (!automatic) {
                // the automatic return just tries again on the next ping, without a notice
                notify(Notice.STILL_UNREACHABLE)
            }
            return answered
        } finally {
            checking.value = false
        }
    }
}
