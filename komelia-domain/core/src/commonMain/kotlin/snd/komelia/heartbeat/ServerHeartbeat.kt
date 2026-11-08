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

/**
 * Periodically pings the Komga server while a user is logged in.
 *
 * Online, it raises [HeartbeatState.serverUnreachable] when the server hasn't answered for the configured
 * timeout, so the UI can offer offline mode. Offline, it only pings when offline mode was entered
 * automatically ([markAutoOffline]) and raises [HeartbeatState.serverBack] when the server answers again.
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
                    if (offline && !auto) return@collectLatest // user chose offline mode, don't nag
                    runLoop(offline, auto)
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

    fun dismissServerBack() {
        tracker.dismissServerBack()
        _state.value = _state.value.copy(serverBack = false)
    }

    private suspend fun runLoop(offline: Boolean, auto: Boolean) {
        while (true) {
            val timeout = unreachableTimeoutSeconds.first().coerceAtLeast(1).seconds
            val reachable = probe()
            _state.value = tracker.onPingResult(
                reachable = reachable,
                nowMs = nowMs(),
                isOffline = offline,
                autoOffline = auto,
                timeoutMs = timeout.inWholeMilliseconds,
            )
            delay(intervalFor(timeout))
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
