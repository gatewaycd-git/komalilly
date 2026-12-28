// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.image.panels.PagePanels
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertIs

/**
 * A book that didn't load: the try ends there. It used to go on waiting for the size of a reader that isn't shown, and
 * a second try then woke it, so the reader was set up twice.
 */
class ReaderLoadAgainTest {
    private val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }
    private val bookApi = fake<KomgaBookApi> { method, _ ->
        if (method.name.startsWith("isContentLocal")) false else throw IOException("no server")
    }
    private val settings = fake<ImageReaderSettingsRepository> { method, _ ->
        // any value of the right kind: the book never gets as far as being shown
        settingValue(method.name) ?: emptyFlow<Any>()
    }

    private fun settingValue(name: String) = when (name.substringBefore('-')) {
        "getUpsamplingMode" -> flowOf(snd.komelia.image.UpsamplingMode.NEAREST)
        "getDownsamplingKernel" -> flowOf(snd.komelia.image.ReduceKernel.NEAREST)
        "getFlashWith" -> flowOf(snd.komelia.settings.model.ReaderFlashColor.BLACK)
        "getReaderType" -> flowOf(snd.komelia.settings.model.ReaderType.PAGED)
        "getFlashDuration" -> flowOf(1L)
        "getFlashEveryNPages" -> flowOf(1)
        else -> flowOf(false)
    }

    @Test
    fun theTryThatFailedIsOver() = runBlocking<Unit> {
        val vm = ReaderViewModel(
            bookApi = bookApi,
            seriesApi = fake<KomgaSeriesApi>(),
            readListApi = fake<KomgaReadListApi>(),
            navigator = navigator,
            appNotifications = AppNotifications(),
            readerSettingsRepository = settings,
            imageLoader = BookImageLoader(
                MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
            ),
            readerImageFactory = fake<ReaderImageFactory>(),
            markReadProgress = false,
            currentBookId = MutableStateFlow(null),
            bookSiblingsContext = BookSiblingsContext.Series,
            colorCorrectionRepository = fake<BookColorCorrectionRepository>(),
            onnxRuntime = null,
            panelDetector = null,
            pagePanels = PagePanels { ByteArray(0) },
            panelsMode = flowOf(false),
            upscaler = null,
            colorCorrectionIsActive = flowOf(false),
        )

        withTimeout(5_000) { vm.initialize(KomgaBookId("b1")) }
        assertIs<LoadState.Error>(vm.readerState.state.value)
        withTimeout(5_000) { vm.initialize(KomgaBookId("b1")) }
        assertIs<LoadState.Error>(vm.readerState.state.value)
    }
}
