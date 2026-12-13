// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The last few protected RAR files that were opened, with the keys their password made: making those is slow on
 * purpose, and each page would need it again. Only in memory.
 */
internal object ProtectedRars {
    private const val MOST = 8
    private const val START_AND_END = 4096

    private val opened = object : LinkedHashMap<String, List<Piece>>(MOST, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<Piece>>) = size > MOST
    }

    /** How to read it as if it weren't protected; null when none of [passwords] is its own. */
    @Synchronized
    fun unlocked(
        headers: RarHeaders,
        passwords: List<String>,
        open: () -> SeekableByteChannel,
    ): (() -> SeekableByteChannel)? {
        val name = open().use(::nameOf)
        val pieces = opened[name]
            ?: passwords.firstNotNullOfOrNull { piecesWith(headers, it, open) }?.also { opened[name] = it }
            ?: return null
        return { UnlockedRar(open(), pieces) }
    }

    /** Null when [password] isn't the one. A RAR 4 file that shows its names doesn't say so: a file in it has to. */
    fun piecesWith(headers: RarHeaders, password: String, open: () -> SeekableByteChannel): List<Piece>? = try {
        open().use { unlockingPieces(it, password) }.takeIf { pieces ->
            val book = RarBook { UnlockedRar(open(), pieces) }
            book.headers.trouble != null || canBeRead(book, headers)
        }
    } catch (_: WrongRarPasswordException) {
        null
    }

    private fun canBeRead(book: RarBook, locked: RarHeaders): Boolean {
        val protected = locked.entries.filter { it.isEncrypted }.map { it.name }.toSet()
        val files = book.headers.entries.filter { it.size > 0 && (locked.hidesNames || it.name in protected) }
        // of a solid one the first: the others can only be unpacked after it
        val file = (if (book.headers.isSolid) files.firstOrNull() else files.minByOrNull { it.size }) ?: return true
        return try {
            val contents = book.readAll(setOf(file.name))[file.name]
            contents != null && (book.headers.version != 4 || file.checksum == null || file.checksum == crc32(contents))
        } catch (_: IOException) {
            false
        }
    }

    /** By what is in it: the same file can be at another place later, and another one at its place. */
    private fun nameOf(file: SeekableByteChannel): String {
        val source = Source(file)
        val end = maxOf(0, source.size - START_AND_END)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("${source.size}".encodeToByteArray())
        digest.update(source.upTo(0, START_AND_END))
        digest.update(source.upTo(end, START_AND_END))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Keeps what is decrypted unreadable on disk. The key is only in memory, so what an earlier start left is no use. */
internal object CacheSeal {
    private val random = SecureRandom()
    private val key = SecretKeySpec(ByteArray(AES_BLOCK).also(random::nextBytes), "AES")

    /** Another one at each start of the app. */
    val session: String = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    fun seal(bytes: ByteArray): ByteArray {
        val iv = ByteArray(AES_BLOCK).also(random::nextBytes)
        val out = ByteArrayOutputStream(bytes.size + AES_BLOCK)
        out.write(iv)
        out.write(cipher(Cipher.ENCRYPT_MODE, iv).doFinal(bytes))
        return out.toByteArray()
    }

    fun open(sealed: ByteArray): ByteArray {
        if (sealed.size < AES_BLOCK) throw IOException("The cached page is cut off")
        return cipher(Cipher.DECRYPT_MODE, sealed.copyOf(AES_BLOCK))
            .doFinal(sealed, AES_BLOCK, sealed.size - AES_BLOCK)
    }

    private fun cipher(mode: Int, iv: ByteArray) =
        Cipher.getInstance("AES/CTR/NoPadding").apply { init(mode, key, IvParameterSpec(iv)) }
}
