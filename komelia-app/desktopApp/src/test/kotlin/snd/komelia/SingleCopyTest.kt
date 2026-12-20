// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** fork (20 Dec): one copy of the app runs; later starts hand it their books, or ask for its main window. */
class SingleCopyTest {
    private val folder = createTempDirectory("komalilly-single-copy")

    @AfterTest
    fun cleanUp() {
        folder.toFile().deleteRecursively()
    }

    @Test
    fun aLaterStartHandsItsBooksToTheRunningCopy() {
        val running = SingleCopy(folder)
        assertTrue(running.takeTheLead())
        val asked = LinkedBlockingQueue<SingleCopy.Ask>()
        running.listen { asked.put(it) }

        val later = SingleCopy(folder)
        assertFalse(later.takeTheLead(), "only one copy leads")
        val books = listOf("C:\\Comics\\Café ワン\\01.cbz", "/home/me/Books/Novel.epub")
        assertTrue(later.handOver(SingleCopy.Ask.OpenBooks(books)))
        assertEquals(SingleCopy.Ask.OpenBooks(books), asked.poll(5, TimeUnit.SECONDS))

        assertTrue(later.handOver(SingleCopy.Ask.ShowMainWindow))
        assertEquals(SingleCopy.Ask.ShowMainWindow, asked.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun nothingIsTakenWithoutTheSecret() {
        val running = SingleCopy(folder)
        assertTrue(running.takeTheLead())
        val asked = LinkedBlockingQueue<SingleCopy.Ask>()
        running.listen { asked.put(it) }
        val port = folder.resolve("running.txt").readText().substringBefore(' ').toInt()

        Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
            socket.getOutputStream().write("not the secret\nopen\n/etc/passwd\n\n".toByteArray())
            socket.getOutputStream().flush()
            socket.soTimeout = 3_000
            assertNull(socket.getInputStream().bufferedReader().readLine())
        }
        assertNull(asked.poll(1, TimeUnit.SECONDS))
    }

    @Test
    fun aRunningCopyThatDoesNotAnswerIsToldApart() {
        // the lead is taken, but nobody listens (a copy that hangs): the later start gives up and says so
        val running = SingleCopy(folder)
        assertTrue(running.takeTheLead())
        folder.resolve("running.txt").toFile().writeText("1 secret")
        val started = System.nanoTime()
        assertFalse(SingleCopy(folder).handOver(SingleCopy.Ask.ShowMainWindow))
        assertTrue(System.nanoTime() - started < TimeUnit.SECONDS.toNanos(30), "it gives up in good time")
    }
}
