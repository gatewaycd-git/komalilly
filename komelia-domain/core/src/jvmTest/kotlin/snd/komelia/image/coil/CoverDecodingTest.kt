// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import coil3.PlatformContext
import coil3.request.Options
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.image.KomeliaImage
import snd.komelia.image.KomeliaImageDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** How covers are scaled and cut, and that a screen full of them leaves the app's other work its threads. */
class CoverDecodingTest {

    /** Stands in for vips: counts the covers being decoded, holds them until [release], then fails. */
    private class HeldDecoder : KomeliaImageDecoder {
        var now = 0
        var most = 0
        var asked = 0
        val release = CompletableDeferred<Unit>()

        override suspend fun decode(encoded: ByteArray, nPages: Int?): KomeliaImage {
            asked++
            now++
            most = maxOf(most, now)
            try {
                release.await()
                error("a cover that can't be read")
            } finally {
                now--
            }
        }

        override suspend fun decodeFromFile(path: String, nPages: Int?) = decode(ByteArray(0), nPages)
        override suspend fun decodeAndResize(
            path: String, scaleWidth: Int, scaleHeight: Int, crop: Boolean, nPages: Int?,
        ) = decode(ByteArray(0), nPages)

        override suspend fun decodeAndResize(
            encoded: ByteArray, scaleWidth: Int, scaleHeight: Int, crop: Boolean, nPages: Int?,
        ) = decode(encoded, nPages)
    }

    private val options = Options(PlatformContext.INSTANCE)

    @Test
    fun `covers never take more than half the cores`() {
        assertEquals(listOf(1, 1, 1, 2, 4, 4), listOf(1, 2, 3, 4, 8, 24).map { coversAtOnce(it) })
    }

    @Test
    fun `only a few covers are decoded at once and one that fails gives its turn back`() = runTest {
        val vips = HeldDecoder()
        val decoder = CoilAwareDecoder(vips, coversAtOnce = 3)
        val covers = List(20) { async { runCatching { decoder.decodeCover(ByteArray(1), options) } } }
        runCurrent()
        assertEquals(3, vips.now)
        vips.release.complete(Unit)
        assertEquals(20, covers.awaitAll().count { it.isFailure })
        assertEquals(20, vips.asked)
        assertEquals(3, vips.most)
    }

    @Test
    fun `a cover scrolled away while it waits is never decoded`() = runTest {
        val vips = HeldDecoder()
        val decoder = CoilAwareDecoder(vips, coversAtOnce = 1)
        val first = launch { runCatching { decoder.decodeCover(ByteArray(1), options) } }
        runCurrent()
        val gone = launch { decoder.decodeCover(ByteArray(1), options) }
        runCurrent()
        gone.cancel()
        vips.release.complete(Unit)
        first.join()
        gone.join()
        assertEquals(1, vips.asked)
    }

    @Test
    fun `a taller cover fills the width and is cut evenly above and below`() {
        assertEquals(CoverCut(200, 400, 0, 50, 200, 300), coverCut(400, 800, 200, 300, crop = true))
    }

    @Test
    fun `a small cover is enlarged to the exact size`() {
        assertEquals(CoverCut(200, 300, 0, 0, 200, 300), coverCut(20, 30, 200, 300, crop = true))
    }

    @Test
    fun `without cutting it fits inside`() {
        assertEquals(CoverCut(150, 300, 0, 0, 150, 300), coverCut(400, 800, 200, 300, crop = false))
        assertEquals(CoverCut(200, 1, 0, 0, 200, 1), coverCut(9000, 3, 200, 300, crop = false))
    }

    @Test
    fun `odd sizes always leave enough to cut from`() {
        for (w in 1..60) for (h in 1..60) {
            val cut = checkNotNull(coverCut(w * 7, h * 11, 271, 385, crop = true))
            check(cut.left >= 0 && cut.top >= 0)
            check(cut.left + 271 <= cut.scaledWidth && cut.top + 385 <= cut.scaledHeight) { "$w x $h: $cut" }
        }
    }

    @Test
    fun `a picture without a size or a hair-thin strip is left to vips`() {
        assertNull(coverCut(0, 100, 200, 300, crop = true))
        assertNull(coverCut(30_000, 2, 200, 300, crop = true))
    }

    @Test
    fun `a large page is read smaller but never smaller than the cover`() {
        fun smaller(w: Int, h: Int) = halvings(w, h, checkNotNull(coverCut(w, h, 272, 387, crop = true)))
        assertEquals(1, smaller(100, 150))
        assertEquals(1, smaller(400, 600))
        assertEquals(2, smaller(600, 900))
        assertEquals(8, smaller(2400, 3600))
    }
}
