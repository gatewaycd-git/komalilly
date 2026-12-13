// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.zip

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipShort
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The two ways a file in a ZIP is protected with a password. */
internal interface ZipLock {
    /** Whether only the file's checksum proves the password right. */
    val needsChecksum: Boolean

    /** The file as it is packed, or null when [password] isn't the one. */
    fun open(packed: ByteArray, password: ByteArray): ByteArray?
}

internal fun crc32(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

/** The first one, from PKZIP 2. Weak, and still what most programs make. */
internal object OldZipLock : ZipLock {
    private const val HEADER = 12
    private const val FACTOR = 134775813
    private val table = IntArray(256) { index ->
        var value = index
        repeat(8) { value = if (value and 1 != 0) value ushr 1 xor 0xEDB88320.toInt() else value ushr 1 }
        value
    }

    override val needsChecksum = true

    override fun open(packed: ByteArray, password: ByteArray): ByteArray? {
        if (packed.size < HEADER) return null
        var first = 0x12345678
        var second = 0x23456789
        var third = 0x34567890
        fun next(byte: Int) {
            first = first ushr 8 xor table[(first xor byte) and 0xFF]
            second = (second + (first and 0xFF)) * FACTOR + 1
            third = third ushr 8 xor table[(third xor (second ushr 24)) and 0xFF]
        }
        for (byte in password) next(byte.toInt() and 0xFF)
        val out = ByteArray(packed.size)
        for (index in packed.indices) {
            val mix = (third or 2) and 0xFFFF
            val plain = (packed[index].toInt() and 0xFF) xor (mix * (mix xor 1) ushr 8 and 0xFF)
            out[index] = plain.toByte()
            next(plain)
        }
        return out.copyOfRange(HEADER, out.size)
    }
}

/** WinZip's, with AES. [method]: how the file is packed under it. */
internal class AesZipLock(private val keySize: Int, val method: Int) : ZipLock {
    /** It has a seal of its own, which is checked; the file's checksum can be left out. */
    override val needsChecksum = false

    override fun open(packed: ByteArray, password: ByteArray): ByteArray? {
        val saltSize = keySize / 2
        val start = saltSize + CHECK
        if (packed.size < start + SEAL) return null
        val keys = stretch(password, packed.copyOf(saltSize), 2 * keySize + CHECK)
        val check = keys.copyOfRange(2 * keySize, keys.size)
        if (!check.contentEquals(packed.copyOfRange(saltSize, start))) return null

        val end = packed.size - SEAL
        val mac = Mac.getInstance(HMAC).apply { init(SecretKeySpec(keys, keySize, keySize, HMAC)) }
        mac.update(packed, start, end - start)
        if (!mac.doFinal().copyOf(SEAL).contentEquals(packed.copyOfRange(end, packed.size))) return null
        return decrypt(packed.copyOfRange(start, end), SecretKeySpec(keys, 0, keySize, "AES"))
    }

    /** AES in counter mode, but its counter runs the other way round than Java's: so the counters are made here. */
    private fun decrypt(bytes: ByteArray, key: SecretKeySpec): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val counters = ByteArray(BLOCK * BLOCKS_AT_ONCE)
        val stream = ByteArray(counters.size)
        var block = 1L
        for (from in bytes.indices step counters.size) {
            for (at in counters.indices step BLOCK) {
                for (byte in 0 until Long.SIZE_BYTES) counters[at + byte] = (block ushr (8 * byte)).toByte()
                block++
            }
            cipher.doFinal(counters, 0, counters.size, stream)
            for (index in from until minOf(from + counters.size, bytes.size)) {
                bytes[index] = (bytes[index].toInt() xor stream[index - from].toInt()).toByte()
            }
        }
        return bytes
    }

    /** PBKDF2 with SHA-1. Java's own takes the password as text only, and not every Android reads that as UTF-8. */
    private fun stretch(password: ByteArray, salt: ByteArray, size: Int): ByteArray {
        val mac = Mac.getInstance(HMAC)
        mac.init(SecretKeySpec(if (password.isEmpty()) ByteArray(1) else password, HMAC))
        val out = ByteArray(size)
        var filled = 0
        var number = 1
        while (filled < size) {
            mac.update(salt)
            var round = mac.doFinal(byteArrayOf(0, 0, 0, number++.toByte()))
            val sum = round.copyOf()
            repeat(ROUNDS - 1) {
                round = mac.doFinal(round)
                for (index in sum.indices) sum[index] = (sum[index].toInt() xor round[index].toInt()).toByte()
            }
            val count = minOf(sum.size, size - filled)
            sum.copyInto(out, filled, 0, count)
            filled += count
        }
        return out
    }

    companion object {
        /** What the ZIP says in place of the real one. */
        const val METHOD = 99
        private const val HMAC = "HmacSHA1"
        private const val CHECK = 2
        private const val SEAL = 10
        private const val ROUNDS = 1000
        private const val BLOCK = 16
        private const val BLOCKS_AT_ONCE = 512
        private val FIELD = ZipShort(0x9901)
        private const val FIELD_SIZE = 7

        /** Null when the ZIP doesn't say how it is done. */
        fun of(entry: ZipArchiveEntry): AesZipLock? {
            val field = entry.getExtraField(FIELD)?.centralDirectoryData ?: return null
            if (field.size < FIELD_SIZE) return null
            val keySize = when (field[4].toInt()) {
                1 -> 16
                2 -> 24
                3 -> 32
                else -> return null
            }
            return AesZipLock(keySize, (field[5].toInt() and 0xFF) or (field[6].toInt() and 0xFF shl 8))
        }
    }
}
