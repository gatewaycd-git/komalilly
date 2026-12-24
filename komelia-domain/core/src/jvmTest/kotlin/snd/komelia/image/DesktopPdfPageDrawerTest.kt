// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.awt.Color
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Komga's PDF pages drawn on the desktop; what can't be drawn whole fails, so that Komga draws it (PdfPagesTest). */
class DesktopPdfPageDrawerTest {
    private val drawer = DesktopPdfPageDrawer { 1080 }

    private fun page(rotated: Int = 0, draw: PDPageContentStream.(PDDocument) -> Unit): ByteArray =
        PDDocument().use { document ->
            val page = PDPage(PDRectangle(400f, 600f)).apply { rotation = rotated }
            document.addPage(page)
            PDPageContentStream(document, page).use { it.draw(document) }
            ByteArrayOutputStream().also { document.save(it) }.toByteArray()
        }

    private fun drawn(pdf: ByteArray) = ImageIO.read(ByteArrayInputStream(runBlocking { drawer.draw(pdf) }))

    private val green: PDPageContentStream.(PDDocument) -> Unit = {
        setNonStrokingColor(Color(20, 90, 60))
        addRect(0f, 0f, 400f, 300f)
        fill()
    }

    private fun assertColour(expected: Color, actual: Color) {
        val apart = listOf(expected.red - actual.red, expected.green - actual.green, expected.blue - actual.blue)
        assertTrue(apart.all { abs(it) < 12 }, "$actual instead of $expected")
    }

    @Test
    fun `a page is drawn for the screen, on white`() {
        val picture = drawn(page(draw = green))
        assertEquals(1620 to 2430, picture.width to picture.height)
        assertColour(Color.WHITE, Color(picture.getRGB(800, 300)))
        assertColour(Color(20, 90, 60), Color(picture.getRGB(800, 2000)))
    }

    @Test
    fun `a page on its side`() {
        val picture = drawn(page(rotated = 90, draw = green))
        assertEquals(2430 to 1620, picture.width to picture.height)
        assertColour(Color(20, 90, 60), Color(picture.getRGB(400, 800)))
    }

    @Test
    fun `a black-and-white scan (JBIG2) is drawn`() {
        val picture = drawn(checkNotNull(javaClass.getResource("/jbig2-scans.pdf")).readBytes())
        assertColour(Color.BLACK, Color(picture.getRGB(picture.width / 5, picture.height * 15 / 100)))
        assertColour(Color.WHITE, Color(picture.getRGB(picture.width * 6 / 10, picture.height * 15 / 100)))
    }

    private fun scan(kind: COSName) = page { document ->
        val bytes = ByteArrayInputStream(ByteArray(64))
        val picture = PDImageXObject(document, bytes, kind, 8, 8, 8, PDDeviceRGB.INSTANCE)
        drawImage(picture, 0f, 0f, 400f, 600f)
    }

    /** Scans can be JPEG 2000, which Java can't read: the page came out white, and nothing was said. */
    @Test
    fun `a picture of a kind that can't be read here isn't left out`() {
        assertFailsWith<IOException> { runBlocking { drawer.draw(scan(COSName.JPX_DECODE)) } }
    }

    @Test
    fun `a damaged scan isn't taken for a white page`() {
        assertFailsWith<DamagedScanException> { runBlocking { drawer.draw(scan(COSName.JBIG2_DECODE)) } }
    }

    @Test
    fun `a white picture is told from others`() = runBlocking {
        assertEquals(true, drawer.isBlank(drawer.draw(page { })))
        assertEquals(false, drawer.isBlank(drawer.draw(page(draw = green))))
        assertEquals(false, drawer.isBlank("no picture".encodeToByteArray()), "nothing can be said of it")
    }

    @Test
    fun `what is no PDF fails`() {
        assertFailsWith<IOException> { runBlocking { drawer.draw("%PDF-1.7 cut off".encodeToByteArray()) } }
    }
}
