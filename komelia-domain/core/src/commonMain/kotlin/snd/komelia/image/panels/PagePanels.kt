package snd.komelia.image.panels

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.image.ImageRect
import snd.komelia.image.KomeliaImage
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val logger = KotlinLogging.logger("snd.komelia.image.panels.PagePanels")

/** The panels of the reader's pages. Whatever goes wrong with a page, it is shown whole: it never fails. */
class PagePanels(private val readWeights: suspend () -> ByteArray) {
    // pages are loaded several at a time, and each one's pixels are taken out for this
    private val oneAtATime = Mutex()
    private var finder: PanelFinder? = null

    /** In the page's own pixels and in no order. None: the whole page is to be shown. */
    suspend fun find(page: KomeliaImage): List<ImageRect> {
        if (!canHavePanels(page)) return emptyList()
        return try {
            oneAtATime.withLock { withContext(Dispatchers.Default) { findIn(page) } }
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            logger.warn(e) { "no panels found on a page of ${page.width} x ${page.height}: it is shown whole" }
            emptyList()
        }
    }

    /** Not animations, nor strips that are scrolled through. */
    private fun canHavePanels(page: KomeliaImage): Boolean =
        page.pagesLoaded <= 1 && page.width > 0 && page.height > 0 && page.height <= page.width * MOST_TIMES_AS_TALL

    private suspend fun findIn(page: KomeliaImage): List<ImageRect> {
        val finder = finder ?: PanelFinder(readWeights()).also { finder = it }
        val factor = sqrt(page.width.toDouble() * page.height / MOST_PIXELS)
        val found = if (factor <= 1) finder.findOn(page) else {
            val smaller = page.shrink(factor)
            try {
                finder.findOn(smaller)
            } finally {
                smaller.close()
            }
        }
        return found.map {
            ImageRect(
                left = (it.left * page.width).roundToInt().coerceIn(0, page.width),
                top = (it.top * page.height).roundToInt().coerceIn(0, page.height),
                right = (it.right * page.width).roundToInt().coerceIn(0, page.width),
                bottom = (it.bottom * page.height).roundToInt().coerceIn(0, page.height),
            )
        }.filter { it.width > 0 && it.height > 0 }
    }

    private suspend fun PanelFinder.findOn(image: KomeliaImage): List<PanelBox> =
        find(pixelsOf(image.getBytes(), image.width, image.height, image.bands), image.width, image.height)

    private companion object {
        /** The largest pages it was tried on; more only takes memory. */
        const val MOST_PIXELS = 7_000_000
        const val MOST_TIMES_AS_TALL = 3
    }
}

/** 0xRRGGBB from an image's bytes: gray (1 or 2 bytes a pixel, the second one transparency) or color (3 or 4). */
internal fun pixelsOf(bytes: ByteArray, width: Int, height: Int, bands: Int): IntArray {
    require(bands in 1..4) { "a picture with $bands bands" }
    require(bytes.size >= width.toLong() * height * bands) { "${bytes.size} bytes for $width x $height x $bands" }
    val isGray = bands < 3
    return IntArray(width * height) {
        val at = it * bands
        val red = bytes[at].toInt() and 255
        if (isGray) (red shl 16) or (red shl 8) or red
        else (red shl 16) or (bytes[at + 1].toInt() and 255 shl 8) or (bytes[at + 2].toInt() and 255)
    }
}
