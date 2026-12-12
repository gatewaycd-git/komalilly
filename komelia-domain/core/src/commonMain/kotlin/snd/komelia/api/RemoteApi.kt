// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlin.concurrent.Volatile
import kotlin.time.TimeMark
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import snd.komelia.offline.server.ServerEvent
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.FlowPreview
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komga.client.KomgaClientFactory
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaSSESession

data class RemoteApi(
    override val actuatorApi: RemoteActuatorApi,
    override val announcementsApi: RemoteAnnouncementsApi,
    override val bookApi: KomgaBookApi,
    override val collectionsApi: RemoteCollectionsApi,
    override val fileSystemApi: RemoteFileSystemApi,
    override val libraryApi: RemoteLibraryApi,
    override val readListApi: RemoteReadListApi,
    override val referentialApi: RemoteReferentialApi,
    override val seriesApi: KomgaSeriesApi,
    override val settingsApi: RemoteSettingsApi,
    override val tasksApi: RemoteTaskApi,
    override val userApi: RemoteUserApi,
    private val komgaClientFactory: KomgaClientFactory,
    private val offlineEvents: SharedFlow<KomgaEvent>,
    /** fork: also receives the server's own events (the Komga copy's live updates) */
    private val serverEvents: MutableSharedFlow<ServerEvent>? = null,
    /** fork (several servers): the server the client talks to now, whose events these are */
    private val serverUrl: () -> String = { "" },
    /** fork: the app is on screen; back from the background, changes missed there are looked for */
    private val isVisible: Flow<Boolean> = flowOf(true),
) : KomgaApi {
    override suspend fun createSSESession(): KomgaSSESession {
        return CombinedSSESession(komgaClientFactory, offlineEvents, serverEvents, serverUrl(), isVisible)
    }

    private class CombinedSSESession(
        private val komgaClientFactory: KomgaClientFactory,
        offlineEvents: SharedFlow<KomgaEvent>,
        private val serverEvents: MutableSharedFlow<ServerEvent>?,
        private val serverUrl: String,
        isVisible: Flow<Boolean>,
    ) : KomgaSSESession {
        override val incoming: MutableSharedFlow<KomgaEvent> = MutableSharedFlow()
        private val logger = KotlinLogging.logger("snd.komelia.api.RemoteApi")
        private val coroutineScope = CoroutineScope(
            Dispatchers.Default + SupervisorJob() +
                    CoroutineExceptionHandler { _, exception -> logger.catching(exception) })


        // fork (12 Dec): see MissedChanges
        private val missedChanges = MissedChanges(komgaClientFactory)

        /** When the stream last said anything; null until it has been open once. */
        @Volatile
        private var lastHeard: TimeMark? = null
        private var lastLook: TimeMark = TimeSource.Monotonic.markNow()

        init {
            coroutineScope.launch {
                try {
                    missedChanges.remember()
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.info { "Couldn't note the newest changes: ${e::class.simpleName}: ${e.message}" }
                }
            }
            coroutineScope.launch { lookWhenBack(isVisible) }
            // it might take a long time for the sse connection to be established
            // and for the server to respond with at least single event so that ktor could transform response body to
            // sse session
            // launch the connection in separate coroutine to prevent blocking offline events
            // fork: opened again whenever it ends, fails to open (only an HTTP error was tried again before; a
            // network error ended live events for good), or goes silent: Komga sends its task queue every 10 s, and
            // a stream on a connection the network dropped without a word never ended (seen on the phone emulator:
            // no events for good, with the server fine)
            coroutineScope.launch {
                while (isActive) {
                    val opened = TimeSource.Monotonic.markNow()
                    val why = try {
                        listen()
                        null
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        e
                    }
                    logger.info {
                        "Live events ended after ${opened.elapsedNow().inWholeSeconds} s" +
                            (why?.let { ": ${it::class.simpleName}: ${it.message}" } ?: " (closed by the server)")
                    }
                    delay(EVENTS_RETRY)
                }
            }

            coroutineScope.launch {
                offlineEvents.collect { incoming.emit(it) }
            }
        }


        @OptIn(FlowPreview::class)
        private suspend fun listen() {
            val session = komgaClientFactory.sseSession()
            val silentFor = lastHeard?.elapsedNow()
            lastHeard = TimeSource.Monotonic.markNow()
            // the stream can end every minute and open again in seconds: not a look each time
            if (silentFor != null && (silentFor >= LONG_SILENCE || lastLook.elapsedNow() >= LOOK_ANYWAY_AFTER))
                coroutineScope.launch { lookForMissed() }
            try {
                session.incoming.timeout(EVENTS_SILENT_LIMIT).collect {
                    lastHeard = TimeSource.Monotonic.markNow()
                    tell(it)
                }
            } finally {
                session.cancel()
            }
        }

        private suspend fun tell(event: KomgaEvent) {
            serverEvents?.emit(ServerEvent(serverUrl, event))
            incoming.emit(event)
        }

        /** In the background Android holds the app still, and its stream with it: looks at once on coming back. */
        private suspend fun lookWhenBack(isVisible: Flow<Boolean>) {
            var leftAt: TimeMark? = null
            isVisible.distinctUntilChanged().collect { visible ->
                if (!visible) leftAt = TimeSource.Monotonic.markNow()
                else if (leftAt?.let { it.elapsedNow() >= SHORT_ABSENCE } == true) lookForMissed()
            }
        }

        private suspend fun lookForMissed() {
            lastLook = TimeSource.Monotonic.markNow()
            repeat(LOOK_TRIES) {
                try {
                    val missed = missedChanges.look()
                    if (missed.isNotEmpty()) logger.info { "${missed.size} changes were missed" }
                    missed.forEach { tell(it) }
                    return
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.info { "Couldn't look for missed changes: ${e::class.simpleName}: ${e.message}" }
                    delay(EVENTS_RETRY)
                }
            }
        }

        override fun cancel() {
            // sse session should have this scope as its coroutine context
            coroutineScope.cancel()
        }
    }
}

/**
 * fork: how long live events may stay silent before the stream counts as dead and is opened again. Komga sends its
 * task queue every 10 s, even when idle.
 */
internal val EVENTS_SILENT_LIMIT = 60.seconds

/** fork: the wait before live events that ended are opened again. */
private val EVENTS_RETRY = 10.seconds

/** fork: live events silent for longer than this: changes are looked for once they're heard again. */
private val LONG_SILENCE = 30.seconds

/** fork: after a shorter silence only if the last look was this long ago. */
private val LOOK_ANYWAY_AFTER = 5.minutes

/** fork: away from the screen for less than this (another app for a moment): nothing is looked for. */
private val SHORT_ABSENCE = 15.seconds
private const val LOOK_TRIES = 3
