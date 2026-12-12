// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import snd.komelia.offline.book.model.OfflineBook
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** Which missing book a new file is (renamed, or moved to another series), and which it only looks like. */
class MovedBooksTest {
    private fun book(name: String, size: Long, date: Long, series: String = "s", deleted: Boolean = false) =
        OfflineBook(
            id = KomgaBookId("$series/$name"),
            seriesId = KomgaSeriesId(series),
            libraryId = KomgaLibraryId("l"),
            name = name,
            number = 1,
            deleted = deleted,
            fileHash = "",
            oneshot = false,
            url = "$series/$name",
            size = "",
            sizeBytes = size,
            created = Instant.fromEpochSeconds(0),
            lastModified = Instant.fromEpochSeconds(0),
            remoteFileLastModified = Instant.fromEpochSeconds(date),
            localFileLastModified = Instant.fromEpochSeconds(date),
            remoteUnavailable = false,
            fileDownloadPath = PlatformFile(File("$series/$name")),
            fileDownloaded = true,
        )

    private fun file(name: String, size: Long, date: Long) = FoundFile("new/$name", name, size, date)

    private fun match(missing: List<OfflineBook>, vararg found: FoundFile) =
        MovedBooks.match(missing, found.toList()) { it.name }.mapValues { it.value.name }

    @Test
    fun `renamed keeps its date, copied to another drive keeps its name`() {
        val missing = listOf(book("A.cbz", 100, 5), book("B.cbz", 200, 6))
        assertEquals(
            mapOf("new/A 01.cbz" to "A.cbz", "new/B.cbz" to "B.cbz"),
            match(missing, file("A 01.cbz", 100, 5), file("B.cbz", 200, 99)),
        )
    }

    @Test
    fun `another size, another kind of file, or only the size alike is another book`() {
        val missing = listOf(book("A.cbz", 100, 5))
        assertEquals(emptyMap(), match(missing, file("A.cbz", 101, 5)))
        assertEquals(emptyMap(), match(missing, file("A.pdf", 100, 5)))
        assertEquals(emptyMap(), match(missing, file("B.cbz", 100, 6)))
        // an empty file is like any other empty file
        assertEquals(emptyMap(), match(listOf(book("A.cbz", 0, 5)), file("B.cbz", 0, 5)))
    }

    @Test
    fun `of books alike in size and date the name decides`() {
        val missing = listOf(book("A.cbz", 100, 5), book("B.cbz", 100, 5))
        assertEquals(
            mapOf("new/B.cbz" to "B.cbz", "new/C.cbz" to "A.cbz"),
            match(missing, file("C.cbz", 100, 5), file("B.cbz", 100, 5)),
        )
    }

    @Test
    fun `one book is one file, and the one gone just now comes first`() {
        val long = book("Old.cbz", 100, 5, deleted = true)
        val now = book("Now.cbz", 100, 5)
        assertEquals(mapOf("new/X.cbz" to "Now.cbz"), match(listOf(long, now), file("X.cbz", 100, 5)))
        assertEquals(1, match(listOf(now), file("X.cbz", 100, 5), file("Y.cbz", 100, 5)).size)
    }

    @Test
    fun `a new folder with most of a missing series in it is that series`() {
        val books = (1..4).map { book("$it.cbz", it * 100L, it.toLong(), series = "bone") }
        val matched = mapOf("n/1" to books[0], "n/2" to books[1], "n/3" to books[2], "o/4" to books[3])
        val folders = mapOf("n" to listOf("n/1", "n/2", "n/3", "n/new"), "o" to listOf("o/4"))
        val bone = KomgaSeriesId("bone")
        assertEquals(mapOf("n" to bone), MovedBooks.renamedSeries(folders, matched, setOf(bone)))
        // its folder is still there: books were moved out of it, that's all
        assertEquals(emptyMap(), MovedBooks.renamedSeries(folders, matched, emptySet()))
    }
}
