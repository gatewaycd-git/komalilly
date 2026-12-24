// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import coil3.memory.MemoryCache
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import snd.komelia.komga.api.KomgaApi
import snd.komga.client.book.KomgaBookId
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaEvent.LibraryEvent
import snd.komga.client.sse.KomgaEvent.TaskQueueStatus
import snd.komga.client.sse.KomgaEvent.ThumbnailBookAdded
import snd.komga.client.sse.KomgaEvent.ThumbnailBookDeleted
import snd.komga.client.sse.KomgaEvent.ThumbnailCollectionEvent
import snd.komga.client.sse.KomgaEvent.ThumbnailReadListEvent
import snd.komga.client.sse.KomgaEvent.ThumbnailSeriesAdded
import snd.komga.client.sse.KomgaEvent.ThumbnailSeriesDeleted
import snd.komga.client.sse.KomgaSSESession
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds

private val logger = KotlinLogging.logger("snd.komelia.ManagedKomgaEvents")

/** How long after Komga's word on a read list or collection the screens hear of it. */
private val READABLE_AFTER = 500.milliseconds

class ManagedKomgaEvents(
    komgaApi: Flow<KomgaApi>,
    private val komgaSharedState: KomgaAuthenticationState,

    private val memoryCache: MemoryCache?,
) {
    private val manageScope = CoroutineScope(Dispatchers.Default.limitedParallelism(1) + SupervisorJob())
    private val broadcastScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @Volatile
    private var session: KomgaSSESession? = null

    init {
        komgaSharedState.authenticatedUser
            .combine(komgaApi) { user, komgaApi -> user to komgaApi }
            .onEach { (newUser, komgaApi) ->
                broadcastScope.coroutineContext.cancelChildren()
                session?.cancel()

                try {
                    if (newUser != null) {
                        val newSession = komgaApi.createSSESession()
                        session = newSession
                        startBroadcast(newSession.incoming)
                    }
                } catch (e: Exception) {
                    logger.catching(e)
                    currentCoroutineContext().ensureActive()
                }
            }.launchIn(manageScope)
    }

    private val _events = MutableSharedFlow<KomgaEvent>()
    val events: SharedFlow<KomgaEvent> = _events

    private fun startBroadcast(events: Flow<KomgaEvent>) {
        events.onEach { event ->
            logger.info { event }
            if (event.mayBeTooEarly()) broadcastScope.launch {
                delay(READABLE_AFTER)
                tellScreens(event)
            }
            else tellScreens(event)
        }.launchIn(broadcastScope)
    }

    private suspend fun tellScreens(event: KomgaEvent) {
        when (event) {
            is TaskQueueStatus -> {}
            // fork: the series too, as a series without a cover of its own shows its first book's; its old one
            // stayed in memory and came back when the series cover was drawn again
            is ThumbnailBookAdded -> {
                removeBookThumbnailCache(event.bookId)
                removeSeriesThumbnailCache(event.seriesId)
            }

            is ThumbnailBookDeleted -> {
                removeBookThumbnailCache(event.bookId)
                removeSeriesThumbnailCache(event.seriesId)
            }

            is ThumbnailSeriesAdded -> removeSeriesThumbnailCache(event.seriesId)
            is ThumbnailSeriesDeleted -> removeSeriesThumbnailCache(event.seriesId)

            is ThumbnailCollectionEvent -> removeCollectionThumbnailCache(event.collectionId)
            is ThumbnailReadListEvent -> removeReadListThumbnailCache(event.readListId)

            is LibraryEvent -> {
                if (event is KomgaEvent.LibraryDeleted) komgaSharedState.libraryRemoved(event.libraryId)
                // fork: a list that can't be read keeps the one there is (it used to end the app)
                manageScope.launch { komgaSharedState.refreshLibraries() }
            }

            else -> {}
        }

        _events.emit(event)
    }

    /**
     * fork (24 Dec): Komga 1.23 says that a read list or collection changed before the change can be read, 40 ms before
     * on a fast computer (1.30 doesn't any more). Asked at once it answered with the old name, which then stayed.
     */
    private fun KomgaEvent.mayBeTooEarly() = this is KomgaEvent.ReadListEvent || this is KomgaEvent.CollectionEvent ||
        this is ThumbnailReadListEvent || this is ThumbnailCollectionEvent

    fun emitEvent(event: KomgaEvent) {
        // fork: a cover the app changed itself (Find details on a local series) drops the cached one too
        when (event) {
            is ThumbnailSeriesAdded -> removeSeriesThumbnailCache(event.seriesId)
            is ThumbnailSeriesDeleted -> removeSeriesThumbnailCache(event.seriesId)
            else -> {}
        }
        broadcastScope.launch { _events.emit(event) }
    }

    private fun removeSeriesThumbnailCache(seriesId: KomgaSeriesId) {
        removeMemCacheValues(seriesId.value)
    }

    private fun removeBookThumbnailCache(bookId: KomgaBookId) {
        removeMemCacheValues(bookId.value)
    }

    private fun removeCollectionThumbnailCache(collectionId: KomgaCollectionId) {
        removeMemCacheValues(collectionId.value)
    }

    private fun removeReadListThumbnailCache(readListId: KomgaReadListId) {
        removeMemCacheValues(readListId.value)

    }

    private fun removeMemCacheValues(key: String) {
        memoryCache?.remove(MemoryCache.Key(key))
        memoryCache?.remove(MemoryCache.Key(key, mapOf("scale" to "Fit")))
        memoryCache?.remove(MemoryCache.Key(key, mapOf("scale" to "Crop")))
        memoryCache?.remove(MemoryCache.Key(key, mapOf("scale" to "")))

    }
}