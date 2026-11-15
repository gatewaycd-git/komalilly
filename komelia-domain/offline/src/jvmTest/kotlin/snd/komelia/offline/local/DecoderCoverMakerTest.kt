// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.coroutines.runBlocking
import snd.komelia.image.ImageFormat
import snd.komelia.image.ImageRect
import snd.komelia.image.KomeliaImage
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReduceKernel
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

class DecoderCoverMakerTest {

    /** A decoder that "shrinks" any page to a 2 x 3 red image, like the real one gives raw pixels. */
    private class FakeImage(override val bands: Int) : KomeliaImage {
        override val width = 2
        override val height = 3
        override val type = if (bands == 4) ImageFormat.RGBA_8888 else ImageFormat.GRAYSCALE_8
        override val pagesLoaded = 1
        override val pagesTotal = 1
        override val pageHeight = 3
        override val pageDelays: IntArray? = null
        override suspend fun getBytes(): ByteArray =
            if (bands == 4) ByteArray(width * height * 4) { i -> if (i % 4 == 0 || i % 4 == 3) -1 else 0 }
            else ByteArray(width * height) { 0x80.toByte() }
        override suspend fun extractArea(rect: ImageRect): KomeliaImage = this
        override suspend fun resize(scaleWidth: Int, scaleHeight: Int, linear: Boolean, kernel: ReduceKernel) = this
        override suspend fun shrink(factor: Double): KomeliaImage = this
        override suspend fun findTrim(): ImageRect = ImageRect(0, 0, width, height)
        override suspend fun makeHistogram(): KomeliaImage = this
        override suspend fun mapLookupTable(table: ByteArray): KomeliaImage = this
        override fun close() = Unit
    }

    private class FakeDecoder(private val bands: Int) : KomeliaImageDecoder {
        override suspend fun decode(encoded: ByteArray, nPages: Int?) = FakeImage(bands)
        override suspend fun decodeFromFile(path: String, nPages: Int?) = FakeImage(bands)
        override suspend fun decodeAndResize(
            encoded: ByteArray, scaleWidth: Int, scaleHeight: Int, crop: Boolean, nPages: Int?,
        ) = FakeImage(bands)

        override suspend fun decodeAndResize(
            path: String, scaleWidth: Int, scaleHeight: Int, crop: Boolean, nPages: Int?,
        ) = FakeImage(bands)
    }

    @Test
    fun colourAndGreyPagesBecomeJpegCovers() = runBlocking {
        for (bands in listOf(4, 1)) {
            val cover = DecoderCoverMaker(FakeDecoder(bands)).make(byteArrayOf(1, 2, 3))!!
            assertEquals("image/jpeg", cover.mediaType)
            assertEquals(2 to 3, cover.width to cover.height)
            val decoded = ImageIO.read(cover.bytes.inputStream())
            assertEquals(2 to 3, decoded.width to decoded.height)
            if (bands == 4) assertEquals(true, (decoded.getRGB(0, 0) shr 16 and 0xFF) > 200, "red stays red")
        }
    }
}
