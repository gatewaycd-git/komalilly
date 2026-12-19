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
    /**
     * fork (10 Dec): online, and the server answers, but slowly (see `SlowAnswers`). Pages and covers will take
     * longer; nothing is wrong enough to do anything.
     */
    val slow: Boolean = false,
    /** fork (19 Dec): the last check was refused for the server's certificate (expired, another name, not trusted). */
    val certificateRefused: Boolean = false,
)

/**
 * Pure state machine behind [ServerHeartbeat]: turns ping results into [HeartbeatState].
 *
 * - Online: reports [HeartbeatState.serverUnreachable] once pings have failed for `timeoutMs`, counted from the first
 *   failed one, and at least two in a row have failed. fork: it counted from the last answer, so a server that stopped
 *   answering just before a ping was due counted the time it was still fine (up to one ping interval, ~10 s): a 6 s
 *   network cut switched to the downloads with a 15 s setting. And one slow ping (it waits up to 8 s) counted as the
 *   server being down while the server answered the next one.
 *   Dismissing it suppresses the offer until the server responds again.
 * - Offline: only tracks [HeartbeatState.serverReachable]; it never offers to go back online.
 */
class HeartbeatTracker {
    private var unreachableDismissed = false
    private var failuresInARow = 0

    /** When the first of [failuresInARow] came in. */
    private var failingSinceMs = 0L

    /** Starts tracking afresh, e.g. after switching between online and offline mode. */
    fun reset() {
        unreachableDismissed = false
        failuresInARow = 0
    }

    /** Counts afresh from the next failed ping, as after an answer. */
    fun answered() {
        failuresInARow = 0
    }

    fun onPingResult(
        reachable: Boolean,
        nowMs: Long,
        isOffline: Boolean,
        timeoutMs: Long,
    ): HeartbeatState {
        if (isOffline) return HeartbeatState(serverReachable = reachable)

        if (reachable) {
            unreachableDismissed = false
            failuresInARow = 0
            return HeartbeatState(serverReachable = true)
        }
        if (failuresInARow == 0) failingSinceMs = nowMs
        failuresInARow++
        val down = nowMs - failingSinceMs >= timeoutMs && failuresInARow >= FAILURES_FOR_DOWN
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

    private companion object {
        const val FAILURES_FOR_DOWN = 2
    }

    /** Undoes [dismissUnreachable]: the user asked to see the offer again. */
    fun reofferUnreachable() {
        unreachableDismissed = false
    }
}
