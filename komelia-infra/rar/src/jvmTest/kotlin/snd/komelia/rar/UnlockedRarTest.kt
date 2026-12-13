// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import org.junit.Assume.assumeTrue
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Needs the native library for this computer in build/native; see build.gradle.kts. */
class UnlockedRarTest {
    @BeforeTest
    fun onlyWithTheLibrary() = assumeTrue("no komelia_rar in build/native", runCatching { loadRarLibrary() }.isSuccess)

    @Test
    fun unpacksWhatThePasswordIsFor() {
        for ((name, password) in LOCKED) {
            assertEquals(RarTrouble.NEEDS_PASSWORD, RarHeaders.read(file(name)).trouble, name)
            val listed = RarHeaders.read(unlockRar(file(name), password)).entries
            assertNull(RarHeaders.read(unlockRar(file(name), password)).trouble, name)
            val unpacked = unpack(name, password)
            assertEquals(listed.map { it.size }, listed.map { unpacked[it.index].size.toLong() }, name)
        }
    }

    /** Each of these files says its own name. */
    @Test
    fun givesTheContents() {
        for (name in LOCKED.keys.filter { "solid" in it || it == "rar5_encrypted_filenames.rar" }) {
            val texts = unpack(name, LOCKED.getValue(name)).map { it.decodeToString() }
            assertEquals(listOf("a", "b", "c", "d").map { "This is from $it.txt" }, texts, name)
        }
    }

    /** a and c aren't protected, d has another password. */
    @Test
    fun whatHasAnotherPasswordDoesNotKeepTheOthersShut() {
        for (name in listOf("rar4_encrypted.rar", "rar5_encrypted.rar")) {
            val into = ByteArray(100)
            RarUnpacker(unlockRar(file(name), "password")).use { unpacker ->
                for (letter in listOf("a", "b", "c")) {
                    unpacker.next()
                    assertEquals("This is from $letter.txt", into.decodeToString(0, unpacker.read(into)), name)
                }
                assertFailsWith<IOException>(name) { while (unpacker.next()) unpacker.read(into) }
            }
        }
    }

    @Test
    fun aWrongPasswordIsToldWhereTheFileSaysSo() {
        for (name in LOCKED.keys.filter { "rar5" in it || "names" in it }) {
            assertFailsWith<WrongRarPasswordException>(name) { unlockRar(file(name), "not it") }
            assertFailsWith<WrongRarPasswordException>(name) { unlockRar(file(name), "") }
        }
    }

    @Test
    fun aWrongPasswordIsADamagedFileOtherwise() {
        assertFailsWith<IOException> { unpack("rar4_password.rar", "not it") }
    }

    @Test
    fun oneWithoutAPasswordStaysTheSame() {
        for (name in listOf("rar.rar", "rar5_multiple_files.rar", "rar5_multiple_files_solid.rar")) {
            val plain = RarUnpacker(file(name)).use(::unpack)
            val unlocked = unpack(name, "not needed")
            plain.zip(unlocked).forEach { (one, other) -> assertContentEquals(one, other, name) }
            assertEquals(plain.size, unlocked.size)
        }
    }

    @Test
    fun readsFromAnywhere() {
        val unlocked = unlockRar(file("rar5_solid_encrypted.rar"), LOCKED.getValue("rar5_solid_encrypted.rar"))
        val whole = ByteArray(unlocked.size().toInt()).also { read(unlocked, 0, it) }
        val chance = Random(1)
        repeat(500) {
            val from = chance.nextInt(whole.size)
            val part = ByteArray(chance.nextInt(whole.size - from + 1)).also { read(unlocked, from, it) }
            assertContentEquals(whole.copyOfRange(from, from + part.size), part)
        }
        unlocked.position(unlocked.size())
        assertEquals(-1, unlocked.read(ByteBuffer.allocate(1)))
    }

    @Test
    fun aDamagedFileIsAnOrdinaryError() {
        val chance = Random(2)
        for ((name, password) in LOCKED) {
            val good = bytes(name)
            repeat(100) {
                val bad = good.copyOf(if (it % 3 == 0) chance.nextInt(20, good.size) else good.size)
                repeat(1 + chance.nextInt(4)) { bad[chance.nextInt(8, bad.size)] = chance.nextInt().toByte() }
                try {
                    RarUnpacker(unlockRar(BytesChannel(bad), password)).use(::unpack)
                } catch (_: IOException) {
                    // said in plain words by whoever asked
                }
            }
        }
    }

    private fun read(from: java.nio.channels.SeekableByteChannel, at: Int, into: ByteArray) {
        from.position(at.toLong())
        val buffer = ByteBuffer.wrap(into)
        while (buffer.hasRemaining()) check(from.read(buffer) > 0)
    }

    private fun unpack(name: String, password: String) = RarUnpacker(unlockRar(file(name), password)).use(::unpack)

    private fun unpack(unpacker: RarUnpacker): List<ByteArray> {
        val into = ByteArray(8192)
        return buildList {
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

    private fun bytes(name: String) =
        assertNotNull(javaClass.getResourceAsStream("/rar/$name"), name).use { it.readBytes() }

    private fun file(name: String) = BytesChannel(bytes(name))

    internal companion object {
        /** libarchive's samples and their passwords, as its own tests tell them. */
        val LOCKED = mapOf(
            "rar4_password.rar" to "12345678",
            "rar4_password_hidden_names.rar" to "12345678",
            "rar4_solid_encrypted.rar" to "password",
            "rar4_solid_encrypted_filenames.rar" to "password",
            "rar5_encrypted_filenames.rar" to "password",
            "rar5_solid_encrypted.rar" to "password",
            "rar5_solid_encrypted_filenames.rar" to "password",
        )
    }
}
