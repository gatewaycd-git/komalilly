// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/** It is one, and not damaged, but can't be read. The message is for the user. */
class UnreadableRarException(val trouble: RarTrouble) : IOException(
    when (trouble) {
        RarTrouble.NEEDS_PASSWORD -> "This CBR is protected with a password"
        RarTrouble.IS_A_PART -> "This CBR is only one part of a comic that was split into several files"
    }
)

/**
 * Null when it is something else, whatever its name says. [open] as in [RarBook]. One that is protected is read with
 * the password of it that is among [passwords]; without it, it says so as it is read.
 */
fun rarBookOrNull(passwords: List<String> = emptyList(), open: () -> SeekableByteChannel): RarBook? {
    if (RarHeaders.versionOf(startOf(8, open)) == null) return null
    val book = RarBook(open)
    if (passwords.isEmpty() || book.headers.trouble != RarTrouble.NEEDS_PASSWORD) return book
    val unlocked = ProtectedRars.unlocked(book.headers, passwords, open) ?: return book
    return RarBook(isProtected = true, unlocked)
}

/** The file's first [size] bytes, with zeros behind them where it is shorter. */
internal fun startOf(size: Int, open: () -> SeekableByteChannel): ByteArray {
    val start = ByteBuffer.allocate(size)
    open().use { file ->
        while (start.hasRemaining() && file.read(start) >= 0) Unit
    }
    return start.array()
}

/** Whether [password] opens it; also when it has none. Throws an [IOException] when the file can't be read. */
fun opensRar(password: String, open: () -> SeekableByteChannel): Boolean {
    val headers = open().use { RarHeaders.read(it) }
    return headers.trouble != RarTrouble.NEEDS_PASSWORD || ProtectedRars.piecesWith(headers, password, open) != null
}

/** A comic in a RAR file. [open] gives the file anew each time, at its beginning; what it gives is closed here. */
class RarBook internal constructor(private val isProtected: Boolean, private val open: () -> SeekableByteChannel) {
    constructor(open: () -> SeekableByteChannel) : this(isProtected = false, open)

    val headers: RarHeaders by lazy { open().use { RarHeaders.read(it) } }

    /** Its files, which can be read; an [UnreadableRarException] when they can't. */
    fun entries(): List<RarEntry> {
        headers.trouble?.let { throw UnreadableRarException(it) }
        return headers.entries
    }

    /** Null when there is no such file. For a page of a solid one: that is unpacked once, and kept for a while. */
    fun read(name: String): ByteArray? {
        val entry = entries().firstOrNull { it.name == name } ?: return null
        if (!headers.isSolid) return readAlone(entry)
        val all = headers.entries
        val about = all.joinToString("\n") { "${it.name} ${it.size} ${it.checksum} ${it.place}" }
        val indexes = all.map { it.index }.toSet()
        return SolidBooks.read(about, indexes, entry.index, isProtected) { goThrough(::openWhole, it) }
    }

    /** Several at once; those that don't exist are left out. A solid one is gone through once, with nothing kept. */
    fun readAll(names: Set<String>): Map<String, ByteArray> {
        val wanted = entries().filter { it.name in names }.distinctBy { it.name }
        if (!headers.isSolid) return wanted.associate { it.name to readAlone(it) }
        val found = mutableMapOf<String, ByteArray>()
        goThrough(::openWhole) { index, contents ->
            wanted.firstOrNull { it.index == index }?.let { found[it.name] = contents() }
            found.size < wanted.size
        }
        return found
    }

    private fun openWhole(): SeekableByteChannel {
        if (headers.corrections.isEmpty()) return open()
        val file = open()
        val pieces = buildList {
            var at = 0L
            for ((place, header) in headers.corrections) {
                add(Piece.Packed(at, place - at))
                add(Piece.Written(header))
                at = place + header.size
            }
            add(Piece.Packed(at, file.size() - at))
        }
        return UnlockedRar(file, pieces)
    }

    /** As if it were the only one in the RAR file: what comes before it needn't be read. */
    private fun readAlone(entry: RarEntry): ByteArray {
        val place = entry.place
        val end = if (headers.version == 4) END_4 else END_5
        val pieces = listOf(
            Piece.Packed(0, headers.start),
            Piece.Packed(place.first, place.last + 1 - place.first),
            Piece.Written(end),
        )
        return RarUnpacker(UnlockedRar(open(), pieces)).use { unpacker ->
            if (!unpacker.next()) throw IOException("The RAR file is damaged")
            unpacker.readWhole()
        }
    }

    private companion object {
        /** The last header of a RAR file, always the same. */
        val END_4 = byteArrayOf(0xC4.toByte(), 0x3D, 0x7B, 0x00, 0x40, 0x07, 0x00)
        val END_5 = byteArrayOf(0x1D, 0x77, 0x56, 0x51, 0x03, 0x05, 0x04, 0x00)
    }
}

/** From the first file to the last, as long as [each] says to go on. It needn't take the contents. */
internal fun goThrough(open: () -> SeekableByteChannel, each: (index: Int, contents: () -> ByteArray) -> Boolean) {
    RarUnpacker(open()).use { unpacker ->
        var index = 0
        while (unpacker.next()) {
            if (!each(index, unpacker::readWhole)) return
            index++
        }
    }
}

internal fun RarUnpacker.readWhole(): ByteArray {
    val out = ByteArrayOutputStream()
    val some = ByteArray(64 * 1024)
    while (true) {
        val count = read(some)
        if (count < 0) return out.toByteArray()
        out.write(some, 0, count)
    }
}
