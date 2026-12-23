// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync.actions

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.readprogress.placeForServer
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.errorLogEntry
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.infoLogEntry
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komga.client.book.KomgaBookClient
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.MediaProfile.DIVINA
import snd.komga.client.book.MediaProfile.EPUB
import snd.komga.client.book.MediaProfile.PDF
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Progression
import snd.komga.client.user.KomgaUser
import snd.komelia.offline.sync.ServerClocks
import kotlin.time.Duration
import kotlin.time.Instant

class SyncReadProgressAction(
    private val bookClient: KomgaBookClient,
    private val bookMetadataRepository: OfflineBookMetadataRepository,
    private val readProgressRepository: OfflineReadProgressRepository,
    private val mediaServerRepository: OfflineMediaServerRepository,
    private val userRepository: OfflineUserRepository,
    private val logJournalRepository: LogJournalRepository,
    private val transactionTemplate: TransactionTemplate,
    private val clocks: ServerClocks = ServerClocks.shared,
) : OfflineAction {

    /** Whether everything there was to send went up. */
    suspend fun execute(komgaUser: KomgaUser): Boolean {
        val newSyncDate = clocks.deviceNow()
        var allSent = true

        // fork: only the reading happens in a transaction. The network calls used to run inside it too, holding the
        // database for every other part of the app (downloads, offline lists) until the last request answered or
        // timed out
        val (server, readProgresses) = transactionTemplate.execute {
            val offlineUser = userRepository.find(komgaUser.id) ?: return@execute null
            val server = mediaServerRepository.findByUserId(komgaUser.id) ?: return@execute null
            // fork: since this server's own last sync. With one date for every server, syncing one of them made
            // progress made offline on another before that never be sent
            // fork (19 Dec): a last sync later than now: the device's clock was put back since (it had been ahead), and
            // what was read after that would look older than the sync and never be sent; everything is looked at then
            val changed = server.readProgressSyncDate
                ?.takeIf { it <= newSyncDate }
                ?.let { readProgressRepository.findAllModifiedAfter(it, offlineUser.id, server.id) }
                ?: readProgressRepository.findAllByServer(offlineUser.id, server.id)
            // fork (23 Dec): not what came from Komga, or was sent: when Komga has none any more, the book was marked
            // unread there, and sending it again made it read again. (The daily check takes it out here.)
            server to changed.filterNot { it.isOnKomga }
        } ?: return true

        // fork (19 Dec): the device's times as the server's clock has them, to compare with Komga's own
        val offset = clocks.offset(server.url)
        for (localProgress in readProgresses) {
            if (!syncReadProgress(localProgress, offset)) allSent = false
        }

        // fork: progress that couldn't go up (server error, connection lost) used to be skipped for good, because
        // the next sync only looks at progress changed after this date; keep the old date so it's sent next time
        // (progress that did go up is skipped then, as the server's copy is newer)
        if (allSent) mediaServerRepository.setReadProgressSyncDate(server.id, newSyncDate)
        return allSent
    }

    /** Sends one book's progress if it's newer than the server's; false when that failed. */
    private suspend fun syncReadProgress(localProgress: OfflineReadProgress, offset: Duration): Boolean {
        try {
            val remoteBook = bookClient.getOne(localProgress.bookId)
            val remoteProgress = remoteBook.readProgress

            val modified = localProgress.lastModifiedDate + offset
            if (remoteProgress == null || modified > remoteProgress.lastModified) {
                val mediaProfile = remoteBook.media.mediaProfile
                val isSent = when {
                    mediaProfile == DIVINA || mediaProfile == PDF || remoteBook.media.epubDivinaCompatible ->
                        updateDivinaProgress(remoteBook.id, localProgress, remoteBook.media.pagesCount)

                    mediaProfile == EPUB -> updateEpubProgress(remoteBook.id, localProgress, modified)
                    else -> false
                }

                if (isSent) {
                    noteSent(localProgress)
                    logJournalRepository.save(
                        infoLogEntry { "Read progress sync ${remoteBook.metadata.title}" }
                    )
                }
            } else {
                // fork (23 Dec): Komga's is as new or newer: nothing from here is left to send
                noteSent(localProgress)
            }
            return true

        } catch (e: Exception) {
            val localMetadata = bookMetadataRepository.get(localProgress.bookId)
            logJournalRepository.save(errorLogEntry(e) {
                "Read progress sync error for book ${localMetadata.title} id:${localProgress.bookId}"
            })

            currentCoroutineContext().ensureActive()
            return false
        }
    }

    /** fork (23 Dec): Komga has [progress] now, unless the book was read on here meanwhile. */
    private suspend fun noteSent(progress: OfflineReadProgress) = transactionTemplate.execute {
        val now = readProgressRepository.find(progress.bookId, progress.userId)
        if (now == progress) readProgressRepository.save(progress.copy(isOnKomga = true))
    }

    /** Whether there was anything to send. */
    private suspend fun updateDivinaProgress(
        bookId: KomgaBookId,
        progress: OfflineReadProgress,
        serverPages: Int,
    ): Boolean {
        // fork: the copy read here can be an older, longer file; Komga refused its page, and the sync never got done
        val request = placeForServer(progress.page, progress.completed, serverPages) ?: return false
        bookClient.markReadProgress(bookId, request)
        return true
    }

    /** Whether there was anything to send. */
    private suspend fun updateEpubProgress(
        bookId: KomgaBookId,
        progress: OfflineReadProgress,
        modified: Instant,
    ): Boolean {
        if (progress.completed) {
            bookClient.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(completed = true))
        } else {
            // fork (23 Dec): begun, but where isn't known: nothing Komga could be told (it was told the book was read)
            if (progress.locator == null) return false
            bookClient.updateReadiumProgression(
                bookId,
                R2Progression(
                    modified = modified,
                    device = R2Device(progress.deviceId, progress.deviceName),
                    locator = progress.locator
                )
            )
        }
        return true
    }
}