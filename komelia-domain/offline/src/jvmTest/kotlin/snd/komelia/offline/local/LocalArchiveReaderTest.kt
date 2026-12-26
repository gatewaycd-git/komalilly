// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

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
    fun whatIsInTheFileCountsNotItsName() {
        val library = File(System.getProperty("java.library.path"))
        assumeTrue("no komelia_rar for this computer", library.list().orEmpty().isNotEmpty())
        val rarNamedCbz = temp.resolve("rar.cbz")
        rarNamedCbz.writeBytes(assertNotNull(javaClass.getResourceAsStream("/rar/comic_rar5.cbr")).readBytes())
        val zipNamedCbr = temp.resolve("zip.cbr")
        ZipOutputStream(zipNamedCbr.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("pages/2.png"))
            zip.write("image 2".toByteArray())
            zip.closeEntry()
        }
        val reader = LocalArchiveReader()
        for (file in listOf(rarNamedCbz, zipNamedCbr).map { PlatformFile(it) }) {
            assertTrue(ArchiveEntry("pages/2.png", 7) in reader.entries(file))
            assertContentEquals("image 2".toByteArray(), reader.read(file, "pages/2.png"))
            assertEquals(setOf("pages/2.png"), reader.readAll(file, setOf("pages/2.png", "missing.png")).keys)
        }
    }

    /** Also run on the release build's jars: what unpacks a 7z is found there only if the shrinker left it in. */
    @Test
    fun cb7AndCbtAreReadAsWell() {
        val reader = LocalArchiveReader(ArchivePasswords().also { runBlocking { it.remember("lily", keep = false) } })
        for (name in listOf("comic.cb7", "comic.cbt", "comic-password.cb7")) {
            val file = temp.resolve(name)
            file.writeBytes(assertNotNull(javaClass.getResourceAsStream("/archive/$name"), name).readBytes())
            assertTrue(ArchiveEntry("pages/10.png", 8) in reader.entries(PlatformFile(file)), name)
            assertContentEquals("image 10".toByteArray(), reader.read(PlatformFile(file), "pages/10.png"), name)
        }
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
