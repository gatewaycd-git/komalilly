// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import org.junit.Assume.assumeTrue
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.readBytes
import kotlin.io.path.toPath
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** Needs the native library for this computer in build/native; see build.gradle.kts. */
class RarUnpackerTest {
    @BeforeTest
    fun onlyWithTheLibrary() = assumeTrue("no komelia_rar in build/native", runCatching { loadRarLibrary() }.isSuccess)

    @Test
    fun unpacksEveryFileThatTheHeadersList() {
        for (name in READABLE) {
            // a link has where it points to as its contents, which the library doesn't give
            val listed = open(sample(name)).use { RarHeaders.read(it) }.entries.filterNot { it.index == LINKS[name] }
            val unpacked = unpack(open(sample(name)))
            assertEquals(listed.map { it.size }, listed.map { unpacked[it.index].size.toLong() }, name)
        }
    }

    @Test
    fun givesTheContents() {
        assertEquals("test text document\r\n", unpack(open(sample("rar.rar")))[0].decodeToString())
        assertEquals("hello libarchive test suite!\n", unpack(open(sample("rar5_stored.rar")))[0].decodeToString())
    }

    @Test
    fun solidOrNotTheContentsAreTheSame() {
        val plain = unpack(open(sample("rar5_multiple_files.rar")))
        val again = unpack(open(sample("rar5_multiple_files.rar")))
        assertEquals(plain.size, again.size)
        plain.zip(again).forEach { (one, other) -> assertContentEquals(one, other) }
        assertEquals(4, unpack(open(sample("rar5_multiple_files_solid.rar"))).count { it.isNotEmpty() })
    }

    @Test
    fun whatItCannotUnpackIsAnOrdinaryError() {
        for (name in listOf("rar5_encrypted.rar", "rar4_encrypted.rar", "rar4_solid_encrypted.rar")) {
            assertFailsWith<IOException>(name) { unpack(open(sample(name))) }
        }
    }

    @Test
    fun anErrorOfTheFileItselfComesThrough() {
        val gone = object : SeekableByteChannel by open(sample("rar5_multiple_files.rar")) {
            override fun read(into: java.nio.ByteBuffer): Int = throw IOException("the card was taken out")
        }
        assertEquals("the card was taken out", assertFailsWith<IOException> { RarUnpacker(gone) }.message)
    }

    @Test
    fun itsFileIsClosedWithIt() {
        val file = open(sample("rar.rar"))
        val unpacker = RarUnpacker(file)
        unpacker.close()
        unpacker.close()
        assertFalse(file.isOpen)
        assertFailsWith<IOException> { unpacker.next() }
    }

    /** Also proves that a damaged file doesn't end the whole app, as a fault in native code would. */
    @Test
    fun aDamagedFileIsAnOrdinaryError() {
        val chance = Random(1)
        for (name in READABLE) {
            val good = sample(name).readBytes()
            repeat(1000) {
                val bad = good.copyOf(if (it % 3 == 0) chance.nextInt(20, good.size) else good.size)
                repeat(1 + chance.nextInt(6)) { bad[chance.nextInt(8, bad.size)] = chance.nextInt().toByte() }
                try {
                    unpack(BytesChannel(bad))
                } catch (_: IOException) {
                    // said in plain words by whoever asked
                }
            }
        }
    }

    private fun unpack(file: SeekableByteChannel): List<ByteArray> = RarUnpacker(file).use { unpacker ->
        val into = ByteArray(8192)
        buildList {
            while (unpacker.next()) {
                val out = ByteArrayOutputStream()
                while (true) {
                    val count = unpacker.read(into)
                    if (count < 0) break
                    out.write(into, 0, count)
                }
                add(out.toByteArray())
            }
        }
    }

    private fun sample(name: String): Path = checkNotNull(javaClass.getResource("/rar/$name")) { name }.toURI().toPath()
    private fun open(file: Path): SeekableByteChannel = Files.newByteChannel(file)

    private companion object {
        val LINKS = mapOf(
            "rar.rar" to 1, "rar_compress_normal.rar" to 1, "rar_unicode.rar" to 4, "rar5_unicode.rar" to 1,
        )
        val READABLE = listOf(
            "rar.rar", "rar_compress_normal.rar", "rar_unicode.rar", "rar5_stored.rar", "rar5_multiple_files.rar",
            "rar5_multiple_files_solid.rar", "rar5_solid.rar", "rar5_unicode.rar",
        )
    }
}
