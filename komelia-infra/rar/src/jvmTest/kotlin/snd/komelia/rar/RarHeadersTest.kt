// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.IOException
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.readBytes
import kotlin.io.path.toPath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** With the sample files of libarchive's own tests (src/jvmTest/resources/rar, its licence beside them). */
class RarHeadersTest {
    @Test
    fun listsFilesWithTheirPlaceInTheArchive() {
        val found = headersOf("rar.rar")

        assertEquals(4, found.version)
        assertFalse(found.isSolid || found.hidesNames || found.isPart)
        assertEquals(listOf("test.txt", "testlink", "testdir/test.txt"), found.entries.map { it.name })
        assertEquals(listOf(0, 1, 2), found.entries.map { it.index })
        assertEquals(20, found.entries.first().size)
    }

    @Test
    fun readsNamesInAnyScriptFromRar4() {
        val names = headersOf("rar_unicode.rar").entries.map { it.name }

        assertEquals("表だよ/新しいフォルダ/新規テキスト ドキュメント.txt", names[0])
        assertEquals("表だよ/漢字長いファイル名long-filename-in-漢字.txt", names[1])
        assertEquals("abcdefghijklmnopqrsテスト.txt", names.last())
    }

    @Test
    fun readsNamesInAnyScriptFromRar5() {
        val found = headersOf("rar5_unicode.rar")

        assertEquals(5, found.version)
        assertTrue("👋🌎.txt" in found.entries.map { it.name }, "${found.entries}")
    }

    @Test
    fun knowsASolidOne() {
        assertTrue(headersOf("rar5_solid.rar").isSolid)
        assertTrue(headersOf("rar5_multiple_files_solid.rar").isSolid)
        assertTrue(headersOf("rar4_solid_encrypted.rar").isSolid)
        assertFalse(headersOf("rar5_multiple_files.rar").isSolid)
        assertFalse(headersOf("rar_compress_normal.rar").isSolid)
    }

    @Test
    fun solidOrNotTheFilesAreListedTheSame() {
        val plain = headersOf("rar5_multiple_files.rar").entries
        val solid = headersOf("rar5_multiple_files_solid.rar").entries

        assertEquals(listOf("test1.bin", "test2.bin", "test3.bin", "test4.bin"), plain.map { it.name })
        assertEquals(plain.map { it.name }, solid.map { it.name })
        assertTrue(solid.all { it.size > 0 })
    }

    @Test
    fun knowsWhichFilesNeedAPassword() {
        assertTrue(headersOf("rar4_encrypted.rar").entries.any { it.isEncrypted })
        assertTrue(headersOf("rar5_encrypted.rar").entries.any { it.isEncrypted })
        assertTrue(headersOf("rar5_stored.rar").entries.none { it.isEncrypted })
    }

    @Test
    fun knowsWhenNotEvenTheNamesCanBeRead() {
        for (sample in listOf("rar4_encrypted_filenames.rar", "rar5_encrypted_filenames.rar")) {
            val found = headersOf(sample)
            assertTrue(found.hidesNames, sample)
            assertEquals(emptyList(), found.entries, sample)
        }
    }

    @Test
    fun knowsAPartOfSeveral() {
        assertTrue(headersOf("rar_multivolume_single_file.part1.rar").isPart)
        assertTrue(headersOf("rar5_multiarchive.part01.rar").isPart)
    }

    @Test
    fun saysWhyOneCannotBeUnpacked() {
        val why = listOf(
            "rar4_encrypted.rar" to RarTrouble.NEEDS_PASSWORD,
            "rar5_encrypted_filenames.rar" to RarTrouble.NEEDS_PASSWORD,
            "rar5_multiarchive.part01.rar" to RarTrouble.IS_A_PART,
            "rar_compress_normal.rar" to null,
            "rar5_multiple_files_solid.rar" to null,
        )
        for ((name, trouble) in why) assertEquals(trouble, headersOf(name).trouble, name)
        assertEquals(RarTrouble.SOLID_RAR4, headersOf("rar_compress_normal.rar").copy(isSolid = true).trouble)
    }

    /** Found in a comic scanned around 2000: libarchive says "Prefix found" to each page. */
    @Test
    fun knowsTheOldWayOfPacking() {
        val old = sample("rar_compress_normal.rar").readBytes().also { it[FIRST_FILE + 24] = 20 }
        assertEquals(RarTrouble.OLD_PACKING, headersOf(old).trouble)
        old[FIRST_FILE + 25] = 0x30 // not packed at all, only put in: that can be read
        assertFalse(headersOf(old).entries.first().isPackedTheOldWay)
    }

    @Test
    fun goesByTheContentsNotByTheName() {
        assertEquals(4, RarHeaders.versionOf(sample("rar.rar").readBytes().copyOf(8)))
        assertEquals(5, RarHeaders.versionOf(sample("rar5_stored.rar").readBytes().copyOf(8)))
        assertNull(RarHeaders.versionOf("PK\u0003\u0004abcd".encodeToByteArray()))
        assertNull(RarHeaders.versionOf(byteArrayOf(0x52, 0x61)))
        assertFailsWith<IOException> { headersOf("PK\u0003\u0004 a ZIP file".encodeToByteArray()) }
        assertFailsWith<IOException> { headersOf(ByteArray(0)) }
    }

    /** A damaged file is said to be one, or has other names; nothing else comes of it, and it always ends. */
    @Test
    fun aDamagedFileIsAnOrdinaryError() {
        val chance = Random(1)
        val samples = listOf(
            "rar.rar", "rar_unicode.rar", "rar5_multiple_files.rar", "rar5_encrypted.rar", "rar5_unicode.rar",
        )
        for (name in samples) {
            val good = sample(name).readBytes()
            for (length in 8..minOf(good.size, 400)) readOrSay(good.copyOf(length))
            repeat(3000) {
                val bad = good.copyOf()
                repeat(1 + chance.nextInt(4)) { bad[chance.nextInt(8, bad.size)] = chance.nextInt().toByte() }
                readOrSay(bad)
            }
        }
    }

    private fun readOrSay(bytes: ByteArray) {
        try {
            headersOf(bytes)
        } catch (_: IOException) {
            // said in plain words by whoever asked
        }
    }

    private fun sample(name: String): Path = checkNotNull(javaClass.getResource("/rar/$name")) { name }.toURI().toPath()

    private fun headersOf(name: String): RarHeaders = open(sample(name)).use { RarHeaders.read(it) }

    private fun headersOf(bytes: ByteArray): RarHeaders = RarHeaders.read(BytesChannel(bytes))

    private fun open(file: Path): SeekableByteChannel = Files.newByteChannel(file)

    private companion object {
        const val FIRST_FILE = 20 // after the signature (7) and the header of the archive (13)
    }
}
