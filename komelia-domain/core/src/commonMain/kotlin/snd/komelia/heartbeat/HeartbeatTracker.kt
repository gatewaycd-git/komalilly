// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

/** Server reachability as seen by [ServerHeartbeat]. */
data class HeartbeatState(
    /** Online, the server hasn't responded for longer than the configured timeout, and the offer wasn't dismissed. */
    val serverUnreachable: Boolean = false,
    /**
     * Online and the server hasn't responded for longer than the configured timeout, even if the offer was
     * dismissed. Drives the persistent "Can't reach the server" bar; clears as soon as the server answers.
     */
    val serverDown: Boolean = false,
    /**
     * Online, the latest ping failed, but the timeout hasn't passed yet: the app is retrying. Shown as a
     * "reconnecting" hint so the wait doesn't look like a hang; becomes [serverDown] if it lasts.
     */
    val reconnecting: Boolean = false,
    /**
     * Result of the latest ping, online or offline; null until the first ping after a mode change.
     * Display only: going back online is always the user's decision.
     */
    val serverReachable: Boolean? = null,
    /** Online, and the server answers but refuses the sign-in: it ran out, or the password was changed. */
    val signInNeeded: Boolean = false,
)

/**
 * Pure state machine behind [ServerHeartbeat]: turns ping results into [HeartbeatState].
 *
 * - Online: reports [HeartbeatState.serverUnreachable] once no ping has succeeded for `timeoutMs`.
 *   Dismissing it suppresses the offer until the server responds again.
 * - Offline: only tracks [HeartbeatState.serverReachable]; it never offers to go back online.
 */
class HeartbeatTracker(nowMs: Long) {
    private var lastSuccessMs = nowMs
    private var unreachableDismissed = false

    /** Starts tracking afresh, e.g. after switching between online and offline mode. */
    fun reset(nowMs: Long) {
        lastSuccessMs = nowMs
        unreachableDismissed = false
    }

    /** Counts from now again, as after an answer. */
    fun answeredAt(nowMs: Long) {
        lastSuccessMs = nowMs
    }

    fun onPingResult(
        reachable: Boolean,
        nowMs: Long,
        isOffline: Boolean,
        timeoutMs: Long,
    ): HeartbeatState {
        if (isOffline) return HeartbeatState(serverReachable = reachable)

        if (reachable) {
            lastSuccessMs = nowMs
            unreachableDismissed = false
            return HeartbeatState(serverReachable = true)
        }
        val down = nowMs - lastSuccessMs >= timeoutMs
        return HeartbeatState(
            serverUnreachable = down && !unreachableDismissed,
            serverDown = down,
            reconnecting = !down,
            serverReachable = false,
        )
    }

    fun dismissUnreachable() {
        unreachableDismissed = true
    }

    /** Undoes [dismissUnreachable]: the user asked to see the offer again. */
    fun reofferUnreachable() {
        unreachableDismissed = false
    }
}
