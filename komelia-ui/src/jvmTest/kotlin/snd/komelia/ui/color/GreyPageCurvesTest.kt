// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.color

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.color.ColorCorrectionType
import snd.komelia.color.ColorCurveBookPoints
import snd.komelia.color.ColorCurvePoints
import snd.komelia.color.CurvePoint
import snd.komelia.color.CurvePointType
import snd.komelia.color.defaultPoints
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.ImageFormat
import snd.komelia.image.ImageRect
import snd.komelia.image.KomeliaImage
import snd.komelia.image.ReaderImage
import snd.komelia.image.ReduceKernel
import snd.komelia.image.processing.ColorCorrectionStep
import snd.komga.client.book.KomgaBookId
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

private object BookColorCurves {
    private val bent = listOf(CurvePoint(0f, 0.2f, CurvePointType.SMOOTH), CurvePoint(1f, 1f, CurvePointType.SMOOTH))
    fun repository() = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(BookColorCorrectionRepository::class.java),
    ) { _, method, _ ->
        when (method.name.substringBefore('-')) {
            "getCurrentType" -> flowOf(ColorCorrectionType.COLOR_CURVES)
            "getCurve" -> flowOf(
                ColorCurveBookPoints(
                    KomgaBookId("book"), ColorCurvePoints(bent, bent, defaultPoints, defaultPoints),
                )
            )
            else -> error(method.name)
        }
    } as BookColorCorrectionRepository
}

class GreyPageCurvesTest {
    private class Grey(private val made: MutableList<Grey>) : KomeliaImage {
        var closed = false
        init { made += this }
        override val width = 4
        override val height = 4
        override val bands = 1
        override val type = ImageFormat.GRAYSCALE_8
        override val pagesLoaded = 1
        override val pagesTotal = 1
        override val pageHeight = 4
        override val pageDelays: IntArray? = null
        override suspend fun extractArea(rect: ImageRect) = Grey(made)
        override suspend fun resize(scaleWidth: Int, scaleHeight: Int, linear: Boolean, kernel: ReduceKernel) =
            Grey(made)

        override suspend fun shrink(factor: Double) = Grey(made)
        override suspend fun findTrim() = ImageRect(0, 0, 0, 0)
        override suspend fun makeHistogram() = Grey(made)
        override suspend fun mapLookupTable(table: ByteArray) = Grey(made)
        override suspend fun getBytes() = ByteArray(0)
        override fun close() { closed = true }
    }

    /** A grey page in a book with a curve for all colours and one for red. */
    @Test
    fun aGreyPageWithBothKindsOfCurve() = runBlocking {
        val step = ColorCorrectionStep(BookColorCurves.repository())
        step.setBookFlow(MutableStateFlow(KomgaBookId("book")))
        withTimeout(10_000) { while (step.channelsLut.value == null) delay(10) }
        val result = step.process(ReaderImage.PageId("book", 1), Grey(mutableListOf())) as Grey
        assertEquals(false, result.closed, "the picture handed on is closed already")
    }
}
