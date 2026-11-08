package snd.komelia.heartbeat

/** What the user should be offered based on server reachability. */
data class HeartbeatState(
    /** Online, and the server hasn't responded for longer than the configured timeout. */
    val serverUnreachable: Boolean = false,
    /** Offline because the server was unreachable, and the server responds again. */
    val serverBack: Boolean = false,
)

/**
 * Pure state machine behind [ServerHeartbeat]: turns ping results into [HeartbeatState].
 *
 * - Online: reports [HeartbeatState.serverUnreachable] once no ping has succeeded for `timeoutMs`.
 *   Dismissing it suppresses the offer until the server responds again.
 * - Offline: when offline mode was entered automatically, reports [HeartbeatState.serverBack] as soon as
 *   a ping succeeds. Dismissing it suppresses the offer until the server goes away and comes back.
 */
class HeartbeatTracker(nowMs: Long) {
    private var lastSuccessMs = nowMs
    private var unreachableDismissed = false
    private var serverBackDismissed = false

    /** Starts tracking afresh, e.g. after switching between online and offline mode. */
    fun reset(nowMs: Long) {
        lastSuccessMs = nowMs
        unreachableDismissed = false
        serverBackDismissed = false
    }

    fun onPingResult(
        reachable: Boolean,
        nowMs: Long,
        isOffline: Boolean,
        autoOffline: Boolean,
        timeoutMs: Long,
    ): HeartbeatState {
        if (isOffline) {
            if (!reachable) serverBackDismissed = false
            val serverBack = autoOffline && reachable && !serverBackDismissed
            return HeartbeatState(serverBack = serverBack)
        }

        if (reachable) {
            lastSuccessMs = nowMs
            unreachableDismissed = false
            return HeartbeatState()
        }
        val unreachable = nowMs - lastSuccessMs >= timeoutMs && !unreachableDismissed
        return HeartbeatState(serverUnreachable = unreachable)
    }

    fun dismissUnreachable() {
        unreachableDismissed = true
    }

    fun dismissServerBack() {
        serverBackDismissed = true
    }
}
