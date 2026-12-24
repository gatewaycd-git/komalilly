// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import snd.komelia.image.UnsupportedScanException
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.local.UnreadableArchiveException
import java.awt.Color
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempFile
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfBoxExtractorTest {
    private lateinit var pdf: File

    @BeforeTest
    fun createPdf() {
        pdf = createTempFile("komelia-test", ".pdf").toFile()
        PDDocument().use { doc ->
            // page 1: US letter portrait with a black square near the top left
            val letter = PDPage(PDRectangle.LETTER)
            doc.addPage(letter)
            PDPageContentStream(doc, letter).use { content ->
                content.setNonStrokingColor(Color.BLACK)
                content.addRect(50f, 642f, 100f, 100f)
                content.fill()
            }
            // page 2: letter rotated to landscape
            val rotated = PDPage(PDRectangle.LETTER).apply { rotation = 90 }
            doc.addPage(rotated)
            doc.save(pdf)
        }
    }

    @AfterTest
    fun deletePdf() {
        pdf.delete()
    }

    @Test
    fun aProtectedOneOpensWithItsPassword() = runBlocking {
        Loader.loadPDF(pdf).use { document ->
            document.protect(StandardProtectionPolicy("owner", "lily", AccessPermission()))
            document.save(pdf)
        }
        val passwords = ArchivePasswords()
        val extractor = PdfBoxExtractor(passwords)
        val file = PlatformFile(pdf)
        val error = assertFailsWith<UnreadableArchiveException> { extractor.pageCount(file) }
        assertEquals(LocalBookTrouble.NEEDS_PASSWORD, error.trouble)
        assertFalse(extractor.opensWith(file, "rose"))
        assertTrue(extractor.opensWith(file, "lily"))

        passwords.remember("lily", keep = true)
        passwords.remember("rose", keep = true)
        assertEquals(2, extractor.pageCount(file))
        assertTrue(extractor.renderPage(file, 1).isNotEmpty())
    }

    @Test
    fun aFileThatWasReplacedIsReadAnew() {
        val extractor = PdfBoxExtractor()
        assertEquals(2, extractor.pageCount(PlatformFile(pdf)))
        PDDocument().use { document ->
            repeat(3) { document.addPage(PDPage(PDRectangle.A5)) }
            document.save(pdf)
        }
        assertEquals(3, extractor.pageCount(PlatformFile(pdf)))
    }

    @Test
    fun rendersPortraitPageAtSharedSizeOnWhiteBackground() {
        val image = render(0)
        val (expectedWidth, expectedHeight) = pdfRenderSize(612f, 792f)
        assertClose(expectedWidth, image.width)
        assertClose(expectedHeight, image.height)

        // transparent areas must come out white, not black
        val corner = Color(image.getRGB(image.width - 5, image.height - 5))
        assertTrue(corner.red > 240 && corner.green > 240 && corner.blue > 240, "expected white, got $corner")

        // drawn content is preserved: the black square sits near the top left
        val square = Color(image.getRGB(image.width * 100 / 612, image.height * 100 / 792))
        assertTrue(square.red < 30 && square.green < 30 && square.blue < 30, "expected black, got $square")
    }

    @Test
    fun rendersRotatedPageInDisplayOrientation() {
        val image = render(1)
        assertTrue(image.width > image.height, "rotated page should be landscape: ${image.width}x${image.height}")
        val (expectedWidth, expectedHeight) = pdfRenderSize(792f, 612f)
        assertClose(expectedWidth, image.width)
        assertClose(expectedHeight, image.height)
    }

    @Test
    fun rejectsOutOfBoundsPage() {
        assertFailsWith<IllegalArgumentException> { PdfBoxExtractor().renderPage(PlatformFile(pdf), 2) }
    }

    private fun scan(kind: COSName, alsoText: Boolean) = PDDocument().use { document ->
        val page = PDPage(PDRectangle.LETTER)
        document.addPage(page)
        PDPageContentStream(document, page).use { content ->
            val bytes = ByteArrayInputStream(ByteArray(64))
            val picture = PDImageXObject(document, bytes, kind, 8, 8, 8, PDDeviceRGB.INSTANCE)
            content.drawImage(picture, 0f, 0f, 612f, 792f)
            if (alsoText) content.addRect(50f, 50f, 100f, 100f)
            if (alsoText) content.fill()
        }
        document.save(pdf)
    }

    /** Java can't read these two kinds: the page came out white, and nothing was said. */
    @Test
    fun aScanThatCanNotBeReadHereSaysSo() {
        for (kind in listOf(COSName.JPX_DECODE, COSName.JBIG2_DECODE)) {
            scan(kind, alsoText = false)
            assertFailsWith<UnsupportedScanException>(kind.name) { render(0) }
        }
    }

    @Test
    fun aPageWithMoreThanSuchAScanIsShownWithoutIt() {
        scan(COSName.JPX_DECODE, alsoText = true)
        val image = render(0)
        val square = Color(image.getRGB(image.width * 100 / 612, image.height * 692 / 792))
        assertTrue(square.red < 30 && square.green < 30 && square.blue < 30, "expected black, got $square")
    }

    @Test
    fun aPageThatIsReallyWhiteIsShown() {
        val image = render(1)
        assertEquals(Color.WHITE, Color(image.getRGB(image.width / 2, image.height / 2)))
    }

    private fun render(pageIndex: Int) =
        ImageIO.read(ByteArrayInputStream(PdfBoxExtractor().renderPage(PlatformFile(pdf), pageIndex)))

    // PDFBox rounds scaled dimensions independently, allow a pixel of difference
    private fun assertClose(expected: Int, actual: Int) =
        assertTrue(abs(expected - actual) <= 1, "expected ~$expected, got $actual")
}
