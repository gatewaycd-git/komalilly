// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.ServerResponseException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger { }
private val DEFAULT_INTERVAL = 10.seconds
private val MIN_INTERVAL = 3.seconds
private val PING_TIMEOUT = 8.seconds
private val OFFLINE_INTERVAL = 30.seconds

/**
 * Periodically pings the Komga server while a user is logged in.
 *
 * Online, it raises [HeartbeatState.serverUnreachable] when the server hasn't answered for the configured
 * timeout, so the UI can offer offline mode. Offline, it keeps pinging at a slow pace only to report
 * [HeartbeatState.serverReachable] for display; it never switches or offers to switch back online by itself.
 * Use [checkNow] when the user asks to go online.
 *
 * Any HTTP response below 500 (including 401) counts as reachable: the server is up even if the session
 * is not valid. Network errors, timeouts and 5xx responses count as unreachable.
 */
class ServerHeartbeat(
    private val ping: suspend () -> Unit,
    private val isLoggedIn: Flow<Boolean>,
    private val isOffline: Flow<Boolean>,
    private val unreachableTimeoutSeconds: Flow<Int>,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val tracker = HeartbeatTracker(nowMs())
    private val autoOffline = MutableStateFlow(false)
    private val _state = MutableStateFlow(HeartbeatState())
    val state: StateFlow<HeartbeatState> = _state.asStateFlow()

    /** Whether the current offline session was entered automatically because the server was unreachable. */
    val isAutoOffline: StateFlow<Boolean> = autoOffline.asStateFlow()

    fun start() {
        scope.launch {
            var previousOffline: Boolean? = null
            combine(isLoggedIn, isOffline, autoOffline) { loggedIn, offline, auto -> Triple(loggedIn, offline, auto) }
                .distinctUntilChanged()
                .collectLatest { (loggedIn, offline, auto) ->
                    tracker.reset(nowMs())
                    _state.value = HeartbeatState()
                    // the auto-offline session ends when going back online. Only clear on an actual
                    // offline -> online transition: markAutoOffline() may run before the offline flag is stored
                    if (previousOffline == true && !offline && auto) autoOffline.value = false
                    previousOffline = offline
                    if (!loggedIn) return@collectLatest
                    runLoop(offline)
                }
        }
    }

    /** Call when switching to offline mode because the server could not be reached. */
    fun markAutoOffline() {
        autoOffline.value = true
    }

    fun dismissUnreachable() {
        tracker.dismissUnreachable()
        _state.value = _state.value.copy(serverUnreachable = false)
    }

    /** Shows the "Can't reach the server" offer again (the user tapped the server-down bar). */
    fun reofferUnreachable() {
        tracker.reofferUnreachable()
        _state.value = _state.value.copy(serverUnreachable = _state.value.serverDown)
    }

    /** Pings the server once, right now, and updates [HeartbeatState.serverReachable]. */
    suspend fun checkNow(): Boolean {
        val reachable = probe()
        _state.value = _state.value.copy(serverReachable = reachable)
        return reachable
    }

    private suspend fun runLoop(offline: Boolean) {
        while (true) {
            val timeout = unreachableTimeoutSeconds.first().coerceAtLeast(1).seconds
            val reachable = probe()
            _state.value = tracker.onPingResult(
                reachable = reachable,
                nowMs = nowMs(),
                isOffline = offline,
                timeoutMs = timeout.inWholeMilliseconds,
            )
            delay(if (offline) OFFLINE_INTERVAL else intervalFor(timeout))
        }
    }

    private suspend fun probe(): Boolean {
        return withTimeoutOrNull(PING_TIMEOUT) {
            try {
                ping()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!isServerUnreachable(e)) logger.warn(e) { "Unexpected heartbeat error, treating server as up" }
                !isServerUnreachable(e)
            }
        } ?: false
    }
}

/**
 * Whether [e] means the server could not be reached: network errors, timeouts and 5xx responses.
 * Any other HTTP response (3xx/4xx, including 401) means the server is up.
 */
fun isServerUnreachable(e: Throwable): Boolean = when (e) {
    is snd.komelia.http.PlainHttpNotAllowedException -> false // refused by the app itself, not the network
    is ServerResponseException -> true
    is HttpRequestTimeoutException -> true
    is ResponseException -> false
    is IOException -> true
    else -> false
}

/** Ping often enough to notice an outage within roughly the configured timeout. */
internal fun intervalFor(timeout: Duration): Duration {
    if (timeout >= DEFAULT_INTERVAL * 2) return DEFAULT_INTERVAL
    return max(MIN_INTERVAL.inWholeMilliseconds, min(DEFAULT_INTERVAL.inWholeMilliseconds, timeout.inWholeMilliseconds / 2))
        .milliseconds
}
