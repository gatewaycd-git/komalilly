// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Unpacks a RAR file, from one file in it to the next: [next] goes to the first, then to the second, so that the count
 * is [RarEntry.index]. Closing it closes [file]. For one thread at a time.
 */
class RarUnpacker(private val file: SeekableByteChannel) : Closeable {
    private var handle = 0L

    init {
        try {
            loadRarLibrary()
            val version = RarHeaders.versionOf(Source(file).upTo(0, START)) ?: throw IOException("Not a RAR file")
            file.position(0)
            handle = RarNative.open(RarInput(file), old = version == 4)
        } catch (e: IOException) {
            file.close()
            throw e
        }
    }

    /** False when there are no more. */
    @Synchronized
    fun next(): Boolean = RarNative.next(opened())

    /** Some more of the file it is at; how many bytes, or -1 at its end. Throws an [IOException] when it is damaged. */
    @Synchronized
    fun read(into: ByteArray): Int = RarNative.read(opened(), into)

    @Synchronized
    override fun close() {
        if (handle == 0L) return
        RarNative.close(handle)
        handle = 0
        file.close()
    }

    private companion object {
        const val START = 8
    }

    private fun opened(): Long = handle.also { if (it == 0L) throw IOException("The RAR file is closed") }
}

/** Called from komelia_rar.c: what the library reads from. */
internal class RarInput(private val file: SeekableByteChannel) {
    fun read(into: ByteBuffer): Int {
        into.clear()
        return file.read(into)
    }

    fun seek(offset: Long, from: Int): Long {
        val start = when (from) {
            FROM_HERE -> file.position()
            FROM_END -> file.size()
            else -> 0
        }
        file.position((start + offset).coerceAtLeast(0))
        return file.position()
    }

    private companion object {
        const val FROM_HERE = 1
        const val FROM_END = 2
    }
}

internal object RarNative {
    external fun open(input: RarInput, old: Boolean): Long
    external fun next(handle: Long): Boolean
    external fun read(handle: Long, into: ByteArray): Int
    external fun close(handle: Long)
}

/** Loads komelia_rar, once; throws an [IOException] when this build has none, as for a file that can't be read. */
internal fun loadRarLibrary() {
    val failed = loaded.exceptionOrNull() ?: return
    throw IOException("RAR files can't be unpacked here", failed)
}

private val loaded: Result<Unit> by lazy { runCatching { loadNativeRarLibrary() } }

internal expect fun loadNativeRarLibrary()
