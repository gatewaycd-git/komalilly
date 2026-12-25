// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.github.oshai.kotlinlogging.KotlinLogging
import java.awt.EventQueue
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.io.path.readText
import kotlin.io.path.writeText

private val logger = KotlinLogging.logger { }

/**
 * fork (20 Dec): one copy of the app at a time on a computer, as two on the same databases would get in each other's
 * way (integration-test review item 5). The copy that runs holds a lock for as long as it does; a later start (a book
 * double-clicked in the file manager, or the app's icon) hands what it was started for to that copy, and ends.
 * The hand-over goes through a port on this computer only, with a secret the running copy wrote to a file of the
 * user's own.
 */
internal class SingleCopy(folder: Path) {
    private val lockFile = folder.resolve("running.lock")
    private val addressFile = folder.resolve("running.txt")
    internal var lock: FileLock? = null
        private set

    /** See [end]. */
    @Volatile
    private var isEnding = false

    /** What a later start asks of the running copy. */
    sealed interface Ask {
        data object ShowMainWindow : Ask
        data class OpenBooks(val paths: List<String>) : Ask
    }

    /** What became of a start. */
    enum class Start { LEADS, HANDED_OVER, NO_ANSWER }

    /**
     * fork (24 Dec): this copy runs the app ([Start.LEADS]), or the one that runs already took [ask]. That copy may
     * still be starting, or be on its way out: it is asked for a while, and once it is gone this one takes its place.
     * A book opened just as the last window closed was lost before.
     */
    fun leadOrHandOver(ask: Ask): Start {
        if (takeTheLead()) return Start.LEADS
        repeat(HAND_OVER_TRIES) { attempt ->
            if (handOver(ask, attempt)) return Start.HANDED_OVER
            Thread.sleep(HAND_OVER_PAUSE_MS)
            if (leadsNow()) return Start.LEADS
        }
        return Start.NO_ANSWER
    }

    private fun leadsNow(): Boolean = try {
        takeTheLead()
    } catch (e: IOException) {
        logger.warn(e) { "Couldn't tell whether the other copy has ended" }
        false
    }

    /**
     * fork (24 Dec): the app ends, as its last window is closed: what later starts ask isn't taken any more, so that
     * they wait and run the app themselves. Said on the window thread, where what they ask is taken.
     */
    fun end() {
        isEnding = true
    }

    /** True when this is the copy that runs; false when another one already does. */
    fun takeTheLead(): Boolean {
        Files.createDirectories(lockFile.parent)
        val channel = FileChannel.open(lockFile, CREATE, WRITE)
        val taken = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (taken == null) {
            channel.close()
            return false
        }
        lock = taken
        // fork (20 Dec, review): an address left by a copy that ended is no address: a later start would send the
        // secret
        // and its books' paths to whatever has that port now. Written anew once this copy listens; gone when it ends
        Files.deleteIfExists(addressFile)
        return true
    }

    /** Hands [ask] to the copy that runs. False when it doesn't take it, or doesn't answer. */
    private fun handOver(ask: Ask, attempt: Int): Boolean {
        try {
            val (port, secret) = addressFile.readText().trim().split(' ', limit = 2)
            Socket().use { socket ->
                socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port.toInt()), TIMEOUT_MS)
                socket.soTimeout = TIMEOUT_MS
                val words = when (ask) {
                    Ask.ShowMainWindow -> listOf(secret, SHOW)
                    is Ask.OpenBooks -> listOf(secret, OPEN) + ask.paths
                }
                socket.getOutputStream().write((words.joinToString("\n") + "\n\n").toByteArray(Charsets.UTF_8))
                socket.getOutputStream().flush()
                return socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine() == TAKEN
            }
        } catch (e: IOException) {
            logger.info { "The running copy didn't answer yet (${attempt + 1}): ${e.message}" }
        } catch (e: RuntimeException) {
            // a half-written or old address file: it is written again once that copy listens
            logger.info { "No address of the running copy yet (${attempt + 1}): ${e.message}" }
        }
        return false
    }

    /** Only for the copy that runs: takes what later starts ask, for as long as the app runs. */
    fun listen(onAsk: (Ask) -> Unit) {
        val server = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
        val secret = ByteArray(SECRET_BYTES).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        writeOwnFile(addressFile, "${server.localPort} $secret")
        val forgetAddress = thread(start = false) { runCatching { Files.deleteIfExists(addressFile) } }
        Runtime.getRuntime().addShutdownHook(forgetAddress)
        thread(name = "Hand-over from later starts", isDaemon = true) {
            while (true) {
                try {
                    server.accept().use { socket -> answer(socket, secret, onAsk) }
                } catch (e: IOException) {
                    logger.warn(e) { "A later start's hand-over failed" }
                } catch (e: RuntimeException) {
                    logger.warn(e) { "A later start's hand-over failed" }
                }
            }
        }
    }

    private fun answer(socket: Socket, secret: String, onAsk: (Ask) -> Unit) {
        socket.soTimeout = TIMEOUT_MS
        val lines = socket.getInputStream().bufferedReader(Charsets.UTF_8).lineSequence()
            .takeWhile { it.isNotEmpty() }.take(MOST_LINES).toList()
        // anything else on this computer that finds the port gets nothing without the secret
        if (lines.firstOrNull() != secret) return
        val ask = when (lines.getOrNull(1)) {
            SHOW -> Ask.ShowMainWindow
            OPEN -> Ask.OpenBooks(lines.drop(2))
            else -> return
        }
        // fork (20 Dec, review): "taken" only once the app's window thread took it. A copy whose windows hang gets no
        // answer, so the later start says that it doesn't answer, instead of ending as if the book were open; what it
        // asked is dropped then, not opened (once per try) when the copy comes back
        val done = CountDownLatch(1)
        val tooLate = AtomicBoolean(false)
        val isTaken = AtomicBoolean(false)
        EventQueue.invokeLater {
            if (!tooLate.get()) {
                // fork (24 Dec): a copy on its way out takes nothing: it would end with the book unopened
                if (!isEnding) {
                    onAsk(ask)
                    isTaken.set(true)
                }
                done.countDown()
            }
        }
        if (!done.await(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)) {
            tooLate.set(true)
            logger.warn { "A later start's request wasn't taken: the app's windows don't answer" }
            return
        }
        if (!isTaken.get()) return
        socket.getOutputStream().write("$TAKEN\n".toByteArray(Charsets.UTF_8))
        socket.getOutputStream().flush()
    }

    /** Readable by the user only, where the system allows saying so. */
    private fun writeOwnFile(file: Path, text: String) {
        Files.deleteIfExists(file)
        try {
            Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } catch (_: UnsupportedOperationException) {
            // Windows: a file in the user's own AppData is the user's already
            Files.createFile(file)
        }
        file.writeText(text)
    }

    private companion object {
        const val SHOW = "show"
        const val OPEN = "open"
        const val TAKEN = "taken"
        const val TIMEOUT_MS = 3_000
        const val HAND_OVER_TRIES = 20
        const val HAND_OVER_PAUSE_MS = 500L
        const val BACKLOG = 8
        const val SECRET_BYTES = 24
        const val MOST_LINES = 200
    }
}
