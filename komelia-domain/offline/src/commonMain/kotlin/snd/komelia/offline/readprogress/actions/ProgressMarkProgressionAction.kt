// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.readprogress.actions

import io.ktor.http.decodeURLPart
import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.media.model.MediaExtensionEpub
import snd.komelia.offline.media.model.OfflineMedia
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.R2Locator
import snd.komga.client.book.R2Progression
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.math.roundToInt

class ProgressMarkProgressionAction(
    private val mediaRepository: OfflineMediaRepository,
    private val readProgressRepository: OfflineReadProgressRepository,
    private val transactionTemplate: TransactionTemplate,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
) : OfflineAction {

    suspend fun run(
        bookId: KomgaBookId,
        userId: KomgaUserId,
        newProgression: R2Progression,
        /** fork (23 Dec): Komga took it already (see OfflineReadProgress.isOnKomga). */
        isOnKomga: Boolean = false,
    ) {
        transactionTemplate.execute {
            val media = mediaRepository.get(bookId)
            val mediaProfile = checkNotNull(media.mediaProfile) { "Media has not profile" }

            val progress = when (mediaProfile) {
                MediaProfile.DIVINA,
                MediaProfile.PDF -> pageProgress(bookId, userId, media, newProgression)

                MediaProfile.EPUB -> epubProgress(bookId, userId, media, newProgression)
            }

            readProgressRepository.save(progress.copy(isOnKomga = isOnKomga))
        }

        komgaEvents.emit(KomgaEvent.ReadProgressChanged(bookId, userId))
    }

    // fork: run split into pageProgress / epubProgress / matchPosition (same rules as Komga's server), without !!

    /** A comic or PDF: the page number given. */
    private fun pageProgress(
        bookId: KomgaBookId,
        userId: KomgaUserId,
        media: OfflineMedia,
        newProgression: R2Progression,
    ): OfflineReadProgress {
        val newLocations = requireNotNull(newProgression.locator.locations)
        val page = newLocations.position
        check(page != null && page in 1..media.pageCount) {
            "Page argument ($page) must be within 1 and book page count (${media.pageCount})"
        }
        return OfflineReadProgress(
            bookId = bookId,
            userId = userId,
            page = page,
            completed = page == media.pageCount,
            readDate = newProgression.modified,
            deviceId = newProgression.device.id,
            deviceName = newProgression.device.name,
            locator = newProgression.locator,
        )
    }

    /** An EPUB: the reading point matched to the book's known positions, for a page number and total progress. */
    private fun epubProgress(
        bookId: KomgaBookId,
        userId: KomgaUserId,
        media: OfflineMedia,
        newProgression: R2Progression,
    ): OfflineReadProgress {
        // fork (20 Dec): a book only in the Komga copy has no positions (a download brings them): the reading point
        // is kept as the reader gave it, the one Komga took. It failed at every change.
        val extension = media.extension as? MediaExtensionEpub
            ?: return unmatchedEpubProgress(bookId, userId, media, newProgression)
        val matchedPosition = matchPosition(extension, newProgression.locator)

        val totalProgression = matchedPosition.locations?.totalProgression
        return OfflineReadProgress(
            bookId = bookId,
            userId = userId,
            page = totalProgression?.let { (media.pageCount * it).roundToInt() } ?: 0,
            completed = totalProgression?.let { it >= 0.99F } ?: false,
            readDate = newProgression.modified,
            deviceId = newProgression.device.id,
            deviceName = newProgression.device.name,
            locator = newProgression.locator.copy(
                // use the type we have instead of the one provided
                type = matchedPosition.type,
                // if no koboSpan is provided, use the one we matched
                koboSpan = newProgression.locator.koboSpan ?: matchedPosition.koboSpan,
                // don't trust the provided total progression, the one from Kobo can be wrong
                locations = newProgression.locator.locations?.copy(totalProgression = totalProgression),
            ),
        )
    }

    /** An EPUB with no positions known here: the reader's own point and total progress. */
    private fun unmatchedEpubProgress(
        bookId: KomgaBookId,
        userId: KomgaUserId,
        media: OfflineMedia,
        newProgression: R2Progression,
    ): OfflineReadProgress {
        val totalProgression = newProgression.locator.locations?.totalProgression
        return OfflineReadProgress(
            bookId = bookId,
            userId = userId,
            page = totalProgression?.let { (media.pageCount * it).roundToInt() } ?: 0,
            completed = totalProgression?.let { it >= 0.99F } ?: false,
            readDate = newProgression.modified,
            deviceId = newProgression.device.id,
            deviceName = newProgression.device.name,
            locator = newProgression.locator,
        )
    }

    /**
     * The chapter position [locator] points at: the only one of a fixed-layout chapter, an exact match, or else the
     * nearest one before it (which needs one after it too, as on Komga, or the progression is refused).
     */
    private fun matchPosition(extension: MediaExtensionEpub, locator: R2Locator): R2Locator {
        val href = locator.href
            .replaceAfter("#", "")
            .removeSuffix("#")
            .decodeURLPart()
        val wanted = requireNotNull(locator.locations?.progression) { "location.progression is required" }

        val matchingPositions = extension.positions.filter { it.href == href }
        if (extension.isFixedLayout && matchingPositions.size == 1) return matchingPositions.first()
        matchingPositions.firstOrNull { it.locations?.progression == wanted }?.let { return it }

        // no exact match; positions without a number or progression can't be placed
        val placed = matchingPositions.filter { it.locations?.progression != null && it.locations?.position != null }
        fun R2Locator.progression() = checkNotNull(locations?.progression)
        fun R2Locator.position() = checkNotNull(locations?.position)

        val before = placed.filter { it.progression() < wanted }.maxByOrNull { it.position() }
        val after = placed.filter { it.progression() > wanted }.minByOrNull { it.position() }
        require(before != null && after != null && before.position() <= after.position()) { "Invalid progression" }
        return before
    }
}
