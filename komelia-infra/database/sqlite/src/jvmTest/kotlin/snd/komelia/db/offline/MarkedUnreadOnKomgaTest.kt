// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.api.DeviceProgressMirror
import snd.komelia.api.LocalFirstBookApi
import snd.komelia.api.RemoteBookApi
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.sync.actions.SyncReadProgressAction
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.user.KomgaUserId
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * A book marked unread on Komga while the app is closed (23 Dec): the app sent back the progress it had copied from
 * there, a comic to its old page, an EPUB even as read. And what the database keeps of reading progress.
 */
class MarkedUnreadOnKomgaTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val sync = checkNotNull(env.offline.komgaCopySync)
    private val send = env.offline.actions.get<SyncReadProgressAction>()
    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1, pageCount = 5)
    private val b1 = KomgaBookId("b1")
    private val user = KomgaUserId(FakeKomga.USER_ID)

    /** What the reader sends its pages to while online, put together as the app does (AppModule). */
    private val reader = LocalFirstBookApi(
        remote = RemoteBookApi(env.clients.bookClient(), repos.bookRepository),
        local = env.offline.komgaApi.bookApi,
        offlineBookRepository = repos.bookRepository,
        preferLocal = MutableStateFlow(true),
        progressMirror = DeviceProgressMirror(env.offline) { user },
    )

    @AfterTest
    fun cleanup() = env.close()

    private suspend fun me() = env.clients.userClient().getMe()
    private suspend fun here() = repos.readProgressRepository.find(b1, user)
    private suspend fun download() = env.offline.downloadService.downloadBook(b1).toList()

    /** Both checks were made just before [begun], as the app does at every start. */
    private suspend fun synced() {
        sync.syncIfNeeded(me())
        send.execute(me())
        val server = repos.mediaServerRepository.findAll().first { !LocalDevice.isLocal(it.id) }
        repos.mediaServerRepository.setReadProgressSyncDate(server.id, Clock.System.now() - 10.minutes)
    }

    /** Begun on another device, which this one hears of. */
    private suspend fun begunElsewhere() {
        val now = Clock.System.now().toString()
        volume1.pageRead = 2
        volume1.progressModified = now
        volume1.progressCreated = now
        dailyCheck()
        assertEquals(2, here()?.page)
    }

    private suspend fun dailyCheck() {
        val server = repos.mediaServerRepository.findAll().first { !LocalDevice.isLocal(it.id) }
        val state = assertNotNull(repos.komgaCopyStateRepository.find(server.id))
        repos.komgaCopyStateRepository.save(state.copy(existenceCheckDate = Clock.System.now() - 2.days))
        sync.syncIfNeeded(me())
    }

    private suspend fun staysUnread() {
        volume1.pageRead = null
        send.execute(me())
        assertNull(volume1.pageRead, "nothing is sent back: ${komga.progressUpdates.toList()}")
        dailyCheck()
        assertNull(here(), "and it is unread here too")
    }

    @Test
    fun aComicStaysUnread() = runBlocking<Unit> {
        synced()
        begunElsewhere()
        staysUnread()
    }

    @Test
    fun anEpubStaysUnread() = runBlocking<Unit> {
        volume1.isEpub = true
        synced()
        begunElsewhere()
        staysUnread()
    }

    @Test
    fun aDownloadedComicStaysUnread() = runBlocking<Unit> {
        volume1.pageRead = 2
        synced()
        download()
        assertEquals(2, here()?.page)
        staysUnread()
    }

    /**
     * Read here while online, then the app is closed: Komga got every page as it was read. (The tests above passed
     * while this one, the usual way to read, sent the page back: an emulator showed it.)
     */
    @Test
    fun aDownloadedComicReadHereOnlineStaysUnread() = runBlocking<Unit> {
        synced()
        download()
        reader.markReadProgress(b1, KomgaBookReadProgressUpdateRequest(page = 3))
        assertEquals(3, volume1.pageRead)
        assertEquals(3, here()?.page)
        staysUnread()
    }

    @Test
    fun aDownloadedComicFinishedHereOnlineStaysUnread() = runBlocking<Unit> {
        synced()
        download()
        reader.markReadProgress(b1, KomgaBookReadProgressUpdateRequest(completed = true))
        assertEquals(true, here()?.completed)
        staysUnread()
    }

    /** Only in the Komga copy, not downloaded. */
    @Test
    fun aComicReadHereOnlineStaysUnread() = runBlocking<Unit> {
        synced()
        reader.markReadProgress(b1, KomgaBookReadProgressUpdateRequest(page = 3))
        assertEquals(3, here()?.page)
        staysUnread()
    }

    /** Komga had read further on meanwhile: that is Komga's, whatever was still to be sent from here. */
    @Test
    fun olderProgressFromHereIsNotSentOnceKomgaHasNewer() = runBlocking<Unit> {
        synced()
        download()
        val before = Clock.System.now() - 5.minutes
        repos.readProgressRepository.save(OfflineReadProgress(b1, user, 2, false, lastModifiedDate = before))
        volume1.pageRead = 4
        volume1.progressModified = Clock.System.now().toString()
        send.execute(me())
        assertEquals(4, volume1.pageRead)
        staysUnread()
    }

    /** Progress from before the app kept whether Komga has it: the same page on both sides is Komga's too. */
    @Test
    fun progressFromBeforeTheUpdateIsTakenForKomgasOnceSeenThere() = runBlocking<Unit> {
        synced()
        download()
        volume1.pageRead = 3
        volume1.progressModified = (Clock.System.now() - 5.minutes).toString()
        repos.readProgressRepository.save(OfflineReadProgress(b1, user, page = 3, completed = false))
        dailyCheck()
        staysUnread()
    }

    /** What this device sent is Komga's from then on. */
    @Test
    fun progressSentFromHereAndThenMarkedUnreadStaysUnread() = runBlocking<Unit> {
        synced()
        repos.readProgressRepository.save(OfflineReadProgress(b1, user, page = 3, completed = false))
        send.execute(me())
        assertEquals(3, volume1.pageRead)
        assertEquals(true, here()?.isOnKomga)
        staysUnread()
    }

    /** Read here since: that is newer than whatever was done on Komga, and still goes up. */
    @Test
    fun readOnHereItIsSentAllTheSame() = runBlocking<Unit> {
        synced()
        begunElsewhere()
        volume1.pageRead = null
        repos.readProgressRepository.save(OfflineReadProgress(b1, user, page = 4, completed = false))
        send.execute(me())
        assertEquals(4, volume1.pageRead)
    }

    /** From before the app kept where progress came from: an EPUB begun, but not known where, isn't sent as read. */
    @Test
    fun anEpubBegunWithNoPositionIsNeverSentAsRead() = runBlocking<Unit> {
        volume1.isEpub = true
        synced()
        repos.readProgressRepository.save(OfflineReadProgress(b1, user, page = 2, completed = false))
        assertEquals(true, send.execute(me()), "nothing is left to send")
        assertNull(volume1.pageRead)
        assertEquals(2, here()?.page)
    }

    @Test
    fun progressKeepsWhenItWasLastChanged() = runBlocking<Unit> {
        download()
        val begun = Instant.parse("2026-11-01T10:00:00Z")
        val changed = Instant.parse("2026-12-20T20:30:00Z")
        val progress = OfflineReadProgress(
            b1, user, 3, false, readDate = changed, createdDate = begun, lastModifiedDate = changed, isOnKomga = true,
        )
        repos.readProgressRepository.save(progress)
        assertEquals(progress, here())
        repos.readProgressRepository.saveAll(listOf(progress.copy(page = 4)))
        assertEquals(progress.copy(page = 4), here())
    }

    /** Saving one user's progress took the other users' numbers of read books in that series away. */
    @Test
    fun eachUsersNumbersOfASeriesAreTheirOwn() = runBlocking<Unit> {
        download()
        val other = KomgaUserId("other")
        val mine = checkNotNull(repos.userRepository.find(user))
        repos.userRepository.save(mine.copy(id = other, email = "other@example.com"))
        repos.readProgressRepository.save(OfflineReadProgress(b1, other, 5, completed = true))
        repos.readProgressRepository.save(OfflineReadProgress(b1, user, 3, completed = false))
        assertEquals(mapOf("other" to (1 to 0), user.value to (0 to 1)), seriesNumbers())
        repos.readProgressRepository.delete(b1, user)
        assertEquals(mapOf("other" to (1 to 0)), seriesNumbers())
    }

    /** For each user: how many of the series' books are read, and how many are begun. */
    private fun seriesNumbers(): Map<String, Pair<Int, Int>> =
        DriverManager.getConnection("jdbc:sqlite:${env.folder.resolve("db/offline.sqlite").path}").use { connection ->
            connection.createStatement().use { statement ->
                val sql = "SELECT user_id, read_count, in_progress_count FROM READ_PROGRESS_SERIES"
                statement.executeQuery(sql).use { rows ->
                    buildMap { while (rows.next()) put(rows.getString(1), rows.getInt(2) to rows.getInt(3)) }
                }
            }
        }
}
