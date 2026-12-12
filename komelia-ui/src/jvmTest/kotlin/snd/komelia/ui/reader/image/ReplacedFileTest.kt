// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.hours

/** The file of a book open in the reader is replaced on the server, or in its folder. */
class ReplacedFileTest {
    private val opened = TestData.book("b1")
    private val next = TestData.book("b2", number = 2f)
    private var now = mapOf(opened.id to opened, next.id to next)
    private var pageCount = 3
    private val saved = MutableStateFlow<List<Int?>>(emptyList())
    private val events = MutableSharedFlow<KomgaEvent>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @AfterTest
    fun cleanup() = scope.cancel()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("isContentLocal") -> false
            method.name.startsWith("getOne") -> now.values.first { it.id.value == args[0] }
            method.name.startsWith("getBookPages") -> (1..pageCount).map {
                KomgaBookPage(it, "$it.png", "image/png", 10, 10, 1, "1 B")
            }

            method.name.startsWith("markReadProgress") -> {
                saved.value += (args[1] as KomgaBookReadProgressUpdateRequest).page
                Unit
            }

            else -> null
        }
    }
    private val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }
    private val state = ReaderState(
        bookApi = bookApi,
        seriesApi = fake<KomgaSeriesApi>(),
        readListApi = fake<KomgaReadListApi>(),
        navigator = navigator,
        appNotifications = AppNotifications(),
        readerSettingsRepository = fake<ImageReaderSettingsRepository> { _, _ -> emptyFlow<Any>() },
        currentBookId = MutableStateFlow(null),
        markReadProgress = true,
        stateScope = scope,
        bookSiblingsContext = BookSiblingsContext.Series,
        colorCorrectionRepository = fake<BookColorCorrectionRepository>(),
        pageChangeFlow = MutableSharedFlow(),
        komgaEvents = events,
    ).also { state ->
        fun pages(id: snd.komga.client.book.KomgaBookId) = (1..8).map { PageMetadata(id, it, null, "old") }
        state.booksState.value = BookState(opened, pages(opened.id), null, emptyList(), next, pages(next.id))
        state.readProgressPage.value = 7
    }

    private suspend fun replace(book: snd.komelia.komga.api.model.KomeliaBook) {
        now = now + (book.id to book.copy(fileLastModified = book.fileLastModified + 1.hours))
        events.subscriptionCount.first { it > 0 }
        events.emit(KomgaEvent.BookChanged(book.id, KomgaSeriesId("s"), KomgaLibraryId("l")))
    }

    @Test
    fun `a shorter new file opens on its last page`() = runBlocking {
        replace(opened)
        val books = withTimeout(5_000) { state.booksState.first { it!!.currentBookPages.size == 3 }!! }
        assertEquals(3, state.readProgressPage.value)
        assertNotEquals("old", books.currentBookPages.first().fileVersion)
        assertEquals("old", books.nextBookPages.first().fileVersion)
    }

    @Test
    fun `ending up on the last page isn't reading the book`() = runBlocking {
        replace(opened)
        withTimeout(5_000) { state.booksState.first { it!!.currentBookPages.size == 3 } }
        delay(300)
        assertEquals(emptyList(), saved.value)
    }

    @Test
    fun `going on from the last page saves it`() = runBlocking {
        replace(opened)
        withTimeout(5_000) { state.booksState.first { it!!.currentBookPages.size == 3 } }
        state.loadNextBook()
        assertEquals(listOf<Int?>(3, 1), saved.value)
    }

    @Test
    fun `the next book's new file waits behind this one`() = runBlocking {
        replace(next)
        val books = withTimeout(5_000) { state.booksState.first { it!!.nextBookPages.size == 3 }!! }
        assertEquals(7, state.readProgressPage.value)
        assertEquals(8, books.currentBookPages.size)
        assertEquals(emptyList(), saved.value)
    }

    @Test
    fun `a file without pages yet changes nothing`() = runBlocking {
        pageCount = 0
        replace(opened)
        delay(300)
        assertEquals(8, state.booksState.value!!.currentBookPages.size)
        assertEquals(7, state.readProgressPage.value)
    }
}
