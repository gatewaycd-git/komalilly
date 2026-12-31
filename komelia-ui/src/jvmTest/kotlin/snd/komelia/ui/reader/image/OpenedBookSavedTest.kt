// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Opening a book is reading it: the place it opens at is saved at once, so the book comes first in Keep reading
 * without a page being turned. A finished book stays finished, and opening alone never marks a book as read.
 */
class OpenedBookSavedTest {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val saved = mutableListOf<Int?>()
    private var pageCount = 10
    private var keptType = ReaderType.PAGED
    private var direction = "LEFT_TO_RIGHT"

    @AfterTest
    fun cleanup() = scope.cancel()

    private val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }

    private fun settingValue(name: String) = when (name.substringBefore('-')) {
        "getUpsamplingMode" -> flowOf(snd.komelia.image.UpsamplingMode.NEAREST)
        "getDownsamplingKernel" -> flowOf(snd.komelia.image.ReduceKernel.NEAREST)
        "getFlashWith" -> flowOf(snd.komelia.settings.model.ReaderFlashColor.BLACK)
        "getReaderType" -> flowOf(keptType)
        "getFlashDuration" -> flowOf(1L)
        "getFlashEveryNPages" -> flowOf(1)
        else -> flowOf(false)
    }

    private suspend fun open(book: KomeliaBook, markReadProgress: Boolean = true): ReaderState {
        val bookApi = fake<KomgaBookApi> { method, args ->
            when {
                method.name.startsWith("isContentLocal") -> false
                method.name.startsWith("getOne") -> book
                method.name.startsWith("getBookPages") -> (1..pageCount).map {
                    KomgaBookPage(it, "$it.png", "image/png", 10, 10, 1, "1 B")
                }

                method.name.startsWith("markReadProgress") -> {
                    saved += (args[1] as KomgaBookReadProgressUpdateRequest).page
                    Unit
                }

                else -> null
            }
        }
        val state = ReaderState(
            bookApi = bookApi,
            seriesApi = fake<KomgaSeriesApi> { method, _ ->
                if (method.name.startsWith("getOneSeries")) TestData.series("s1", direction = direction) else null
            },
            readListApi = fake<KomgaReadListApi>(),
            navigator = navigator,
            appNotifications = AppNotifications(),
            readerSettingsRepository = fake<ImageReaderSettingsRepository> { method, _ ->
                settingValue(method.name) ?: emptyFlow<Any>()
            },
            currentBookId = MutableStateFlow(null),
            markReadProgress = markReadProgress,
            stateScope = scope,
            bookSiblingsContext = BookSiblingsContext.Series,
            colorCorrectionRepository = fake<BookColorCorrectionRepository>(),
            pageChangeFlow = MutableSharedFlow(),
        )
        withTimeout(5_000) { state.initialize(book.id) }
        assertIs<LoadState.Success<Unit>>(state.state.value)
        return state
    }

    @Test
    fun `a book not begun is saved on its first page`() = runBlocking {
        open(TestData.book("b1"))
        assertEquals(listOf<Int?>(1), saved)
    }

    @Test
    fun `a book being read is saved where it was, at the time of opening`() = runBlocking {
        open(TestData.book("b1", progress = 4 to "2026-12-01T10:00:00Z"))
        assertEquals(listOf<Int?>(4), saved)
    }

    @Test
    fun `a finished book stays finished`() = runBlocking {
        open(TestData.book("b1", progress = 10 to "2026-12-01T10:00:00Z", completed = true))
        assertEquals(emptyList(), saved)
    }

    @Test
    fun `opening a book of one page doesn't mark it read`() = runBlocking {
        pageCount = 1
        open(TestData.book("b1"))
        assertEquals(emptyList(), saved)
    }

    @Test
    fun `a book read without recording is not saved`() = runBlocking {
        open(TestData.book("b1"), markReadProgress = false)
        assertEquals(emptyList(), saved)
    }

    @Test
    fun `Panels mode stays on for every series but webtoons`() = runBlocking {
        val opensWith = { kept: ReaderType, readingDirection: String ->
            keptType = kept
            direction = readingDirection
            runBlocking { open(TestData.book("b1")).readerType.value }
        }
        assertEquals(ReaderType.PANELS, opensWith(ReaderType.PANELS, "LEFT_TO_RIGHT"))
        assertEquals(ReaderType.PANELS, opensWith(ReaderType.PANELS, "RIGHT_TO_LEFT"))
        assertEquals(ReaderType.PANELS, opensWith(ReaderType.PANELS, "VERTICAL"))
        assertEquals(ReaderType.CONTINUOUS, opensWith(ReaderType.PANELS, "WEBTOON"))
        assertEquals(ReaderType.PAGED, opensWith(ReaderType.CONTINUOUS, "RIGHT_TO_LEFT"))
        assertEquals(ReaderType.CONTINUOUS, opensWith(ReaderType.CONTINUOUS, "VERTICAL"))
    }
}
