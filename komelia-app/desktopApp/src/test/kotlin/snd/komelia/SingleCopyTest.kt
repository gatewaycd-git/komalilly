// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import java.awt.EventQueue
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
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
        val handedOver = SingleCopy.Start.HANDED_OVER
        val books = listOf("C:\\Comics\\Café ワン\\01.cbz", "/home/me/Books/Novel.epub")
        assertEquals(handedOver, later.leadOrHandOver(SingleCopy.Ask.OpenBooks(books)))
        assertEquals(SingleCopy.Ask.OpenBooks(books), asked.poll(5, TimeUnit.SECONDS))

        assertEquals(handedOver, later.leadOrHandOver(SingleCopy.Ask.ShowMainWindow))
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
        val start = SingleCopy(folder).leadOrHandOver(SingleCopy.Ask.ShowMainWindow)
        assertEquals(SingleCopy.Start.NO_ANSWER, start)
        assertTrue(System.nanoTime() - started < TimeUnit.SECONDS.toNanos(30), "it gives up in good time")
    }

    @Test
    fun aBookOpenedWhileTheAppEndsIsOpenedByTheLaterStart() {
        // found 24 Dec: "taken" was said by a copy whose last window had just closed, and the book never came
        val running = SingleCopy(folder)
        assertTrue(running.takeTheLead())
        val asked = LinkedBlockingQueue<SingleCopy.Ask>()
        running.listen { asked.put(it) }
        EventQueue.invokeAndWait { running.end() }

        val later = SingleCopy(folder)
        val start = CompletableFuture.supplyAsync {
            later.leadOrHandOver(SingleCopy.Ask.OpenBooks(listOf("/home/me/Book.cbz")))
        }
        Thread.sleep(1_200)
        assertFalse(start.isDone, "it waits for as long as the other copy is there")
        running.lock!!.release()    // the other copy's process is gone
        assertEquals(SingleCopy.Start.LEADS, start.get(10, TimeUnit.SECONDS))
        assertNull(asked.poll(1, TimeUnit.SECONDS), "the copy that ends takes nothing")
    }

    @Test
    fun aCopyThatEndsWithoutAWordIsReplaced() {
        // it ended while it was asked: the later start said it was running already, but didn't answer
        val running = SingleCopy(folder)
        assertTrue(running.takeTheLead())
        folder.resolve("running.txt").toFile().writeText("1 secret")
        val later = CompletableFuture.supplyAsync { SingleCopy(folder).leadOrHandOver(SingleCopy.Ask.ShowMainWindow) }
        Thread.sleep(700)
        running.lock!!.release()
        assertEquals(SingleCopy.Start.LEADS, later.get(10, TimeUnit.SECONDS))
    }

    @Test
    fun anAddressLeftByACopyThatEndedIsGoneOnceAnotherLeads() {
        // a later start would otherwise send the secret and its books' paths to whatever has that port now (review)
        folder.resolve("running.txt").toFile().writeText("51234 an-old-secret")
        assertTrue(SingleCopy(folder).takeTheLead())
        assertFalse(folder.resolve("running.txt").toFile().exists())
    }

    @Test
    fun aCopyWhoseWindowsHangDoesNotSayItTookTheBooks() {
        // review: "taken" was said by the listening thread even while the app's windows hung: the book never came
        val running = SingleCopy(folder)
        assertTrue(running.takeTheLead())
        val asked = LinkedBlockingQueue<SingleCopy.Ask>()
        running.listen { asked.put(it) }
        val (port, secret) = folder.resolve("running.txt").readText().split(' ', limit = 2)
        val release = CountDownLatch(1)
        EventQueue.invokeLater { release.await(20, TimeUnit.SECONDS) }    // the window thread hangs
        try {
            Socket(InetAddress.getLoopbackAddress(), port.toInt()).use { socket ->
                socket.getOutputStream().write("$secret\nopen\n/home/me/Book.cbz\n\n".toByteArray())
                socket.getOutputStream().flush()
                socket.soTimeout = 10_000
                assertNull(socket.getInputStream().bufferedReader().readLine(), "no answer from a copy that hangs")
            }
        } finally {
            release.countDown()
        }
        // what was asked meanwhile is dropped, not opened later when the copy comes back
        assertNull(asked.poll(2, TimeUnit.SECONDS))
    }
}
