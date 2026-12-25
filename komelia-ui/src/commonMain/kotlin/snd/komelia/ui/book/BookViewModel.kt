// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.book

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.readlist.BookReadListsState
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaEvent.BookAdded
import snd.komga.client.sse.KomgaEvent.BookChanged
import snd.komga.client.sse.KomgaEvent.ReadProgressChanged
import snd.komga.client.sse.KomgaEvent.ReadProgressDeleted

private val logger = KotlinLogging.logger {}

class BookViewModel(
    book: KomeliaBook?,
    private val bookId: KomgaBookId,
    private val bookApi: KomgaBookApi,
    private val notifications: AppNotifications,
    private val komgaEvents: SharedFlow<KomgaEvent>,
    private val libraries: StateFlow<List<KomgaLibrary>>,
    private val taskEmitter: OfflineTaskEmitter?,
    settingsRepository: CommonSettingsRepository,
    readListApi: KomgaReadListApi,
    /** fork (24 Dec): the page is built anew as its server went away or came back: the book given is from before. */
    private val isOld: Boolean = false,
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {

    var library by mutableStateOf<KomgaLibrary?>(null)
        private set
    val book = MutableStateFlow(book)

    /** Whether opening the book reads a downloaded copy; null until known. */
    val isLocalCopy = MutableStateFlow<Boolean?>(null)

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, DROP_OLDEST)

    val readListsState = BookReadListsState(
        book = this.book,
        bookApi = bookApi,
        readListApi = readListApi,
        notifications = notifications,
        komgaEvents = komgaEvents,
        stateScope = screenModelScope,
    )
    val cardWidth = settingsRepository.getCardWidth().map { it.dp }
        .stateIn(screenModelScope, Eagerly, DEFAULT_CARD_WIDTH.dp)

    val bookMenuActions = BookMenuActions(bookApi, notifications, screenModelScope, taskEmitter)

    suspend fun initialize() {
        if (state.value != Uninitialized) return

        if (book.value == null) loadBook()
        else mutableState.value = Success(Unit)
        loadLibrary()
        startKomgaEventListener()

        reloadJobsFlow.onEach {
            reloadEventsEnabled.first { it }
            reload()
        }.launchIn(screenModelScope)

        if (isOld) screenModelScope.launch { refreshShownBook() }
        // fork (24 Dec): last, and on its own: it waits for the book, which may only come with a later try
        screenModelScope.launch { readListsState.initialize() }
    }

    fun reload() {
        screenModelScope.launch {
            loadBook()
            loadLibrary()
            readListsState.reload()
        }
    }

    private suspend fun loadBook() {
        notifications.runCatchingToNotifications {
            mutableState.value = Loading
            val loadedBook = bookApi.getOne(bookId)
            book.value = loadedBook
        }
            .onSuccess { mutableState.value = Success(Unit) }
            .onFailure { mutableState.value = Error(it) }
    }

    /**
     * fork (24 Dec): the book shown, as it is now: one downloaded on this page was "Not available right now" once its
     * server went away, as the page was built anew with the book from before the download. When it can't be had, what
     * is shown stays.
     */
    private suspend fun refreshShownBook() {
        try {
            book.value = bookApi.getOne(bookId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.info(e) { "Book $bookId stays as it was shown" }
        }
    }

    suspend fun refreshIsLocalCopy() {
        isLocalCopy.value = bookApi.isContentLocal(book.value?.id ?: bookId)
    }

    private fun loadLibrary() {
        // fork (24 Dec): no book yet when it couldn't be loaded; that ended the set-up here, and trying again with it
        val book = book.value ?: return
        library = libraries.value.firstOrNull { library -> library.id == book.libraryId }
    }

    fun stopKomgaEventHandler() {
        reloadEventsEnabled.value = false
        readListsState.stopKomgaEventHandler()
    }

    fun startKomgaEventsHandler() {
        reloadEventsEnabled.value = true
        readListsState.startKomgaEventHandler()
    }

    fun onBookDownload() {
        screenModelScope.launch {
            book.value?.let { checkNotNull(taskEmitter).downloadBook(it.id) }
        }
    }

    fun onBookDownloadDelete() {
        screenModelScope.launch {
            book.value?.let { checkNotNull(taskEmitter).deleteBook(it.id) }
        }
    }

    private fun startKomgaEventListener() {
        komgaEvents.onEach { event ->
            when (event) {
                is BookChanged, is BookAdded ->
                    if (event.bookId == bookId) reloadJobsFlow.tryEmit(Unit)

                is ReadProgressChanged, is ReadProgressDeleted ->
                    if (event.bookId == bookId) reloadJobsFlow.tryEmit(Unit)

                else -> {}
            }
        }.launchIn(screenModelScope)
    }

}