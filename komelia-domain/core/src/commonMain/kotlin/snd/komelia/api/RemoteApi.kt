// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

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
) : KomgaApi {
    override suspend fun createSSESession(): KomgaSSESession {
        return CombinedSSESession(komgaClientFactory, offlineEvents, serverEvents, serverUrl())
    }

    private class CombinedSSESession(
        private val komgaClientFactory: KomgaClientFactory,
        offlineEvents: SharedFlow<KomgaEvent>,
        private val serverEvents: MutableSharedFlow<ServerEvent>?,
        private val serverUrl: String,
    ) : KomgaSSESession {
        override val incoming: MutableSharedFlow<KomgaEvent> = MutableSharedFlow()
        private val logger = KotlinLogging.logger("snd.komelia.api.RemoteApi")
        private val coroutineScope = CoroutineScope(
            Dispatchers.Default + SupervisorJob() +
                    CoroutineExceptionHandler { _, exception -> logger.catching(exception) })


        init {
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
            try {
                session.incoming.timeout(EVENTS_SILENT_LIMIT).collect {
                    serverEvents?.emit(ServerEvent(serverUrl, it))
                    incoming.emit(it)
                }
            } finally {
                session.cancel()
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
