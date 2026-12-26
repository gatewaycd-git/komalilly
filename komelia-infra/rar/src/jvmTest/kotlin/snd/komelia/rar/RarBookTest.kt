// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import org.junit.Assume.assumeTrue
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Needs the native library for this computer in build/native; see build.gradle.kts. */
class RarBookTest {
    @BeforeTest
    fun onlyWithTheLibrary() = assumeTrue("no komelia_rar in build/native", runCatching { loadRarLibrary() }.isSuccess)

    @Test
    fun readsEachFileFromAnywhere() {
        for (name in READABLE) {
            val book = book(name)
            val all = RarUnpacker(BytesChannel(bytes(name))).use { unpacker ->
                buildList { while (unpacker.next()) add(unpacker.readWhole()) }
            }
            for (entry in book.entries().reversed()) {
                assertContentEquals(all[entry.index], book.read(entry.name), "$name ${entry.name}")
            }
            val together = book.readAll(book.entries().map { it.name }.toSet())
            assertEquals(book.entries().map { it.name }.toSet(), together.keys, name)
            for (entry in book.entries()) assertContentEquals(all[entry.index], together[entry.name], name)
            assertNull(book.read("not in it"))
        }
    }

    /** The pages aren't packed, so in the solid ones there is nothing to go on from. */
    @Test
    fun comicsWithStoredPagesAreRead() {
        for (name in listOf("comic_rar4.cbr", "comic_rar4_solid.cbr", "comic_rar5.cbr", "comic_rar5_solid.cbr")) {
            val book = book(name)
            for (page in listOf(2, 10, 1)) {
                assertContentEquals("image $page".toByteArray(), book.read("pages/$page.png"), name)
            }
            assertEquals(setOf("pages/1.png"), book.readAll(setOf("pages/1.png", "other.png")).keys, name)
        }
    }

    @Test
    fun aComicProtectedWithAPasswordIsReadWithIt() {
        val bytes = bytes("comic_rar5_password.cbr")
        val book = RarBook { unlockRar(BytesChannel(bytes), "lily") }
        assertContentEquals("image 2".toByteArray(), book.read("pages/2.png"))
        assertFailsWith<WrongRarPasswordException> { unlockRar(BytesChannel(bytes), "rose") }
    }

    @Test
    fun theRightPasswordIsFoundAmongThoseKnown() {
        for ((name, password) in UnlockedRarTest.LOCKED) {
            val open = bytes(name).let { bytes -> { BytesChannel(bytes) } }
            assertTrue(opensRar(password, open), name)
            assertFalse(opensRar("rose", open), name)
            val locked = assertNotNull(rarBookOrNull(listOf("rose", ""), open), name)
            assertFailsWith<UnreadableRarException>(name) { locked.entries() }
            val book = assertNotNull(rarBookOrNull(listOf("rose", password), open), name)
            for (entry in book.entries()) assertEquals(entry.size, book.read(entry.name)?.size?.toLong(), name)
        }
    }

    @Test
    fun aProtectedSolidOneIsNotPutOnDiskAsItIs() {
        val bytes = bytes("rar5_solid_encrypted.rar")
        val open = { unlockRar(BytesChannel(bytes), "password") }
        val entries = RarHeaders.read(open()).entries
        val folder = folder()
        val solid = SolidBook(folder, indexes(entries), isProtected = true)
        solid.goThrough = { goThrough(open, it) }
        assertEquals("This is from a.txt", solid.read(entries[0].index).decodeToString())
        while (solid.isUnpacking) Thread.sleep(5)
        val kept = folder.listFiles().orEmpty()
        assertEquals(entries.size, kept.size)
        assertTrue(kept.none { "This is" in it.readText(Charsets.ISO_8859_1) })
        assertEquals("This is from d.txt", solid.read(entries[3].index).decodeToString())
    }

    @Test
    fun saysWhyOneCannotBeRead() {
        assertEquals(
            "This CBR is protected with a password",
            assertFailsWith<UnreadableRarException> { book("rar5_encrypted.rar").entries() }.message,
        )
        assertEquals(
            RarTrouble.IS_A_PART,
            assertFailsWith<UnreadableRarException> { book("rar5_multiarchive.part01.rar").read("a") }.trouble,
        )
    }

    @Test
    fun aSolidOneIsGoneThroughOnlyOnce() {
        val opened = AtomicInteger()
        val (solid, entries) = solid(opened)
        val readers = entries.reversed().map { entry -> thread { solid.read(entry.index) } }
        readers.forEach { it.join() }
        entries.forEach { assertEquals(it.size, solid.read(it.index).size.toLong()) }
        assertEquals(1, opened.get())
    }

    /** As a virus scanner on Windows does it with each new file; elsewhere holding a file keeps nobody from it. */
    @Test
    fun aPageThatIsHeldForAMomentIsWaitedFor() {
        val opened = AtomicInteger()
        val folder = folder()
        val (solid, entries) = solid(opened, folder)
        val page = solid.read(entries[0].index)
        while (solid.isUnpacking) Thread.sleep(5)
        RandomAccessFile(File(folder, "${entries[0].index}"), "rw").use { file ->
            val lock = file.channel.lock()
            thread { Thread.sleep(40); lock.release() }
            assertContentEquals(page, solid.read(entries[0].index))
        }
        assertEquals(1, opened.get())
    }

    @Test
    fun whatTheSystemClearedIsMadeAgain() {
        val opened = AtomicInteger()
        val folder = folder()
        val (solid, entries) = solid(opened, folder)
        val before = solid.read(entries.last().index)
        while (solid.isUnpacking) Thread.sleep(5)
        folder.deleteRecursively()
        assertContentEquals(before, solid.read(entries.last().index))
        assertEquals(2, opened.get())
    }

    @Test
    fun itIsReadWithNoRoomToKeepIt() {
        val inTheWay = folder().resolve("file").apply { writeText("no folder can be made here") }
        val (solid, entries) = solid(AtomicInteger(), inTheWay)
        entries.forEach { assertEquals(it.size, solid.read(it.index).size.toLong()) }
    }

    @Test
    fun oneThatIsDamagedHalfwayGivesWhatCameBefore() {
        val good = bytes(SOLID)
        val entries = RarHeaders.read(BytesChannel(good)).entries
        val cut = good.copyOf((entries[2].place.first + 60).toInt())
        val solid = SolidBook(folder(), indexes(entries)).apply { goThrough = { goThrough({ BytesChannel(cut) }, it) } }
        assertEquals(entries[0].size, solid.read(entries[0].index).size.toLong())
        assertFailsWith<IOException> { solid.read(entries[3].index) }
        assertEquals(entries[1].size, solid.read(entries[1].index).size.toLong())
    }

    private fun solid(opened: AtomicInteger, folder: File = folder()): Pair<SolidBook, List<RarEntry>> {
        val bytes = bytes(SOLID)
        val entries = RarHeaders.read(BytesChannel(bytes)).entries
        val solid = SolidBook(folder, indexes(entries)).apply {
            goThrough = {
                opened.incrementAndGet()
                goThrough({ BytesChannel(bytes) }, it)
            }
        }
        return solid to entries
    }

    private fun indexes(entries: List<RarEntry>) = entries.map { it.index }.toSet()
    private fun folder(): File = Files.createTempDirectory("solid").toFile().apply { deleteOnExit() }
    private fun book(name: String) = bytes(name).let { bytes -> RarBook { BytesChannel(bytes) } }
    private fun bytes(name: String) =
        assertNotNull(javaClass.getResourceAsStream("/rar/$name"), name).use { it.readBytes() }

    private companion object {
        const val SOLID = "rar5_multiple_files_solid.rar"
        val READABLE = listOf(
            "rar.rar", "rar_unicode.rar", "lipsum_rar4_delta.rar", "rar5_stored.rar", "rar5_multiple_files.rar", SOLID,
        )
    }
}
