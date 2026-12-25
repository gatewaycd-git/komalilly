// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import cafe.adriel.voyager.core.annotation.InternalVoyagerApi
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.ReduceKernel
import snd.komelia.image.UpsamplingMode
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.UnreadableReason
import snd.komelia.komga.api.model.canBeRead
import snd.komelia.komga.api.model.unreadableReason
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.ReaderFlashColor
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.reader.ImageReaderScreen
import snd.komelia.ui.reader.UnreadableBookScreen
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaMediaStatus
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/** A book in the middle of a series, between one that can't be read and one whose pages can't be looked up. */
class UnreadableNeighbourTest {
    private val unreadable = TestData.book("b1").let {
        it.copy(media = it.media.copy(status = KomgaMediaStatus.ERROR, comment = "ERR_1002", mediaProfile = null))
    }
    private val good = TestData.book("b2", number = 2f)
    private val withoutPages = TestData.book("b3", number = 3f)
    private var trouble: Exception = IllegalStateException("The file is damaged")
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @AfterTest
    fun cleanup() = scope.cancel()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "isContentLocal" -> false
            "getOne" -> bookOf(args)
            "getBookSiblingPrevious" -> if (bookOf(args) == good) unreadable else null
            "getBookSiblingNext" -> if (bookOf(args) == good) withoutPages else null
            "getBookPages" -> suspending(args) {
                if (bookOf(args) != good) throw trouble
                listOf(KomgaBookPage(1, "1.png", "image/png", 10, 10, 1, "1 B"))
            }

            else -> null
        }
    }

    private fun bookOf(args: Array<Any?>): KomeliaBook =
        listOf(unreadable, good, withoutPages).first { it.id.value == args[0] }

    private fun settingValue(name: String): Any = when (name) {
        "getUpsamplingMode" -> UpsamplingMode.NEAREST
        "getDownsamplingKernel" -> ReduceKernel.NEAREST
        "getFlashWith" -> ReaderFlashColor.BLACK
        "getReaderType" -> ReaderType.PAGED
        "getFlashDuration" -> 1L
        "getFlashEveryNPages" -> 1
        else -> false
    }

    @OptIn(InternalVoyagerApi::class)
    private val navigator = Navigator(
        listOf<Screen>(ImageReaderScreen(good.id, BookSiblingsContext.Series)),
        "test", fake(), NavigatorDisposeBehavior(), null,
    )
    private val state = ReaderState(
        bookApi = bookApi,
        seriesApi = fake<KomgaSeriesApi> { _, _ -> TestData.series("s1") },
        readListApi = fake<KomgaReadListApi>(),
        navigator = navigator,
        appNotifications = AppNotifications(),
        readerSettingsRepository = fake<ImageReaderSettingsRepository> { method, _ ->
            flowOf(settingValue(method.name.substringBefore('-')))
        },
        currentBookId = MutableStateFlow(null),
        markReadProgress = false,
        stateScope = scope,
        bookSiblingsContext = BookSiblingsContext.Series,
        colorCorrectionRepository = fake<BookColorCorrectionRepository> { _, _ -> emptyFlow<Any>() },
        pageChangeFlow = MutableSharedFlow(),
        komgaEvents = MutableSharedFlow(),
    )

    @Test
    fun `the book between them opens`() = runBlocking {
        state.initialize(good.id)
        assertIs<LoadState.Success<Unit>>(state.state.value)
        val books = state.booksState.value!!
        assertEquals(1, books.currentBookPages.size)
        assertEquals(listOf(unreadable, withoutPages), listOf(books.previousBook, books.nextBook))
        assertEquals(0, books.previousBookPages.size + books.nextBookPages.size)
    }

    @Test
    fun `going back to the unreadable one shows why`() = runBlocking {
        state.initialize(good.id)
        state.loadPreviousBook()
        assertIs<UnreadableBookScreen>(navigator.lastItem)
        assertFalse(unreadable.canBeRead)
        assertEquals(UnreadableReason.KOMGA_PASSWORD, unreadable.unreadableReason())
    }

    /** The strip of covers (25 Dec): each opening is a screen of its own, or it takes over the old one's state. */
    @Test
    fun `jumping to another issue opens it in place of this one`() = runBlocking {
        state.initialize(good.id)
        val before = navigator.lastItem
        state.jumpTo(good)
        assertSame(before, navigator.lastItem, "it is open already")
        state.jumpTo(withoutPages)
        withTimeout(5_000) { while (navigator.lastItem === before) delay(10) }
        assertIs<ImageReaderScreen>(navigator.lastItem)
        assertNotEquals(before.key, navigator.lastItem.key)
        assertEquals(1, navigator.items.size)
    }

    @Test
    fun `going on to one without pages opens it anew`() = runBlocking {
        state.initialize(good.id)
        val before = navigator.lastItem
        state.loadNextBook()
        assertIs<ImageReaderScreen>(navigator.lastItem)
        assertNotSame(before, navigator.lastItem)
    }

    /** Waiting for the server and trying again is right then: the neighbour may be a good book. */
    @Test
    fun `a server that is away is still said`() = runBlocking {
        trouble = IOException("no server")
        state.initialize(good.id)
        assertIs<LoadState.Error>(state.state.value)
        Unit
    }
}
