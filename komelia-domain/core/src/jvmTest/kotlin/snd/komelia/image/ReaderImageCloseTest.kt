// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import snd.komelia.image.processing.ImageProcessingPipeline
import snd.komelia.image.processing.ProcessingStep
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A page's image is native memory: it may only be freed once nothing works on it any more. */
class ReaderImageCloseTest {
    /** [closed] counts; [usedAfterClose] is what would be a crash in native code. */
    private class FakeImage : KomeliaImage {
        val closed = AtomicInteger()
        override val width = 400
        override val height = 600
        override val bands = 4
        override val type = ImageFormat.RGBA_8888
        override val pagesLoaded = 1
        override val pagesTotal = 1
        override val pageHeight = 600
        override val pageDelays: IntArray? = null
        override suspend fun extractArea(rect: ImageRect) = this
        override suspend fun resize(scaleWidth: Int, scaleHeight: Int, linear: Boolean, kernel: ReduceKernel) = this
        override suspend fun shrink(factor: Double) = this
        override suspend fun findTrim() = ImageRect(0, 0, 0, 0)
        override suspend fun makeHistogram() = this
        override suspend fun mapLookupTable(table: ByteArray) = this
        override suspend fun getBytes() = ByteArray(0)
        override fun close() {
            closed.incrementAndGet()
        }
    }

    private val decoded = mutableListOf<FakeImage>()
    private val usedAfterClose = AtomicInteger()
    private var resizeStarted = CompletableDeferred<Unit>()
    private val resizeMayEnd = CompletableDeferred<Unit>()
    private val pipeline = ImageProcessingPipeline()

    private val decoder = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(KomeliaImageDecoder::class.java),
    ) { _, _, _ -> FakeImage().also { synchronized(decoded) { decoded += it } } } as KomeliaImageDecoder

    private inner class Page : TilingReaderImage(
        ImageSource.MemorySource(ByteArray(0)), decoder, pipeline, MutableStateFlow(true),
        MutableStateFlow(UpsamplingMode.NEAREST), MutableStateFlow(ReduceKernel.DEFAULT), MutableStateFlow(false),
        ReaderImage.PageId("book", 1),
    ) {
        override fun closeTileBitmaps(tiles: List<ReaderImageTile>) = Unit

        override fun createTilePainter(tiles: List<ReaderImageTile>, displaySize: IntSize, scaleFactor: Double) =
            object : TiledPainter() {
                override val intrinsicSize = Size(1f, 1f)
                override fun DrawScope.onDraw() = Unit
                override fun withSamplingMode(upsamplingMode: UpsamplingMode) = this
            }

        // what a native call does: it can't be cancelled, and it reads the image until it ends
        private suspend fun work(image: KomeliaImage) = withContext(Dispatchers.IO + NonCancellable) {
            resizeStarted.complete(Unit)
            withTimeout(10_000) { resizeMayEnd.await() }
            if ((image as FakeImage).closed.get() > 0) usedAfterClose.incrementAndGet()
            ReaderImageData(1, 1, emptyList(), null)
        }

        override suspend fun resizeImage(image: KomeliaImage, scaleWidth: Int, scaleHeight: Int) = work(image)
        override suspend fun getImageRegion(
            image: KomeliaImage, imageRegion: IntRect, scaleWidth: Int, scaleHeight: Int,
        ) = work(image)
    }

    private fun Page.show() = requestUpdate(IntSize(400, 600), 1f, IntRect(0, 0, 400, 600))

    private suspend fun eventually(what: String, condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            delay(25)
        }
        assertTrue(condition(), what)
    }

    @Test
    fun `closed while a resize is running`() = runBlocking {
        val page = Page()
        page.originalSize.filterNotNull().first()
        page.show()
        withTimeout(5_000) { resizeStarted.await() }
        page.close()
        delay(200)
        resizeMayEnd.complete(Unit)
        eventually("freed once the resize ended") { decoded.single().closed.get() > 0 }
        delay(100)
        assertEquals(0, usedAfterClose.get(), "freed while the resize was reading it")
    }

    @Test
    fun `a processing step changed while a resize is running`() = runBlocking {
        var changed: () -> Unit = {}
        // a step that makes its own image, as colour correction and border cropping do
        pipeline.addStep(object : ProcessingStep {
            override suspend fun process(pageId: ReaderImage.PageId, image: KomeliaImage): KomeliaImage =
                FakeImage().also { synchronized(decoded) { decoded += it } }

            override suspend fun addChangeListener(callback: () -> Unit) {
                changed = callback
            }
        })
        delay(200)
        val page = Page()
        page.originalSize.filterNotNull().first()
        page.show()
        withTimeout(5_000) { resizeStarted.await() }
        changed()
        delay(300)
        resizeMayEnd.complete(Unit)
        delay(500)
        assertEquals(0, usedAfterClose.get(), "the changed image was freed while the resize was reading it")
        page.close()
        eventually("all freed in the end") { synchronized(decoded) { decoded.all { it.closed.get() > 0 } } }
    }

    @Test
    fun `closed by several at once frees it only once`() = runBlocking {
        suspend fun timesFreed(closes: Int): Int {
            synchronized(decoded) { decoded.clear() }
            val page = Page()
            page.originalSize.filterNotNull().first()
            coroutineScope { repeat(closes) { launch(Dispatchers.IO) { page.close() } } }
            eventually("freed") { decoded.single().closed.get() > 0 }
            delay(100)
            return decoded.single().closed.get()
        }
        assertEquals(timesFreed(closes = 1), timesFreed(closes = 8))
    }

    @Test
    fun `closed with nothing running frees the image at once`() = runBlocking {
        val page = Page()
        page.originalSize.filterNotNull().first()
        page.close()
        eventually("freed") { decoded.single().closed.get() > 0 }
    }
}
