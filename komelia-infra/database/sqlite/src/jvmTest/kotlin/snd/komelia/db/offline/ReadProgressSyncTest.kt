// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalFirstBookApi
import snd.komelia.api.RemoteBookApi
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.OfflineLogEntry
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.user.KomgaUserId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Reading progress made offline goes up to the server at the next sign-in, unless the server has newer progress,
 * and progress that couldn't go up (server error, connection lost) goes up at a later sign-in.
 */
class ReadProgressSyncTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val offlineApi = env.offline.komgaApi.bookApi

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1, pageCount = 5)
    private val volume2 = komga.book("b2", saga, 2, pageCount = 5)
    private val b1 = KomgaBookId("b1")
    private val b2 = KomgaBookId("b2")

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private suspend fun download(book: FakeKomga.Book) {
        val result = env.offline.downloadService.downloadBook(KomgaBookId(book.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result)
    }

    /** Downloads both books and reads offline as the signed-in user, as the app does after "Go offline". */
    private suspend fun goOffline() {
        download(volume1)
        download(volume2)
        env.repositories.offlineSettingsRepository.putUserId(KomgaUserId(FakeKomga.USER_ID))
        env.isOffline.value = true
    }

    /**
     * Reads up to [page] offline. The offline API picks up the offline user a moment after the setting changes (in
     * the app it was chosen long before), so this repeats until the progress is stored under the signed-in user.
     */
    private suspend fun readOffline(bookId: KomgaBookId, page: Int) {
        val user = KomgaUserId(FakeKomga.USER_ID)
        env.eventually("progress stored for ${FakeKomga.USER_ID}") {
            offlineApi.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = page))
            env.repositories.readProgressRepository.find(bookId, user)?.page == page
        }
    }

    /** Goes back online and signs in, which starts a sync in the background. */
    private suspend fun signIn() {
        env.isOffline.value = false
        env.onlineUser.value = null
        env.onlineUser.value = env.clients.userClient().getMe()
    }

    private suspend fun signInAndSync() {
        signIn()
        env.eventually("the sync finished") {
            env.repositories.mediaServerRepository.findAll().any { it.dataSyncDate != null }
        }
    }

    private suspend fun progressErrorsLogged() =
        env.repositories.logJournalRepository.findAllByType(OfflineLogEntry.Type.ERROR, 50, 0)
            .content.count { it.message.startsWith("Read progress sync error") }

    @Test
    fun pageReachedOfflineGoesUpAtSignIn() = runBlocking {
        goOffline()
        readOffline(b1, 3)

        signInAndSync()

        env.eventually("the server has page 3") { volume1.pageRead == 3 }
        assertEquals(listOf("b1"), komga.progressUpdates.map { it.substringBefore(' ') }, "only the book read")
    }

    @Test
    fun bookFinishedOfflineIsReadOnTheServer() = runBlocking {
        goOffline()
        readOffline(b2, 5)

        signInAndSync()

        env.eventually("the server has b2 as read") { komga.progressUpdates.isNotEmpty() }
        assertEquals("b2", komga.progressUpdates.single().substringBefore(' '))
        assertEquals(true, "\"completed\":true" in komga.progressUpdates.single(), komga.progressUpdates.single())
    }

    @Test
    fun newerProgressOnTheServerIsNotOverwritten() = runBlocking {
        goOffline()
        readOffline(b1, 2)
        // meanwhile the user read further on another device
        volume1.pageRead = 4
        volume1.progressModified = "2099-01-01T00:00:00Z"

        signInAndSync()

        assertEquals(emptyList(), komga.progressUpdates.toList())
        assertEquals(4, volume1.pageRead)
    }

    @Test
    fun progressThatFailsToGoUpGoesUpAtTheNextSignIn() = runBlocking {
        goOffline()
        readOffline(b1, 3)
        komga.failWith = { path -> if (path.endsWith("/read-progress")) 503 else null }

        signInAndSync()
        env.eventually("the failed upload is in the offline log") { progressErrorsLogged() > 0 }
        assertEquals(null, volume1.pageRead)

        // the server recovers; the next sign-in sends the progress again (signing in until a sync has sent it)
        komga.failWith = { null }
        env.eventually("the server has page 3 after signing in again", timeout = 20.seconds) {
            signIn()
            delay(200)
            volume1.pageRead == 3
        }
    }

    /** The server's file of volume 1 is another one now, with [pages] pages. */
    private fun replacedOnTheServer(pages: Int) = komga.book("b1", saga, 1, pageCount = pages)

    @Test
    fun aPageTheServersNewFileDoesNotHaveDoesNotHoldUpTheSync() = runBlocking {
        goOffline()
        readOffline(b1, 4)
        readOffline(b2, 2)
        val replaced = replacedOnTheServer(pages = 3)

        signInAndSync()

        env.eventually("both books' places went up") { replaced.pageRead != null && volume2.pageRead == 2 }
        assertEquals(2, replaced.pageRead, "as far as the new file goes, short of marking it as read")
        assertEquals(0, progressErrorsLogged())
        env.eventually("the sync counts as done") {
            env.repositories.mediaServerRepository.findAll().any { it.readProgressSyncDate != null }
        }
    }

    @Test
    fun readingAnOlderLongerCopyOnlineMarksItAsReadAtItsOwnEnd() = runBlocking {
        download(volume1)
        env.repositories.offlineSettingsRepository.putUserId(KomgaUserId(FakeKomga.USER_ID))
        val replaced = replacedOnTheServer(pages = 3)
        val reader = LocalFirstBookApi(
            remote = RemoteBookApi(env.clients.bookClient(), env.repositories.bookRepository),
            local = offlineApi,
            offlineBookRepository = env.repositories.bookRepository,
            preferLocal = MutableStateFlow(true),
        )
        env.eventually("the downloaded copy is read") {
            runCatching { reader.getBookPages(b1).size }.getOrNull() == 5
        }
        reader.getOne(b1)

        for (page in 1..4) reader.markReadProgress(b1, KomgaBookReadProgressUpdateRequest(page))
        assertEquals(2, replaced.pageRead, "the new file's last page would mark it as read")

        reader.markReadProgress(b1, KomgaBookReadProgressUpdateRequest(5))
        assertTrue("\"completed\":true" in komga.progressUpdates.last(), komga.progressUpdates.last())
    }

    @Test
    fun alreadyUploadedProgressIsNotSentAgain() = runBlocking {
        goOffline()
        readOffline(b1, 3)
        signInAndSync()
        env.eventually("the server has page 3") { volume1.pageRead == 3 }

        // a second sign-in with nothing read in between
        val before = komga.requests.size
        signIn()
        env.eventually("the second sync asked the server about something") { komga.requests.size > before }
        Thread.sleep(500)
        assertEquals(1, komga.progressUpdates.size, komga.progressUpdates.toString())
    }

    @Test
    fun signingInAgainWhileASyncIsRunningSyncsAgain() = runBlocking {
        goOffline()
        readOffline(b1, 3)
        // the first sync gets stuck asking the server about b1 (a slow server)
        val slow = CountDownLatch(1)
        komga.failWith = { path ->
            if (path == "/api/v1/books/b1") slow.await(20, TimeUnit.SECONDS)
            null
        }
        val before = komga.requests.size
        signIn()
        env.eventually("the first sync is asking about b1") {
            komga.requests.drop(before).any { it.endsWith("/books/b1") }
        }

        // meanwhile the connection drops, the user reads on offline and comes back online
        env.isOffline.value = true
        env.onlineUser.value = null
        readOffline(b2, 4)
        komga.failWith = { null }
        signIn()
        slow.countDown()

        // used to be folded into the first sync (the same user again), so b2's page never went up
        env.eventually("the server has b2 at page 4") { volume2.pageRead == 4 }
    }
}
