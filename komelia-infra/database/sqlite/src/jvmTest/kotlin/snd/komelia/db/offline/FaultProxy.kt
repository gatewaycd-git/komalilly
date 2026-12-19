// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * fork (19 Dec): a plain TCP go-between for tests, between the app's HTTP client and a real server at [targetHost]
 * [targetPort], that can fail the way networks do. A [Fault] applies to the answer to the first request whose
 * first line contains [Fault.whenRequest] (such as a book's file), from that request on: the bytes before the
 * fault pass, then the connection is cut, or goes silent and stays open.
 */
class FaultProxy(private val targetHost: String, private val targetPort: Int) : AutoCloseable {
    sealed interface Fault {
        val whenRequest: String

        /** After [afterBytes] of the answer, the connection is closed. */
        class Cut(override val whenRequest: String, val afterBytes: Long) : Fault

        /** After [afterBytes] of the answer, nothing more is sent, and the connection stays open. */
        class Stall(override val whenRequest: String, val afterBytes: Long) : Fault
    }

    @Volatile var fault: Fault? = null

    /**
     * While true, connections are taken and closed at once, as by a server that is gone; set, it closes the open
     * ones too, as a stopped server's are (`docker stop`).
     */
    @Volatile var refuses: Boolean = false
        set(value) {
            field = value
            if (value) sockets.forEach { runCatching { it.close() } }
        }

    /**
     * While true, nothing more is answered, on new connections or open ones, which stay open: a server frozen
     * (`docker pause`) or a network that drops everything without a word. When it ends, the connections held meanwhile
     * are closed, as such a network's are found dead.
     */
    var silent: Boolean = false
        set(value) {
            field = value
            if (!value) held.forEach { runCatching { it.close() } }.also { held.clear() }
        }
    private val held = CopyOnWriteArrayList<Socket>()

    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val url: String = "http://127.0.0.1:${server.localPort}"
    private val sockets = CopyOnWriteArrayList<Socket>()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "fault-proxy").apply { isDaemon = true } }

    /** The requests' first lines, in order. */
    val requests = CopyOnWriteArrayList<String>()

    init {
        thread(isDaemon = true, name = "fault-proxy-accept") {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                if (refuses) {
                    runCatching { client.close() }
                    continue
                }
                if (silent) {
                    held += client
                    continue
                }
                sockets += client
                pool.execute { carry(client) }
            }
        }
    }

    private fun carry(client: Socket) {
        val upstream = runCatching { Socket(targetHost, targetPort) }.getOrElse {
            runCatching { client.close() }
            return
        }
        sockets += upstream
        // set by the request side when a request the fault is for goes up: the answer side counts from there
        val armed = AtomicReference<Fault?>(null)
        pool.execute { requestsUp(client.getInputStream(), upstream.getOutputStream(), armed) }
        answersDown(client, upstream.getInputStream(), client.getOutputStream(), armed)
        runCatching { client.close() }
        runCatching { upstream.close() }
    }

    private fun requestsUp(from: InputStream, to: OutputStream, armed: AtomicReference<Fault?>) {
        val buffer = ByteArray(BUFFER)
        runCatching {
            while (true) {
                val n = from.read(buffer)
                if (n < 0) break
                val text = String(buffer, 0, n, Charsets.ISO_8859_1)
                REQUEST_LINE.findAll(text).forEach { line ->
                    requests += line.value
                    val f = fault
                    if (f != null && f.whenRequest in line.value) {
                        armed.set(f)
                        fault = null
                    }
                }
                to.write(buffer, 0, n)
                to.flush()
            }
        }
        runCatching { to.close() }
    }

    private fun answersDown(
        client: Socket,
        from: InputStream,
        to: OutputStream,
        armed: AtomicReference<Fault?>,
    ) {
        val buffer = ByteArray(BUFFER)
        var counted = 0L
        runCatching {
            while (true) {
                val n = from.read(buffer)
                if (n < 0) break
                if (silent) {
                    held += client
                    while (silent && !server.isClosed) Thread.sleep(STALL_TICK)
                    // found dead afterwards
                    return
                }
                val f = armed.get()
                if (f == null) {
                    to.write(buffer, 0, n)
                    to.flush()
                    continue
                }
                val limit = when (f) {
                    is Fault.Cut -> f.afterBytes
                    is Fault.Stall -> f.afterBytes
                }
                val pass = (limit - counted).coerceIn(0, n.toLong()).toInt()
                to.write(buffer, 0, pass)
                to.flush()
                counted += pass
                if (pass < n) {
                    when (f) {
                        is Fault.Cut -> return
                        // silent, and open, until the test ends
                        is Fault.Stall -> while (!server.isClosed) Thread.sleep(STALL_TICK)
                    }
                }
            }
        }
    }

    override fun close() {
        runCatching { server.close() }
        sockets.forEach { runCatching { it.close() } }
        held.forEach { runCatching { it.close() } }
        pool.shutdownNow()
    }

    private companion object {
        const val BUFFER = 8192
        val REQUEST_LINE = Regex("^(GET|POST|PUT|PATCH|DELETE|HEAD) [^\\r\\n]*", RegexOption.MULTILINE)
        const val STALL_TICK = 100L
    }
}
