// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.readlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komelia.ui.common.inNewOrder
import snd.komelia.ui.common.lastPageInstead
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.PatchValue
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaEvent.BookChanged
import snd.komga.client.sse.KomgaEvent.BookDeleted
import snd.komga.client.sse.KomgaEvent.ReadListChanged
import snd.komga.client.sse.KomgaEvent.ReadProgressChanged
import snd.komga.client.sse.KomgaEvent.ReadProgressDeleted

class ReadListViewModel(
    private val readListId: KomgaReadListId,
    private val readListApi: KomgaReadListApi,
    private val bookApi: KomgaBookApi,
    private val taskEmitter: OfflineTaskEmitter?,
    private val notifications: AppNotifications,
    private val komgaEvents: SharedFlow<KomgaEvent>,
    cardWidthFlow: Flow<Dp>
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {
    val cardWidth = cardWidthFlow.stateIn(screenModelScope, Eagerly, DEFAULT_CARD_WIDTH.dp)

    var readList by mutableStateOf<KomgaReadList?>(null)
    var books by mutableStateOf<List<KomeliaBook>>(emptyList())

    var totalBookPages by mutableIntStateOf(1)
        private set
    var totalBookCount by mutableIntStateOf(0)
        private set
    var currentBookPage by mutableIntStateOf(1)
        private set
    var pageLoadSize by mutableIntStateOf(100)
        private set

    var isInEditMode by mutableStateOf(false)
        private set
    var selectedBooks by mutableStateOf<List<KomeliaBook>>(emptyList())
        private set

    private var isAnyItemDragging = MutableStateFlow(false)

    /** fork: the latest request for the books: an answer to one before it is no longer wanted. */
    private var latestLoad = 0
    private val savingOrder = Mutex()

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, BufferOverflow.DROP_OLDEST)
    fun initialize() {
        if (state.value !is Uninitialized) return

        screenModelScope.launch {
            loadReadList()
            loadBooks(1)
        }


        startKomgaEventListener()

        reloadJobsFlow.onEach {
            reloadEventsEnabled.first { it }
            reloadData()
            delay(1000)
        }.launchIn(screenModelScope)
    }

    fun reload() {
        screenModelScope.launch { reloadData() }
    }

    private suspend fun reloadData() {
        isAnyItemDragging.first { !it } // suspend while drag is in progress

        // fork (24 Dec): nothing is loaded after an error, so Try again stayed on the error for good
        if (state.value is Error) mutableState.value = LoadState.Loading
        loadReadList()

        if (isInEditMode) loadAllBooks()
        else loadBooks(currentBookPage)

        if (selectedBooks.isNotEmpty()) {
            val selectedIds = selectedBooks.map { it.id }
            selectedBooks = books.filter { it.id in selectedIds }
        }

    }

    fun bookMenuActions() = BookMenuActions(bookApi, notifications, screenModelScope, taskEmitter)

    fun onReadListDelete() {
        notifications.runCatchingToNotifications(screenModelScope) {
            readListApi.deleteOne(readListId)
        }
    }

    fun onPageSizeChange(pageSize: Int) {
        pageLoadSize = pageSize
        notifications.runCatchingToNotifications(screenModelScope) {
            loadBooks(1)
        }
    }

    fun onPageChange(pageNumber: Int) {
        notifications.runCatchingToNotifications(screenModelScope) {
            loadBooks(pageNumber)
        }
    }

    fun setEditMode(editMode: Boolean) {
        this.isInEditMode = editMode

        if (editMode) {
            if (totalBookCount != books.size) screenModelScope.launch { loadAllBooks() }
        } else {
            if (pageLoadSize != books.size) screenModelScope.launch { loadBooks(1) }
            selectedBooks = emptyList()
        }

    }

    fun onBookSelect(book: KomeliaBook) {
        if (selectedBooks.any { it.id == book.id }) {
            selectedBooks = selectedBooks.filter { it.id != book.id }
        } else this.selectedBooks += book
        if (selectedBooks.isNotEmpty()) setEditMode(true)
    }

    fun onBookReorder(fromIndex: Int, toIndex: Int) {
        val mutable = books.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)

        books = mutable
    }

    fun onSeriesReorderDragStateChange(isDragging: Boolean) {
        val dropped = isAnyItemDragging.value && !isDragging
        isAnyItemDragging.value = isDragging
        if (dropped) saveOrder(books.map { it.id })
    }

    /**
     * fork (24 Dec): in the whole read list, as the server has it. What was on screen was saved as all of it: with
     * a part of it loaded, or unavailable books hidden, the rest was taken out of the read list.
     */
    private fun saveOrder(shown: List<KomgaBookId>) {
        notifications.runCatchingToNotifications(screenModelScope) {
            savingOrder.withLock {
                val all = readListApi.getOne(readListId).bookIds
                readListApi.updateOne(
                    readListId,
                    KomgaReadListUpdateRequest(bookIds = PatchValue.Some(all.inNewOrder(shown)))
                )
            }
        }
    }

    private suspend fun loadReadList() {
        notifications.runCatchingToNotifications {
            readList = readListApi.getOne(readListId)
        }.onFailure { mutableState.value = Error(it) }

    }

    private suspend fun loadAllBooks() {
        loadBooks(KomgaPageRequest(unpaged = true))
    }

    private suspend fun loadBooks(page: Int) {
        loadBooks(
            KomgaPageRequest(pageIndex = page - 1, size = pageLoadSize)
        )
    }

    private suspend fun loadBooks(pageRequest: KomgaPageRequest) {
        if (state.value is Error) return

        val load = ++latestLoad
        notifications.runCatchingToNotifications {
            mutableState.value = LoadState.Loading
            val readListPage = readListApi.getBooksForReadList(readListId, pageRequest = pageRequest)
            // fork (24 Dec): asked for again meanwhile (all of them, for editing): that answer is the one to show
            if (load != latestLoad) return@runCatchingToNotifications
            // ... and nothing is changed under the finger: asked for again once it is up
            if (isAnyItemDragging.value) {
                mutableState.value = LoadState.Success(Unit)
                reloadJobsFlow.tryEmit(Unit)
                return@runCatchingToNotifications
            }
            readListPage.lastPageInstead((pageRequest.pageIndex ?: 0) + 1)?.let { return loadBooks(it) }

            currentBookPage = readListPage.number + 1
            totalBookPages = readListPage.totalPages
            totalBookCount = readListPage.totalElements
            books = readListPage.content
            mutableState.value = LoadState.Success(Unit)

        }.onFailure { if (load == latestLoad) mutableState.value = Error(it) }
    }

    fun stopKomgaEventHandler() {
        reloadEventsEnabled.value = false
    }

    fun startKomgaEventHandler() {
        reloadEventsEnabled.value = true
    }

    private fun startKomgaEventListener() {
        komgaEvents.onEach { event ->
            when (event) {
                is ReadListChanged -> onReadListChange(event)
                is BookChanged -> onBookChange(event)
                is BookDeleted -> onBookChange(event)
                is ReadProgressChanged -> onReadProgressChange(event)
                is ReadProgressDeleted -> onReadProgressChange(event)
                else -> {}
            }
        }.launchIn(screenModelScope)
    }

    private fun onReadListChange(event: ReadListChanged) {
        if (event.readListId == readListId) reloadJobsFlow.tryEmit(Unit)
    }

    private fun onBookChange(event: KomgaEvent.BookEvent) {
        if (books.any { it.id == event.bookId }) reloadJobsFlow.tryEmit(Unit)
    }

    private fun onReadProgressChange(event: KomgaEvent.ReadProgressEvent) {
        if (books.any { it.id == event.bookId }) reloadJobsFlow.tryEmit(Unit)
    }
}