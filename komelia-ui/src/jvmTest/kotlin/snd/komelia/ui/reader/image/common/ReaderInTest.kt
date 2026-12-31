// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.Navigator
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.AppNotifications
import snd.komelia.AppWindowState
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.image.panels.PagePanels
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LocalKeyEvents
import snd.komelia.ui.LocalKomgaEvents
import snd.komelia.ui.LocalNotifications
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowHeight
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.fake
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.reader.image.BookState
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komelia.ui.reader.image.continuous.ContinuousReaderState
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.reader.image.panels.PanelsReaderState
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.Store
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest

/** The comic reader with a book of which the pages never arrive: which page it is at is all that counts. */
@OptIn(ExperimentalTestApi::class)
internal class ReaderInTest(markReadProgress: Boolean = false) : AutoCloseable {
    /** What was saved of which book, with markReadProgress. */
    val saved = ConcurrentLinkedQueue<Pair<String, Int>>()
    val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    val settings = Store(ImageReaderSettingsRepository::class.java).repo

    /** The books of the series beyond those a test opens the reader with, in order, each with its number of pages. */
    val series = mutableListOf<Pair<KomeliaBook, Int>>()

    /** For the strip of covers; null: they can't be had. */
    var issues: List<KomeliaBook>? = emptyList()

    private fun beside(book: Any?, step: Int): KomeliaBook? {
        val index = series.indexOfFirst { it.first.id.value == "$book" }
        return if (index < 0) null else series.getOrNull(index + step)?.first
    }

    // the pages never arrive: which one it is is all that counts
    val bookApi: KomgaBookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("getPage") -> suspending(args) { awaitCancellation() }
            method.name.startsWith("isContentLocal") -> false
            method.name.startsWith("getBookSiblingNext") -> beside(args[0], 1)
            method.name.startsWith("getBookSiblingPrevious") -> beside(args[0], -1)
            method.name.startsWith("getBookList") -> suspending(args) {
                TestData.page(issues ?: throw java.io.IOException("the server is gone"))
            }

            method.name.startsWith("getBookPages") -> series.first { it.first.id.value == "${args[0]}" }.second
                .let { count -> (1..count).map { KomgaBookPage(it, "$it.jpg", "image/jpeg", 1000, 1500, 1, "1") } }
            method.name.startsWith("markReadProgress") -> {
                saved += "${args[0]}" to (args[1] as KomgaBookReadProgressUpdateRequest).page!!
                Unit
            }

            else -> null
        }
    }
    val loader = BookImageLoader(
        MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
    )
    val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }
    val pageChanges = MutableSharedFlow<Unit>()
    val scale = ScreenScaleState()
    val reader = ReaderState(
        bookApi = bookApi,
        seriesApi = fake<KomgaSeriesApi>(),
        readListApi = fake<KomgaReadListApi>(),
        navigator = navigator,
        appNotifications = AppNotifications(),
        readerSettingsRepository = settings,
        currentBookId = MutableStateFlow(null),
        markReadProgress = markReadProgress,
        stateScope = scope,
        bookSiblingsContext = BookSiblingsContext.Series,
        colorCorrectionRepository = fake<BookColorCorrectionRepository>(),
        pageChangeFlow = pageChanges,
    )
    val paged = PagedReaderState(scope, settings, AppNotifications(), reader, loader, pageChanges, scale)
    val continuous = ContinuousReaderState(
        scope, reader, loader, settings, AppNotifications(), fake<ReaderImageFactory>(), pageChanges, scale,
    )
    val panels = PanelsReaderState(
        scope, settings, AppNotifications(), reader, loader, pageChanges, PagePanels { ByteArray(0) }, scale,
    )

    var exits = 0
    val hint = ReaderHint()

    /** The window the reader is in: only whether it is full screen. */
    class TestWindow : AppWindowState {
        override val isFullscreen = MutableStateFlow(false)
        override fun setFullscreen(enabled: Boolean) {
            isFullscreen.value = enabled
        }
    }

    val window = TestWindow()

    /** The keys that nothing in the reader used: they are the window's. */
    val unused = mutableListOf<KeyEvent>()

    /** What the window then tells everything in it, as FullScreenKeys does. */
    private val windowKeys = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 100)

    private fun onUnused(event: KeyEvent) {
        unused += event
        if (event.key != Key.Escape) return
        if (window.isFullscreen.value && event.type == KeyEventType.KeyDown) window.setFullscreen(false)
        else windowKeys.tryEmit(event)
    }

    /** Can be switched while the book is open. */
    val gamerMode = mutableStateOf(false)

    override fun close() = scope.cancel()

    val page get() = paged.currentSpreadIndex.value + 1

    fun pages(count: Int) = (1..count).map { PageMetadata(KomgaBookId("book"), it, null) }

    fun open(
        test: ComposeUiTest,
        pages: Int = 8,
        at: Int = 2,
        previous: Boolean = false,
        next: Boolean = false,
        gamerMode: Boolean = false,
        platform: PlatformType = PlatformType.DESKTOP,
        type: ReaderType = ReaderType.PAGED,
        height: Dp = 600.dp,
        width: Dp = 900.dp,
        previousPages: Int = 0,
        nextPages: Int = 0,
        nextBook: KomeliaBook = TestData.book("after"),
        previousBook: KomeliaBook = TestData.book("before"),
        book: KomeliaBook = TestData.book("book"),
        windowWidth: WindowSizeClass = WindowSizeClass.FULL,
    ) {
        this.gamerMode.value = gamerMode
        reader.readerType.value = type
        reader.booksState.value = BookState(
            currentBook = book,
            currentBookPages = pages(pages),
            previousBook = previousBook.takeIf { previous },
            previousBookPages = (1..previousPages).map { PageMetadata(KomgaBookId("before"), it, null) },
            nextBook = nextBook.takeIf { next },
            nextBookPages = (1..nextPages).map { PageMetadata(KomgaBookId("after"), it, null) },
        )
        paged.pageSpreads.value = pages(pages).map { listOf(it) }
        paged.currentSpreadIndex.value = at
        test.setContent {
            CompositionLocalProvider(
                LocalPlatform provides platform,
                LocalNotifications provides AppNotifications(),
                LocalKeyEvents provides windowKeys,
                LocalKomgaEvents provides MutableSharedFlow(),
                LocalWindowState provides window,
                LocalWindowWidth provides windowWidth,
                LocalWindowHeight provides WindowSizeClass.FULL,
                LocalReaderKeys provides ReaderKeys(this.gamerMode.value),
            ) {
                Box(
                    Modifier.size(width, height).testTag("reader").onKeyEvent {
                        onUnused(it)
                        false
                    }
                ) {
                    ReaderContent(
                        commonReaderState = reader,
                        pagedReaderState = paged,
                        continuousReaderState = continuous,
                        panelsReaderState = panels,
                        screenScaleState = scale,
                        isColorCorrectionActive = false,
                        onColorCorrectionClick = {},
                        onExit = { exits++ },
                        hint = hint,
                    )
                }
            }
        }
        test.waitForIdle()
    }
}
