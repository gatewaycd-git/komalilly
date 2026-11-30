// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.color

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.color.repository.ColorCurvePresetRepository
import snd.komelia.color.repository.ColorLevelsPresetRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Leaving color correction saves. Before anything was loaded that saved "nothing", deleting what the book had. */
class ColorCorrectionSaveTest {
    private val written = mutableListOf<String>()
    private val saved = fake<BookColorCorrectionRepository> { method, _ ->
        val name = method.name.substringBefore('-')
        if (name.startsWith("get")) emptyFlow<Any>() else Unit.also { written += name }
    }
    private val noServer = fake<KomgaBookApi> { _, _ -> throw IOException("no server") }

    private fun viewModel() = ColorCorrectionViewModel(
        bookColorCorrectionRepository = saved,
        curvePresetRepository = fake<ColorCurvePresetRepository>(),
        levelsPresetRepository = fake<ColorLevelsPresetRepository>(),
        imageLoader = BookImageLoader(
            MutableStateFlow(noServer), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
        ),
        appNotifications = AppNotifications(),
        bookId = KomgaBookId("b1"),
        pageNumber = 1,
    )

    @Test
    fun leftBeforeThePageHasLoadedNothingIsWritten() = runBlocking {
        viewModel().onSave()
        assertEquals(emptyList(), written)
    }

    @Test
    fun leftWithThePageThatDidntLoadNothingIsWritten() = runBlocking {
        val vm = viewModel()
        vm.initialize()
        assertIs<LoadState.Error>(vm.state.value)

        vm.onSave()
        assertEquals(emptyList(), written)
    }
}
