// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import snd.komelia.offline.mediacontainer.PdfBoxExtractor
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalArchiveReaderTest {
    private val temp: File = createTempDirectory("komalilly-archive").toFile()

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
    }

    @Test
    fun zipEntriesAreListedAndRead() {
        val cbz = temp.resolve("book.cbz")
        ZipOutputStream(cbz.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("pages/"))
            zip.closeEntry()
            for ((name, text) in listOf("pages/2.png" to "two", "pages/10.png" to "ten", "ComicInfo.xml" to "<x/>")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        val reader = LocalArchiveReader()
        val entries = reader.entries(PlatformFile(cbz))
        assertEquals(listOf("pages/2.png", "pages/10.png", "ComicInfo.xml"), entries.map { it.name })
        assertContentEquals("ten".toByteArray(), reader.read(PlatformFile(cbz), "pages/10.png"))
        assertNull(reader.read(PlatformFile(cbz), "missing.png"))
    }

    @Test
    fun pdfPagesAreCounted() {
        val pdf = temp.resolve("book.pdf")
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage()) }
            doc.save(pdf)
        }
        assertEquals(3, PdfBoxExtractor().pageCount(PlatformFile(pdf)))
    }
}
