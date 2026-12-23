// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import snd.komelia.offline.sync.DownloadNotDeletedException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Deleting a downloaded book's file, and saying so when it is still there. */
class BookDeleteFilesActionTest {
    private val root = Files.createTempDirectory("delete").toFile()
    private val downloads = root.resolve("downloads")
    private val series = downloads.resolve("server/library/series").apply { mkdirs() }
    private val delete = BookDeleteFilesAction(flowOf(PlatformFile(downloads)))

    @AfterTest
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun `the file goes, and the folders it leaves empty`() = runTest {
        val book = series.resolve("Book.cbz").apply { writeText("x") }
        delete.execute(PlatformFile(book))
        assertEquals(emptyList(), downloads.list()!!.toList())
    }

    @Test
    fun `one that stays is told of, and what is around it isn't touched`() = runTest {
        // a folder with something in it can't be deleted this way, on any system
        val book = series.resolve("Book.cbz").apply { mkdirs() }
        book.resolve("in use").writeText("x")
        val details = series.resolve(".komalilly/Book.cbz.json").apply { parentFile.mkdirs(); writeText("{}") }

        val said = assertFailsWith<DownloadNotDeletedException> { delete.execute(PlatformFile(book)) }

        assertEquals(listOf("Book.cbz"), said.names)
        assertFalse(said.isOutOfReach)
        assertTrue(book.exists() && details.exists())
    }

    @Test
    fun `one deleted by hand before is fine`() = runTest {
        delete.execute(PlatformFile(series.resolve("Gone.cbz")))
        assertTrue(downloads.exists())
    }

    @Test
    fun `with the download folder out of reach it isn't taken for deleted`() = runTest {
        val book = series.resolve("Book.cbz")
        downloads.deleteRecursively()
        val said = assertFailsWith<DownloadNotDeletedException> { delete.execute(PlatformFile(book)) }
        assertTrue(said.isOutOfReach)
        assertTrue("can't be reached" in said.message!!)
    }
}
