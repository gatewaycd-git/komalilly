// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import kotlinx.io.writeString
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadTargetTest {
    private val root: File = createTempDirectory("komelia-download-test").toFile()
    private val bookFile = root.resolve("server").resolve("library").resolve("series").resolve("book.cbz")
    private val partFile = File(bookFile.path + PARTIAL_DOWNLOAD_SUFFIX)

    @AfterTest
    fun cleanup() {
        root.deleteRecursively()
    }

    private fun prepare() = runBlocking {
        prepareOutput(PlatformFile(root), "server", "library", "series", "book.cbz")
    }

    @Test
    fun freshDownloadIsWrittenToPartFileAndCommitted() = runBlocking {
        val target = prepare()
        assertFalse(target.replacesExisting)
        target.sink.writeString("new content")
        target.sink.close()

        assertTrue(partFile.exists(), "data should go to the .part file first")
        assertFalse(bookFile.exists(), "final file must not exist before commit")

        val committed = target.commit()
        assertEquals(bookFile.canonicalPath, committed.file.canonicalPath)
        assertEquals("new content", bookFile.readText())
        assertFalse(partFile.exists())
    }

    @Test
    fun discardedRedownloadKeepsExistingCopy() = runBlocking {
        bookFile.parentFile.mkdirs()
        bookFile.writeText("good copy")

        val target = prepare()
        assertTrue(target.replacesExisting)
        target.sink.writeString("partial")
        target.sink.close()
        target.discard()

        assertEquals("good copy", bookFile.readText(), "a failed download must not damage the existing copy")
        assertFalse(partFile.exists())
    }

    @Test
    fun committedRedownloadReplacesExistingCopy() = runBlocking {
        bookFile.parentFile.mkdirs()
        bookFile.writeText("old copy")

        val target = prepare()
        target.sink.writeString("updated copy")
        target.sink.close()
        target.commit()

        assertEquals("updated copy", bookFile.readText())
        assertFalse(partFile.exists())
    }

    @Test
    fun sameNamedSeriesGetSeparateFolders() = runBlocking {
        val first = prepareOutput(
            PlatformFile(root), "server", "library",
            uniqueDirectoryName("Vol", "SERIES1"), "Volume 01.cbz"
        )
        first.sink.writeString("series one")
        first.sink.close()
        val firstFile = first.commit()

        val second = prepareOutput(
            PlatformFile(root), "server", "library",
            uniqueDirectoryName("Vol", "SERIES2"), "Volume 01.cbz"
        )
        assertFalse(second.replacesExisting, "a different series must not see the other's file as its own")
        second.sink.writeString("series two")
        second.sink.close()
        val secondFile = second.commit()

        assertEquals("series one", firstFile.file.readText())
        assertEquals("series two", secondFile.file.readText())
        assertTrue(firstFile.locationKey() != secondFile.locationKey())
    }

    @Test
    fun locationKeyMatchesForTheSameFile() {
        bookFile.parentFile.mkdirs()
        bookFile.writeText("x")
        val viaRelativeSegments = File(bookFile.parentFile, "../series/book.cbz")
        assertEquals(PlatformFile(bookFile).locationKey(), PlatformFile(viaRelativeSegments).locationKey())
    }

    @Test
    fun leftoverPartFileFromInterruptedDownloadIsOverwritten() = runBlocking {
        partFile.parentFile.mkdirs()
        partFile.writeText("stale partial data from a killed process")

        val target = prepare()
        target.sink.writeString("fresh")
        target.sink.close()
        target.commit()

        assertEquals("fresh", bookFile.readText())
    }

    @Test
    fun namesLoseTheCharactersFoldersCannotHave() {
        // upstream #113: "Comics: English" made a new folder for every download on an SD card
        assertEquals("Comics_ English [lib1]", uniqueDirectoryName("Comics: English", "lib1"))
        assertEquals("What_ Why_ _A_B_ C_D [s1]", uniqueDirectoryName("What? Why* <A|B> C/D", "s1"))
        assertEquals("Vol 1_ _The End_.cbz", safeFileName("Vol 1: \"The End\".cbz"))
        assertEquals("Saga [ser1]", uniqueDirectoryName("Saga", "ser1"))
    }
}
