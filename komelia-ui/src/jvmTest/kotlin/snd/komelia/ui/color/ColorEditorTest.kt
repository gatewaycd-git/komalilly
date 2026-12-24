// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.color

import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.color.ColorCorrectionType
import snd.komelia.color.ColorCurveBookPoints
import snd.komelia.color.ColorCurvePoints
import snd.komelia.color.ColorCurvePreset
import snd.komelia.color.CurvePoint
import snd.komelia.color.CurvePointType
import snd.komelia.color.defaultPoints
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.color.repository.ColorCurvePresetRepository
import snd.komelia.color.repository.ColorLevelsPresetRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.ImageFormat
import snd.komelia.image.ImageRect
import snd.komelia.image.KomeliaImage
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.image.ReduceKernel
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ColorEditorTest {
    private val bent = listOf(CurvePoint(0f, 0.2f, CurvePointType.SMOOTH), CurvePoint(1f, 1f, CurvePointType.SMOOTH))
    private val curve = ColorCurvePoints(bent, defaultPoints, defaultPoints, defaultPoints)
    private val written = mutableListOf<String>()
    private val stored = mutableListOf(ColorCurvePreset("mine", curve), ColorCurvePreset("other", curve))

    private class Picture : KomeliaImage {
        override val width = 40
        override val height = 40
        override val bands = 1
        override val type = ImageFormat.GRAYSCALE_8
        override val pagesLoaded = 1
        override val pagesTotal = 1
        override val pageHeight = 40
        override val pageDelays: IntArray? = null
        override suspend fun extractArea(rect: ImageRect) = this
        override suspend fun resize(scaleWidth: Int, scaleHeight: Int, linear: Boolean, kernel: ReduceKernel) = this
        override suspend fun shrink(factor: Double) = this
        override suspend fun findTrim() = ImageRect(0, 0, 0, 0)
        override suspend fun makeHistogram() = this
        override suspend fun mapLookupTable(table: ByteArray) = this
        override suspend fun getBytes() = ByteArray(256)
        override fun close() = Unit
    }

    private fun viewModel() = ColorCorrectionViewModel(
        bookColorCorrectionRepository = fake<BookColorCorrectionRepository> { method, _ ->
            when (val name = method.name.substringBefore('-')) {
                "getCurrentType" -> flowOf(ColorCorrectionType.COLOR_CURVES)
                "getCurve" -> flowOf(ColorCurveBookPoints(KomgaBookId("b1"), curve))
                "getLevels" -> flowOf(null)
                else -> Unit.also { written += name }
            }
        },
        curvePresetRepository = fake<ColorCurvePresetRepository> { method, args ->
            when (method.name.substringBefore('-')) {
                "getPresets" -> stored.toList()
                "deletePreset" -> Unit.also { stored.remove(args[0]) }
                else -> Unit
            }
        },
        levelsPresetRepository = fake<ColorLevelsPresetRepository> { _, _ -> emptyList<Any>() },
        imageLoader = BookImageLoader(
            MutableStateFlow(fake<KomgaBookApi> { _, args -> suspending(args) { ByteArray(1) } }),
            fake<KomeliaImageDecoder> { _, args -> suspending(args) { Picture() } },
            fake<ReaderImageFactory>(), diskCache = null,
        ),
        appNotifications = AppNotifications(), bookId = KomgaBookId("b1"), pageNumber = 1,
    )

    /** "Levels" is only looked at, nothing is set there. The curve the book had is still there afterwards. */
    @Test
    fun aLookAtLevels() = runBlocking {
        val vm = viewModel()
        vm.initialize()
        assertIs<LoadState.Success<Unit>>(vm.state.value)
        vm.onCurveTypeChange(ColorCorrectionType.COLOR_LEVELS)
        delay(200)
        vm.onSave()
        assertEquals(false, "deleteSettings" in written, "$written")
    }

    @Test
    fun aDeletedPreset() = runBlocking {
        val vm = viewModel()
        vm.initialize()
        vm.curvesState.presetsState.onPresetDelete(stored.first())
        delay(500)
        assertEquals(listOf("other"), stored.map { it.name })
    }
}
