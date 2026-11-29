// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.KomeliaPanelDetector
import snd.komelia.image.ReaderImageFactory
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.onnxruntime.OnnxRuntimeExecutionProvider
import snd.komelia.onnxruntime.OnnxRuntimeRfDetr
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.reader.image.panels.PanelsReaderState
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookId
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Closing the reader stops the pages still being loaded: on a slow connection they went on for nothing. */
class ReaderStopTest {
    private val started = AtomicInteger()
    private val finished = AtomicInteger()
    private val serverAnswers = CompletableDeferred<Unit>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @AfterTest
    fun cleanup() = scope.cancel()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("getPage") -> {
                suspending(args) {
                    started.incrementAndGet()
                    serverAnswers.await()
                    finished.incrementAndGet()
                    ByteArray(0)
                }
            }

            method.name.startsWith("isContentLocal") -> false
            else -> null
        }
    }
    private val settings = fake<ImageReaderSettingsRepository> { _, _ -> emptyFlow<Any>() }
    private val loader = BookImageLoader(
        MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
    )

    // made without its constructor: nothing here navigates
    private val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }
    private val readerState = ReaderState(
        bookApi = bookApi,
        seriesApi = fake<KomgaSeriesApi>(),
        readListApi = fake<KomgaReadListApi>(),
        navigator = navigator,
        appNotifications = AppNotifications(),
        readerSettingsRepository = settings,
        currentBookId = MutableStateFlow(null),
        markReadProgress = false,
        stateScope = scope,
        bookSiblingsContext = BookSiblingsContext.Series,
        colorCorrectionRepository = fake<BookColorCorrectionRepository>(),
        pageChangeFlow = MutableSharedFlow(),
    )
    private val panelDetector = object : KomeliaPanelDetector(
        fake<OnnxRuntimeRfDetr>(), OnnxRuntimeExecutionProvider.CPU, MutableStateFlow(0), emptyFlow(),
    ) {
        override fun getModelPath() = null
    }
    private val pages = (1..5).map { PageMetadata(KomgaBookId("book"), it, null) }

    private fun checkStopped(stop: () -> Unit) = runBlocking {
        repeat(200) { if (started.get() < 3) delay(25) }
        assertTrue(started.get() >= 3, "the page and its neighbours are being loaded")
        stop()
        delay(200)
        serverAnswers.complete(Unit)
        delay(300)
        assertEquals(0, finished.get(), "pages loaded after the reader was closed")
    }

    @Test
    fun paged() {
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
        )
        reader.pageSpreads.value = pages.map { listOf(it) }
        reader.onPageChange(2)
        checkStopped { reader.stop() }
    }

    @Test
    fun panels() {
        val reader = PanelsReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(),
            panelDetector, ScreenScaleState(),
        )
        reader.pageMetadata.value = pages
        reader.onPageChange(2)
        checkStopped { reader.stop() }
    }
}
