// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.local.LocalLibraries.AddResult
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** CB7 and CBT books in a local library. The samples were made with Python's py7zr and tarfile. */
class SevenZipAndTarBooksTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val local = env.offline.localLibraries!!
    private val comics: File = createTempDirectory("komalilly-sevens").toFile()

    @AfterTest
    fun cleanup() {
        env.close()
        comics.deleteRecursively()
    }

    private fun added(vararg samples: String): List<OfflineBook> = runBlocking {
        comics.resolve("Bone").mkdirs()
        for (name in samples) {
            val sample = assertNotNull(javaClass.getResourceAsStream("/archive/$name"), name)
            comics.resolve("Bone/$name").writeBytes(sample.use { it.readBytes() })
        }
        assertIs<AddResult.Added>(local.add(PlatformFile(comics), "Comics"))
        env.eventually("the books are found") {
            repos.bookRepository.findAllDownloaded().size == samples.size && local.scans.value.isEmpty()
        }
        repos.bookRepository.findAllDownloaded()
    }

    @Test
    fun theyAreReadLikeCbz() {
        for (book in added("comic.cb7", "comic.cbt")) runBlocking {
            val media = repos.mediaRepository.get(book.id)
            assertEquals(listOf("pages/1.png", "pages/2.png", "pages/10.png"), media.pages.map { it.fileName })
            assertEquals("In a CB7", repos.bookMetadataRepository.get(book.id).title)
            assertContentEquals("image 10".toByteArray(), env.offline.komgaApi.bookApi.getPage(book.id, 3))
        }
    }

    @Test
    fun aCb7ThatNeedsMoreMemoryThanThereIsSaysSo() {
        val book = added("big-dictionary.cb7").single()
        val media = runBlocking { repos.mediaRepository.get(book.id) }
        assertEquals(LocalBookTrouble.NEEDS_MEMORY, media.comment)
    }
}
