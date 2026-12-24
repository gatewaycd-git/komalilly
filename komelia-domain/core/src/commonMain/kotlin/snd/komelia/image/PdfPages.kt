// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import androidx.compose.ui.unit.IntSize
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import snd.komga.client.book.KomgaBookId
import kotlin.math.sqrt

private val logger = KotlinLogging.logger("snd.komelia.image.PdfPages")
private val pdfMark = "%PDF".encodeToByteArray()
private val pagePath = Regex("/books/([^/]+)/pages/\\d+$")

/** Draws a PDF's first page; the answer is an encoded picture. Throws when it can't. */
fun interface PdfPageDrawer {
    suspend fun draw(pdf: ByteArray): ByteArray

    /** Whether there is nothing but white on [picture]; false when that can't be told. */
    suspend fun isBlank(picture: ByteArray): Boolean = false
}

/**
 * Pages of PDF books, drawn on the device instead of by Komga.
 *
 * Komga takes a second or two (and a lot of its memory) to draw a PDF page, but hands over the page as it is in a
 * fraction of that, at about the same size. It does so when the request says that PDF is welcome ([acceptHeader]),
 * and only for PDF books: every other book's pages come as the pictures they are.
 *
 * A page that can't be drawn here is asked for again as a picture ([pictureOf]), and so are the book's other pages
 * from then on. When its scan is damaged only that page is, and it is told of when Komga has nothing to show either.
 */
class PdfPages(private val drawer: PdfPageDrawer) {
    private val drawnByServer = MutableStateFlow<Set<String>>(emptySet())

    /** The "Accept" header for a request to [encodedPath], or null when it isn't a page to ask for this way. */
    fun acceptHeader(encodedPath: String): String? {
        val bookId = pagePath.find(encodedPath)?.groupValues?.get(1) ?: return null
        return if (bookId in drawnByServer.value) "image/*" else "application/pdf, image/*"
    }

    /** [page] as a picture: itself, or drawn from a PDF; [askAgain] fetches the page anew when drawing fails. */
    suspend fun pictureOf(bookId: KomgaBookId, page: ByteArray, askAgain: suspend () -> ByteArray): ByteArray {
        if (!page.isPdf()) return page
        return try {
            drawer.draw(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DamagedScanException) {
            logger.warn(e) { "a PDF page of book $bookId is damaged; the server is asked to draw it" }
            // it draws a white page when it can't read the scan either
            askAgain().also { if (drawer.isBlank(it)) throw e }
        } catch (e: Exception) {
            logger.warn(e) { "can't draw a PDF page of book $bookId here; the server draws this book's pages" }
            drawnByServer.update { it + bookId.value }
            askAgain()
        }
    }
}

internal fun ByteArray.isPdf(): Boolean = size >= pdfMark.size && pdfMark.indices.all { this[it] == pdfMark[it] }

/**
 * The pixel size to draw a PDF page at. The short side is one and a half times the screen's, to stay sharp when zoomed
 * in, but never more than Komga's own drawing has; a very long or wide page is kept to [MAX_PDF_PIXELS].
 */
internal fun pdfPageSize(pageWidth: Int, pageHeight: Int, screenShortSide: Int): IntSize {
    val width = pageWidth.coerceAtLeast(1)
    val height = pageHeight.coerceAtLeast(1)
    val shortSide = (screenShortSide * 3 / 2).coerceIn(MIN_PDF_SHORT_SIDE, KOMGA_PDF_SHORT_SIDE)
    val wanted = shortSide.toDouble() / minOf(width, height)
    val most = sqrt(MAX_PDF_PIXELS.toDouble() / (width.toDouble() * height))
    val scale = minOf(wanted, most)
    return IntSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
}

private const val MIN_PDF_SHORT_SIDE = 1600
private const val KOMGA_PDF_SHORT_SIDE = 3200
private const val MAX_PDF_PIXELS = 12_000_000
