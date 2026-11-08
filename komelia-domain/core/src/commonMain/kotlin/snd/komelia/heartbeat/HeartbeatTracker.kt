package snd.komelia.heartbeat

/** Server reachability as seen by [ServerHeartbeat]. */
data class HeartbeatState(
    /** Online, and the server hasn't responded for longer than the configured timeout. */
    val serverUnreachable: Boolean = false,
    /**
     * Result of the latest ping, online or offline; null until the first ping after a mode change.
     * Display only: going back online is always the user's decision.
     */
    val serverReachable: Boolean? = null,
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
        val unreachable = nowMs - lastSuccessMs >= timeoutMs && !unreachableDismissed
        return HeartbeatState(serverUnreachable = unreachable, serverReachable = false)
    }

    fun dismissUnreachable() {
        unreachableDismissed = true
    }
}
