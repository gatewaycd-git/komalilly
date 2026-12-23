// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.Surface
import snd.komelia.image.ImageSource
import snd.komelia.image.KomeliaImage
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImage
import snd.komelia.image.ReduceKernel
import snd.komelia.image.TilingReaderImage
import snd.komelia.image.TilingReaderImage.ReaderImageTile
import snd.komelia.image.TilingReaderImage.TiledPainter
import snd.komelia.image.UpsamplingMode
import snd.komelia.image.processing.ImageProcessingPipeline
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

/** A page's picture is made for the room it has: other room needs another one, also where the picture is as large. */
class ReaderImageSizeTest {
    private inline fun <reified T : Any> fake(crossinline answer: (String) -> Any?) = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(T::class.java),
    ) { _, method, _ -> answer(method.name) } as T

    private val picture = fake<KomeliaImage> { name ->
        when (name) {
            "getWidth" -> 400
            "getHeight", "getPageHeight" -> 600
            "getPagesLoaded", "getPagesTotal" -> 1
            else -> null
        }
    }

    private class Painter(val room: IntSize, val tiles: List<ReaderImageTile>) : TiledPainter() {
        override val intrinsicSize = Size(1f, 1f)
        override fun DrawScope.onDraw() = Unit
        override fun withSamplingMode(upsamplingMode: UpsamplingMode) = this
    }

    private inner class Page : TilingReaderImage(
        ImageSource.MemorySource(ByteArray(0)), fake<KomeliaImageDecoder> { picture }, ImageProcessingPipeline(),
        MutableStateFlow(true), MutableStateFlow(UpsamplingMode.NEAREST), MutableStateFlow(ReduceKernel.DEFAULT),
        MutableStateFlow(false), ReaderImage.PageId("book", 1),
    ) {
        override fun closeTileBitmaps(tiles: List<ReaderImageTile>) = Unit
        override fun createTilePainter(tiles: List<ReaderImageTile>, displaySize: IntSize, scaleFactor: Double) =
            Painter(displaySize, tiles)

        // one frame, or there would be nothing to paint
        override suspend fun resizeImage(image: KomeliaImage, scaleWidth: Int, scaleHeight: Int): ReaderImageData {
            val frame = Surface.makeRasterN32Premul(1, 1).makeImageSnapshot()
            return ReaderImageData(scaleWidth, scaleHeight, listOf(frame), null)
        }

        override suspend fun getImageRegion(
            image: KomeliaImage, imageRegion: IntRect, scaleWidth: Int, scaleHeight: Int,
        ) = resizeImage(image, scaleWidth, scaleHeight)
    }

    private fun Page.paintedFor(room: IntSize, zoom: Float): Painter = runBlocking {
        requestUpdate(room, zoom, IntRect(0, 0, room.width, room.height))
        withTimeout(5_000) { painter.filterNotNull().first { (it as Painter).room == room } as Painter }
    }

    @Test
    fun `half the room at twice the zoom is another picture`() {
        val page = Page()
        assertEquals(400f, page.paintedFor(IntSize(400, 600), .5f).tiles.single().displayRegion.width)
        assertEquals(200f, page.paintedFor(IntSize(200, 300), 1f).tiles.single().displayRegion.width)
        page.close()
    }
}
