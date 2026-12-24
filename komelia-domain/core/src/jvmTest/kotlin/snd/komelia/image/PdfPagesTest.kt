// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PDF books' pages come from Komga as they are and are drawn here; what can't be drawn here Komga draws. */
class PdfPagesTest {
    private val book = KomgaBookId("B1")
    private val pdf = "%PDF-1.7 a page".encodeToByteArray()
    private val drawn = "drawn here".encodeToByteArray()
    private val picture = "a picture".encodeToByteArray()
    private val pagePath = "/api/v1/books/B1/pages/12"
    private val notAsked: suspend () -> ByteArray = { error("asked again") }

    @Test
    fun `only pages are asked for as PDF`() {
        val pages = PdfPages { drawn }
        assertEquals("application/pdf, image/*", pages.acceptHeader(pagePath))
        assertEquals("application/pdf, image/*", pages.acceptHeader("/komga$pagePath"))
        listOf(
            "/api/v1/books/B1/pages", "$pagePath/thumbnail", "/api/v1/books/B1/file", "/api/v1/books/B1/thumbnail", "/",
        ).forEach { assertNull(pages.acceptHeader(it), it) }
    }

    @Test
    fun `a PDF page is drawn and a picture is left alone`() = runBlocking {
        val pages = PdfPages { drawn }
        assertContentEquals(drawn, pages.pictureOf(book, pdf, notAsked))
        assertContentEquals(picture, pages.pictureOf(book, picture, notAsked))
        assertContentEquals(ByteArray(0), pages.pictureOf(book, ByteArray(0), notAsked))
    }

    @Test
    fun `a page that can't be drawn is asked for again as a picture, and so are the book's others`() = runBlocking {
        val pages = PdfPages { throw IOException("damaged") }
        assertContentEquals(picture, pages.pictureOf(book, pdf) { picture })
        assertEquals("image/*", pages.acceptHeader(pagePath))
        assertEquals("application/pdf, image/*", pages.acceptHeader("/api/v1/books/B2/pages/1"), "another book")
    }

    /** Komga draws with the same library: for a damaged scan it may have nothing but a white page. */
    @Test
    fun `a page with a damaged scan is Komga's, or told of`() {
        val pages = PdfPages(object : PdfPageDrawer {
            override suspend fun draw(pdf: ByteArray) = throw DamagedScanException(IOException("cut off"))
            override suspend fun isBlank(picture: ByteArray) = picture.isEmpty()
        })
        assertContentEquals(picture, runBlocking { pages.pictureOf(book, pdf) { picture } })
        assertFailsWith<DamagedScanException> { runBlocking { pages.pictureOf(book, pdf) { ByteArray(0) } } }
        assertEquals("application/pdf, image/*", pages.acceptHeader(pagePath), "the other pages are drawn here")
    }

    @Test
    fun `leaving the reader while a page is drawn isn't taken for a page that can't be`() {
        val pages = PdfPages { throw CancellationException() }
        assertFailsWith<CancellationException> { runBlocking { pages.pictureOf(book, pdf, notAsked) } }
        assertEquals("application/pdf, image/*", pages.acceptHeader(pagePath))
    }

    @Test
    fun `the size follows the screen and stays within bounds`() {
        assertEquals(IntSize(2400, 3600), pdfPageSize(400, 600, screenShortSide = 1600))
        assertEquals(IntSize(1600, 2400), pdfPageSize(400, 600, screenShortSide = 720), "a small screen")
        assertEquals(IntSize(3600, 2400), pdfPageSize(600, 400, screenShortSide = 1600), "a wide page")
        for (page in listOf(400 to 600, 100 to 14_400, 14_400 to 100, 0 to 0)) {
            val size = pdfPageSize(page.first, page.second, screenShortSide = 4000)
            assertTrue(size.width >= 1 && size.height >= 1, "$page: $size")
            assertTrue(size.width.toLong() * size.height <= 12_000_000, "$page: $size")
        }
    }
}
