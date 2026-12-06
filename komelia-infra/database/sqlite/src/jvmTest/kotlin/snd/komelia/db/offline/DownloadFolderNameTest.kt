// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Upstream #113: a library or series name with characters folders can't have ("Comics: English") made a new folder
 * for every download on an SD card, and on Windows the download failed. Both books land in one folder now.
 */
class DownloadFolderNameTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga

    private val library = komga.library("lib1", "Comics: English")
    private val series = komga.series("ser1", library, "What? A Story")
    private val volume1 = komga.book("b1", series, 1)
    private val volume2 = komga.book("b2", series, 2)

    @AfterTest
    fun cleanup() = env.close()

    private suspend fun download(book: FakeKomga.Book) {
        val result = env.offline.downloadService.downloadBook(KomgaBookId(book.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result, result.toString())
    }

    @Test
    fun booksOfALibraryWithAColonInItsNameShareOneFolder() = runBlocking {
        download(volume1)
        download(volume2)

        val server = "127.0.0.1_${komga.url.substringAfterLast(':')}"
        val folder = "$server/Comics_ English [lib1]/What_ A Story [ser1]"
        assertEquals(
            listOf("$folder/Volume 01.cbz", "$folder/Volume 02.cbz"),
            env.downloadedFiles().filterNot { ".komalilly" in it.split('/') },
        )
    }
}
