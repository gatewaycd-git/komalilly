// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import snd.komelia.offline.local.LocalCover
import snd.komelia.offline.local.LocalCoverMaker
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komga.client.book.KomgaMediaStatus
import java.io.ByteArrayInputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A scanned PDF in a local library, of a kind that can't be shown on a computer (Java can't read JPEG 2000). */
class LocalScannedPdfTest {
    private val env = OfflineTestEnvironment(coverMaker = COVERS)
    private val repos = env.repositories
    private val folder = createTempDirectory("komalilly-scans").toFile()

    @AfterTest
    fun cleanup() {
        env.close()
        folder.deleteRecursively()
    }

    private fun pdf(name: String, draw: PDPageContentStream.(PDDocument) -> Unit) = PDDocument().use { document ->
        val page = PDPage().also { document.addPage(it) }
        PDPageContentStream(document, page).use { it.draw(document) }
        document.save(folder.resolve("Docs").apply { mkdirs() }.resolve(name))
    }

    @Test
    fun itIsStillABookOnlyWithoutACover() = runBlocking {
        pdf("Drawn.pdf") {
            addRect(50f, 50f, 100f, 100f)
            fill()
        }
        pdf("Scan.pdf") { document ->
            val scan = ByteArrayInputStream(ByteArray(64))
            val picture = PDImageXObject(document, scan, COSName.JPX_DECODE, 8, 8, 8, PDDeviceRGB.INSTANCE)
            drawImage(picture, 0f, 0f, 600f, 780f)
        }
        val id = (env.offline.localLibraries!!.add(PlatformFile(folder), "Docs") as AddResult.Added).libraryId
        env.eventually("scanned") { repos.localLibraryRepository.find(id)?.lastScanDate != null }

        val ids = repos.bookRepository.findAllIdsByLibraryId(id)
        val books = ids.map { repos.bookRepository.get(it) }.sortedBy { it.name }
        assertEquals(listOf("Drawn", "Scan"), books.map { it.name })
        val media = books.map { repos.mediaRepository.get(it.id) }
        assertEquals(listOf(KomgaMediaStatus.READY, KomgaMediaStatus.READY), media.map { it.status })
        assertEquals(listOf(1, 1), media.map { it.pageCount })
        val hasCover = books.map { repos.thumbnailBookRepository.findSelectedByBookId(it.id) != null }
        assertEquals(listOf(true, false), hasCover)
    }

    private companion object {
        val COVERS = LocalCoverMaker { page -> LocalCover(page.copyOf(8), "image/jpeg", 1, 1) }
    }
}
