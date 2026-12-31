// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.ensureActive
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.book.actions.BookKomgaImportAction
import kotlinx.coroutines.flow.asSharedFlow
import snd.komga.client.sse.KtorKomgaSSESession
import kotlinx.serialization.json.Json
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.plugins.sse.sseSession
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.timeout
import snd.komelia.offline.komgacopy.KomgaCopySync
import snd.komelia.offline.isSignInPageInFront
import snd.komga.client.KomgaClientFactory
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaSSESession
import snd.komga.client.user.KomgaUser
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.offline.server.ServerConnection")

/** How often a server in the background is asked, and how long it gets to answer. */
data class ConnectionTimings(
    /** While it answers. */
    val whileUp: Duration = 60.seconds,
    /**
     * After one missed answer, and the first wait while it's down; doubled each time up to [whileDownAtMost]. No
     * longer than while it answers: at 5 minutes the bud went on saying it can't be reached long after it was back.
     */
    val whileDown: Duration = 15.seconds,
    val whileDownAtMost: Duration = 60.seconds,
    /** While its sign-in is no longer accepted (or it's another address of a server already connected). */
    val whileRefused: Duration = 15.minutes,
    val answerWithin: Duration = 10.seconds,
    /** fork: the second ask after no answer within [answerWithin] (a new connection answers in moments). */
    val answerAgainWithin: Duration = 3.seconds,
    /** Live events can be missed without a trace (the connection was cut and made again): look anyway. */
    val catchUpEvery: Duration = 30.minutes,
    /** How long before a broken stream of live events is opened again. */
    val eventsRetry: Duration = 10.seconds,
    /**
     * fork: live events silent this long count as a dead stream, opened again: Komga sends its task queue every 10 s,
     * and a stream on a connection the network dropped without a word never ended.
     */
    val eventsSilentAtMost: Duration = 60.seconds,
    /**
     * fork: after the stream of live events is opened again, missed ones are looked for if the last look was this
     * long ago. Every time was too often: the stream can end every minute, and each look is heavy on Komga.
     */
    val catchUpAfterReconnect: Duration = 5.minutes,
    /** How long before a failed sync is tried again. */
    val syncRetry: Duration = 30.seconds,
)

/** What one server's background work needs, made by the offline module for a [ServerConnection]. */
interface ServerSync {
    val copySync: KomgaCopySync

    /** Saving this server's series and books on the device, with what they need asked of this server. */
    val seriesImport: SeriesKomgaImportAction
    val bookImport: BookKomgaImportAction

    /** Syncs whenever [user] appears and keeps the Komga copy current from [events], until [scope] ends. */
    fun start(user: StateFlow<KomgaUser?>, events: Flow<KomgaEvent>, scope: CoroutineScope)
}

/**
 * One signed-in Komga server (several servers, step 2): its own client (which only ever talks to [url]), server check,
 * live updates, sync and Komga copy. The server shown gets its sign-in and live events from the app; any other is
 * looked after here in the background. What goes wrong with one server stays with it.
 */
class ServerConnection(
    val url: String,
    val clients: KomgaClientFactory,
    val sync: ServerSync,
    /** The app's own sign-in; null while signed out or reading the device's data. */
    private val shownSignIn: StateFlow<ServerSignIn?>,
    private val shownUrl: StateFlow<String>,
    private val isOffline: StateFlow<Boolean>,
    /** Live events of the server shown, from the app's own connection to it. */
    private val shownEvents: SharedFlow<ServerEvent>,
    /** Whether this server's [KomgaUser] is already connected under another address. */
    private val isConnectedElsewhere: suspend (KomgaUser) -> Boolean,
    private val timings: ConnectionTimings = ConnectionTimings(),
    /** The app is on screen; while it isn't (Android, in the background) nothing is asked or caught up. */
    private val isVisible: Flow<Boolean> = flowOf(true),
    parent: CoroutineScope,
    /** fork: closes the HTTP client's idle kept-alive connections (see `ServerHeartbeat`), before asking again. */
    private val dropIdleConnections: () -> Unit = {},
    /** Whether a sign-in page that answers for this server is one to sign in on, not a Wi-Fi's own. */
    private val canSignInOnPage: suspend () -> Boolean = { false },
) {
    enum class Status { CONNECTING, ONLINE, DOWN, SIGN_IN_NEEDED, CONNECTED_ELSEWHERE, OFFLINE }

    /** What there is to say about a server that isn't shown. */
    enum class Trouble { NOT_ANSWERING, SIGN_IN_AGAIN, GETTING_ITS_LIST }

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob(parent.coroutineContext[Job]))
    private val started = MutableStateFlow(false)
    private val mutableUser = MutableStateFlow<KomgaUser?>(null)
    private val mutableStatus = MutableStateFlow(Status.CONNECTING)
    private val ownEvents = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 1024)

    /** This server's live events while it's in the background (the app hears those of the server shown itself). */
    val backgroundEvents: SharedFlow<KomgaEvent> = ownEvents.asSharedFlow()
    private val wakeups =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * Without Ktor's own reconnecting (which the Komga client sets to forever): it hides that the stream broke, and
     * what happened meanwhile would never be caught up.
     */
    private val events by lazy { clients.ktor().config { install(SSE) { maxReconnectionAttempts = 0 } } }

    val copySync: KomgaCopySync get() = sync.copySync

    /** Whether the app shows this server; any other is looked after in the background. */
    val isShown: Boolean get() = shownUrl.value == url

    /** The account signed in on this server while it answers; null otherwise. */
    val user: StateFlow<KomgaUser?> = mutableUser.asStateFlow()
    val status: StateFlow<Status> = mutableStatus.asStateFlow()

    /** fork (10 Dec): it answers its checks, but slowly ([SlowAnswers]); said only while it isn't shown. */
    private val slowAnswers = SlowAnswers()
    private val mutableSlow = MutableStateFlow(false)
    val slow: Flow<Boolean> = combine(shownUrl, mutableSlow, status) { shown, slow, status ->
        shown != url && slow && status == Status.ONLINE
    }.distinctUntilChanged()

    /** fork (11 Dec): it missed an answer, which may be a short miss ([MissedAnswers]); only while it isn't shown. */
    private val missedAnswers = MissedAnswers(confirmedAfter = timings.whileDown)
    val unsure: Flow<Boolean> = combine(shownUrl, missedAnswers.unsure) { shown, unsure ->
        shown != url && unsure
    }.distinctUntilChanged()

    val trouble: Flow<Trouble?> = flow {
        emitAll(
            combine(shownUrl, status, copySync.progress) { shown, status, copying ->
                when {
                    shown == url -> null
                    status == Status.DOWN -> Trouble.NOT_ANSWERING
                    status == Status.SIGN_IN_NEEDED -> Trouble.SIGN_IN_AGAIN
                    copying != null -> Trouble.GETTING_ITS_LIST
                    else -> null
                }
            }.distinctUntilChanged()
        )
    }

    fun start() {
        if (!started.compareAndSet(expect = false, update = true)) return
        val fromTheApp = shownEvents.filter { it.url == url }.map { it.event }
        sync.start(user, merge(fromTheApp, ownEvents), scope)
        scope.launch {
            combine(shownUrl, isOffline) { shown, offline -> (shown == url) to offline }
                .distinctUntilChanged()
                .collectLatest { (shown, offline) ->
                    missedAnswers.forget()
                    when {
                        shown -> followTheApp()
                        offline -> setUser(null, Status.OFFLINE)
                        else -> {
                            setUser(null, Status.CONNECTING)
                            neverEnding { inTheBackground() }
                        }
                    }
                }
        }
    }

    /** The app is back in front, or the server was just signed in to: ask now instead of at the next turn. */
    fun wake() {
        wakeups.tryEmit(Unit)
    }

    /**
     * Something the user asked of this server just failed to reach it: asks now whether it answers. If not, it counts
     * as down at once, so that what's on the device is used without waiting for the next check (a minute away).
     */
    suspend fun answersNow(): Boolean {
        if (isOffline.value) return false
        val answers = ask() != Answer.None
        if (!answers && !isShown) {
            missedAnswers.missed()
            setUser(null, Status.DOWN)
            wake()
        }
        return answers
    }

    /** Ends everything this server does here (logged out); what's on the device stays. */
    fun close() {
        scope.cancel()
        mutableUser.value = null
    }

    /** fork: after [close], waits until nothing of this server is being written on the device any more. */
    suspend fun awaitEnd() {
        scope.coroutineContext[Job]?.join()
    }

    private fun setUser(user: KomgaUser?, status: Status) {
        mutableStatus.value = status
        mutableUser.value = user
    }

    private suspend fun followTheApp(): Unit = coroutineScope {
        launch { user.collectLatest { user -> if (user != null) catchUpNowAndThen(user) } }
        shownSignIn.collect { signIn ->
            val user = signIn?.takeIf { it.url == url }?.user
            setUser(user, if (user == null) Status.CONNECTING else Status.ONLINE)
        }
    }

    private suspend fun catchUpNowAndThen(user: KomgaUser) {
        while (true) {
            delay(timings.catchUpEvery)
            isVisible.first { it }
            quietly("catching up") { copySync.syncIfNeeded(user) }
        }
    }

    /** Whatever goes wrong unexpectedly (the device's storage, say), this server's work goes on after a while. */
    private suspend fun neverEnding(block: suspend () -> Unit) {
        while (true) {
            try {
                block()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                logger.warn(e) { "The background work of $url stopped; starting it again" }
                setUser(null, Status.DOWN)
            }
            delay(timings.whileDown)
        }
    }

    private suspend fun inTheBackground() = coroutineScope {
        launch { listenWhileOnline() }
        var misses = 0
        while (true) {
            isVisible.first { it }
            when (val answer = ask()) {
                is Answer.SignedIn -> {
                    misses = 0
                    missedAnswers.forget()
                    if (isConnectedElsewhere(answer.user)) setUser(null, Status.CONNECTED_ELSEWHERE)
                    else setUser(answer.user, Status.ONLINE)
                }

                Answer.Refused -> {
                    misses = 0
                    missedAnswers.forget()
                    setUser(null, Status.SIGN_IN_NEEDED)
                }

                // one missed answer doesn't stop a sync that's running
                Answer.None -> {
                    missedAnswers.missed()
                    if (++misses > 1 || user.value == null) setUser(null, Status.DOWN)
                }
            }
            withTimeoutOrNull(waitFor(misses)) { wakeups.first() }
        }
    }

    private fun waitFor(misses: Int): Duration = when {
        misses > 0 -> (timings.whileDown * (1 shl (misses - 1).coerceAtMost(MAX_DOUBLINGS)))
            .coerceAtMost(timings.whileDownAtMost)

        status.value == Status.ONLINE -> timings.whileUp
        else -> timings.whileRefused
    }

    private sealed interface Answer {
        data class SignedIn(val user: KomgaUser) : Answer
        data object Refused : Answer
        data object None : Answer
    }

    /**
     * Anything that isn't a proper answer (down, errors, a Wi-Fi sign-in page) counts as none. fork: no answer in time
     * is asked once more at once, with a shorter limit, after closing the idle kept-alive connections (one the network
     * dropped without a word hangs), and each miss is logged with how long it took and why.
     */
    private suspend fun ask(): Answer {
        val started = TimeSource.Monotonic.markNow()
        val firstAnswer = withTimeoutOrNull(timings.answerWithin) { askOnce() }
        val firstTook = started.elapsedNow().inWholeMilliseconds
        if (firstAnswer !is Answer.SignedIn) slowAnswers.noAnswer()
        else if (slowAnswers.answered(firstTook)) logger.info { "$url answers slowly ($firstTook ms)" }
        mutableSlow.value = slowAnswers.slow
        val answer = firstAnswer ?: run {
            logger.info { "$url gave no answer within ${timings.answerWithin}; asking once more on a new connection" }
            dropIdleConnections()
            withTimeoutOrNull(timings.answerAgainWithin) { askOnce() }
        }
        val took = started.elapsedNow().inWholeMilliseconds
        when {
            answer == null -> logger.info { "$url didn't answer in time ($took ms)" }
            firstAnswer == null && answer !is Answer.None -> logger.info { "$url answered when asked again ($took ms)" }
        }
        return answer ?: Answer.None
    }

    private suspend fun askOnce(): Answer = try {
        Answer.SignedIn(clients.userClient().getMe())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val refused = when {
            isSignInPageInFront(e) -> canSignInOnPage()
            e is ClientRequestException ->
                e.response.status == HttpStatusCode.Unauthorized || e.response.status == HttpStatusCode.Forbidden

            else -> false
        }
        if (!refused) logger.info { "$url doesn't answer: ${e::class.simpleName}: ${e.message}" }
        if (refused) Answer.Refused else Answer.None
    }

    /** This server's live events, and now and then a look for missed ones, for as long as it answers. */
    private suspend fun listenWhileOnline(): Nothing = user.collectLatest { user ->
        if (user == null) return@collectLatest
        coroutineScope {
            launch { catchUpNowAndThen(user) }
            var lastCatchUp: TimeMark? = null
            while (true) {
                val opened = TimeSource.Monotonic.markNow()
                val why = try {
                    listen()
                    null
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    e
                }
                // fork: why and after how long, to find out why the stream ends (it was only a debug line)
                logger.info {
                    "Live events from $url ended after ${opened.elapsedNow().inWholeSeconds} s" +
                        (why?.let { ": ${it::class.simpleName}: ${it.message}" } ?: " (closed by the server)")
                }
                delay(timings.eventsRetry)
                isVisible.first { it }
                if (lastCatchUp == null || lastCatchUp.elapsedNow() >= timings.catchUpAfterReconnect) {
                    quietly("catching up") { copySync.syncIfNeeded(user) }
                    lastCatchUp = TimeSource.Monotonic.markNow()
                }
            }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun listen() {
        var session: KomgaSSESession? = null
        try {
            session = KtorKomgaSSESession(events.sseSession("sse/v1/events") { noTimeout() }, eventsJson)
            session.incoming.timeout(timings.eventsSilentAtMost).collect { ownEvents.emit(it) }
        } finally {
            session?.cancel()
        }
    }

    private fun HttpRequestBuilder.noTimeout() = timeout {
        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
    }

    private suspend fun quietly(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // also a session cancelled from its own side (the connection ended): only our own end goes further, and
            // as a cancellation. [e] itself would count as a failure and end this server's work for good
            currentCoroutineContext().ensureActive()
            logger.debug(e) { "$what failed for $url" }
        }
    }

    private companion object {
        const val MAX_DOUBLINGS = 10
        val eventsJson = Json { ignoreUnknownKeys = true }
    }
}
