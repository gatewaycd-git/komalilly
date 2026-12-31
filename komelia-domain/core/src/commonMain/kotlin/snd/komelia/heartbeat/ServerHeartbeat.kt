// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import snd.komelia.http.isCertificateFailure
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Clock
import kotlin.time.Duration
import snd.komelia.offline.isSignInPageInFront
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val logger = KotlinLogging.logger("snd.komelia.heartbeat.ServerHeartbeat")
private val DEFAULT_INTERVAL = 10.seconds
private val MIN_INTERVAL = 3.seconds

/** After [ServerHeartbeat.wake] (the app is back in front): ping this often for [FAST_PERIOD], Wi-Fi reconnecting. */
private val FAST_INTERVAL = 3.seconds
private val FAST_PERIOD = 30.seconds
private val AFTER_RETRY_PHASE = 15.seconds
private val PING_TIMEOUT = 8.seconds

/** fork: the second ask after a ping that timed out (a new connection answers in moments). */
private val PING_RETRY_TIMEOUT = 3.seconds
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
    /** fork: the app is on screen; while it isn't (Android, in the background) the server isn't asked. */
    private val isVisible: Flow<Boolean> = flowOf(true),
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /**
     * fork: closes the HTTP client's idle kept-alive connections, before a ping that timed out is asked again. One
     * the network dropped without a word looks fine and hangs; the pool held several, so asking again alone just
     * picked the next dead one (seen on the phone emulator: switched to the downloads with the server fine).
     */
    private val dropIdleConnections: () -> Unit = {},
    /** Whether a sign-in page that answers for the server is one to sign in on, not a Wi-Fi's own. */
    private val canSignInOnPage: suspend () -> Boolean = { false },
) {
    private val tracker = HeartbeatTracker()
    private val autoOffline = MutableStateFlow(false)
    private val returnOnline = MutableStateFlow(false)
    private val startupNotice = MutableStateFlow(false)
    private val wakeups =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var fastUntilMs = 0L
    private val _state = MutableStateFlow(HeartbeatState())
    val state: StateFlow<HeartbeatState> = _state.asStateFlow()

    /** Whether the current offline session was entered automatically because the server was unreachable. */
    val isAutoOffline: StateFlow<Boolean> = autoOffline.asStateFlow()

    /**
     * The app went offline by itself (the server didn't answer at start-up, e.g. Wi-Fi still reconnecting after the
     * device woke up): it goes back online by itself as soon as the server answers. Offline mode the user chose
     * stays until they go back online.
     */
    val returnsOnlineByItself: StateFlow<Boolean> = returnOnline.asStateFlow()

    /** fork: the app went offline by itself as it started; the main screen hasn't said so yet (the bud's words). */
    val announcesStartupOffline: StateFlow<Boolean> = startupNotice.asStateFlow()

    fun start() {
        scope.launch {
            var previousOffline: Boolean? = null
            combine(isLoggedIn, isOffline, autoOffline) { loggedIn, offline, auto -> Triple(loggedIn, offline, auto) }
                .distinctUntilChanged()
                .collectLatest { (loggedIn, offline, auto) ->
                    tracker.reset()
                    _state.value = HeartbeatState()
                    // the auto-offline session ends when going back online. Only clear on an actual
                    // offline -> online transition: markAutoOffline() may run before the offline flag is stored
                    if (previousOffline == true && !offline && auto) autoOffline.value = false
                    if (previousOffline == true && !offline) returnOnline.value = false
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

    /** The app went offline at start-up because the server didn't answer; see [returnsOnlineByItself]. */
    fun markStartupOffline() {
        autoOffline.value = true
        returnOnline.value = true
    }

    /** fork: [markStartupOffline], and the main screen says so once ([announcesStartupOffline]). */
    fun announceStartupOffline() {
        markStartupOffline()
        startupNotice.value = true
    }

    /** fork: the main screen has said the app went offline at start-up. */
    fun startupOfflineAnnounced() {
        startupNotice.value = false
    }

    /**
     * The app is back in front (the device woke up, or the user switched back to it): ping now, then every few
     * seconds for a while, instead of waiting for the next regular ping (up to 30 seconds while offline).
     */
    fun wake() {
        fastUntilMs = nowMs() + FAST_PERIOD.inWholeMilliseconds
        wakeups.tryEmit(Unit)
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
        val offline = isOffline.first()
        if (!isSigningIn) _state.value = _state.value.copy(
            serverReachable = reachable,
            signInNeeded = signInRefused && !offline,
            slow = slow && reachable && !offline,
            certificateRefused = certificateRefused && !reachable && !offline,
        )
        return reachable
    }

    /**
     * Something just failed to reach the server: asks it now (what was known until here is from before that) and, when
     * it doesn't answer, waits until it does or counts as down.
     */
    suspend fun waitUntilUpOrDown() {
        if (checkNow()) return
        wake()
        val retryPhase = unreachableTimeoutSeconds.first().seconds
        withTimeoutOrNull(retryPhase + AFTER_RETRY_PHASE) {
            state.first { it.serverDown || it.serverReachable == true }
        }
    }

    /** Someone is signing in: see [duringSignIn]. */
    private var isSigningIn = false

    /** How many sign-ins began or ended: a check that was going on at that moment says nothing of what is now. */
    private var signInSteps = 0

    /**
     * fork (25 Dec): what was known of the server until now is about the sign-in kept before, or about the server used
     * before: forgotten while [signIn] runs. With a refused sign-in, or a server that's down, the app reads from the
     * device; it went on doing that during the sign-in, which waits for the server's own answer: no one could sign in
     * until the app was started again. The server is asked again as soon as it's over, however it ended.
     */
    suspend fun <T> duringSignIn(signIn: suspend () -> T): T {
        isSigningIn = true
        signInSteps++
        _state.value = HeartbeatState()
        try {
            return signIn()
        } finally {
            isSigningIn = false
            signInSteps++
            tracker.reset()
            wake()
        }
    }

    private suspend fun runLoop(offline: Boolean) {
        while (true) {
            waitUntilVisible()
            val timeout = unreachableTimeoutSeconds.first().coerceAtLeast(1).seconds
            val step = signInSteps
            val reachable = probe()
            if (step != signInSteps && !isSigningIn) continue // over meanwhile: ask again, now
            if (!isSigningIn) _state.value = tracker.onPingResult(
                reachable = reachable,
                nowMs = nowMs(),
                isOffline = offline,
                timeoutMs = timeout.inWholeMilliseconds,
            ).copy(
                signInNeeded = signInRefused && !offline,
                slow = slow && reachable && !offline,
                certificateRefused = certificateRefused && !reachable && !offline,
            )
            val interval = when {
                nowMs() < fastUntilMs -> FAST_INTERVAL
                offline -> OFFLINE_INTERVAL
                else -> intervalFor(timeout)
            }
            // a wake-up cuts the wait short
            withTimeoutOrNull(interval) { wakeups.first() }
        }
    }

    /**
     * Back on screen after a pause, a server that answered before gets its time again: Wi-Fi is often still connecting
     * then, and one missed answer after a long pause would look like a long outage.
     */
    private suspend fun waitUntilVisible() {
        if (isVisible.first()) return
        isVisible.first { it }
        if (_state.value.serverReachable == true) tracker.answered()
    }

    /** The latest answer refused the sign-in. */
    private var signInRefused = false

    // fork (19 Dec): the last check failed on the server's certificate
    private var certificateRefused = false

    /** fork: why the latest ping failed, for the log. */
    private var lastFailure: String? = null

    /** fork: the server's answers are slow ([HeartbeatState.slow]). */
    private val slowAnswers = snd.komelia.offline.server.SlowAnswers()
    private val slow get() = slowAnswers.slow

    /**
     * fork: a ping that gets no answer in time is asked once more at once, with a shorter limit. A kept-alive
     * connection that the network dropped without a word (a router, Wi-Fi, the emulator's network) looks fine and the
     * request on it just hangs. The idle ones are closed first ([dropIdleConnections]), so the second ask goes over a
     * new one. Each failed ping is logged with how long it took and why.
     */
    private suspend fun probe(): Boolean {
        signInRefused = false
        certificateRefused = false
        lastFailure = null
        val started = TimeSource.Monotonic.markNow()
        val startedMs = nowMs()
        val firstAnswer = withTimeoutOrNull(PING_TIMEOUT) { pingOnce() }
        val tookMs = nowMs() - startedMs
        if (firstAnswer != true) slowAnswers.noAnswer()
        else if (slowAnswers.answered(tookMs)) logger.info { "The server answers slowly ($tookMs ms)" }
        val reachable = firstAnswer ?: run {
            logger.info { "Server check got no answer within $PING_TIMEOUT; asking once more on a new connection" }
            dropIdleConnections()
            withTimeoutOrNull(PING_RETRY_TIMEOUT) { pingOnce() }
        }
        val took = started.elapsedNow().inWholeMilliseconds
        when {
            reachable != true -> logger.info {
                "Server check failed after $took ms: ${lastFailure ?: "no answer in time"}"
            }
            firstAnswer == null -> logger.info { "Server answered when asked again ($took ms in all)" }
        }
        return reachable ?: false
    }

    private suspend fun pingOnce(): Boolean = try {
        ping()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // fork (27 Dec): a sign-in service's page: signing in there again helps, as with Komga's own sign-in
        signInRefused = isSignInRefused(e) || (isSignInPageInFront(e) && canSignInOnPage())
        certificateRefused = isCertificateFailure(e)
        // fork (19 Dec): any other page in front keeps the app from Komga as surely as a server that's away: offline,
        // the downloads read on (it was "server up", and every request then failed)
        val unreachable = isServerUnreachable(e) || (isSignInPageInFront(e) && !signInRefused)
        if (!unreachable && !signInRefused) {
            logger.warn(e) { "Unexpected heartbeat error, treating server as up" }
        }
        if (unreachable) lastFailure = "${e::class.simpleName}: ${e.message}"
        !unreachable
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

/** fork: whether [e] is a server's "not signed in" (401). */
fun isSignInRefused(e: Throwable): Boolean =
    // fork (19 Dec): a sign-in page in front answers 401 too, but it isn't Komga's sign-in that ran out
    e is ResponseException && e.response.status == HttpStatusCode.Unauthorized && !isSignInPageInFront(e)

/**
 * fork: an https:// address answered by a server that only speaks plain http: the secure handshake gets a plain
 * reply. Android says "Unable to parse TLS packet header" (older versions "WRONG_VERSION_NUMBER"), Java "Unsupported
 * or unrecognized SSL message". Certificate problems
 * (self-signed, expired) are other messages and don't count.
 */
fun isPlainHttpOnlyServer(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.take(10).any { cause ->
        val message = cause.message.orEmpty()
        "Unable to parse TLS packet header" in message ||
            "WRONG_VERSION_NUMBER" in message ||
            "unrecognized SSL message" in message ||
            "plaintext connection?" in message
    }

/** Ping often enough to notice an outage within roughly the configured timeout. */
internal fun intervalFor(timeout: Duration): Duration {
    if (timeout >= DEFAULT_INTERVAL * 2) return DEFAULT_INTERVAL
    return max(
        MIN_INTERVAL.inWholeMilliseconds,
        min(DEFAULT_INTERVAL.inWholeMilliseconds, timeout.inWholeMilliseconds / 2)
    )
        .milliseconds
}
