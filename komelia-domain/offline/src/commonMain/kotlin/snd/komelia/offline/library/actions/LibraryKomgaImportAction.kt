// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.library.actions

import snd.komelia.offline.sync.model.LoggedEvent
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.library.model.OfflineLibrary
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logInfo
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komga.client.library.KomgaLibrary

/** A library with an id that already belongs to the server at [owner]. */
class OtherServersLibraryException(name: String, owner: String) :
    IllegalStateException("The library '$name' has the same id as one of $owner; left out")

class LibraryKomgaImportAction(
    private val libraryRepository: OfflineLibraryRepository,
    private val mediaServerRepository: OfflineMediaServerRepository,
    private val userRepository: OfflineUserRepository,
    private val logJournalRepository: LogJournalRepository,
    private val transactionTemplate: TransactionTemplate,
) : OfflineAction {

    suspend fun execute(library: KomgaLibrary, mediaServerId: OfflineMediaServerId) {
        try {

            transactionTemplate.execute {
                doImport(library, mediaServerId)
                logJournalRepository.logInfo(LoggedEvent.LIBRARY_UPDATED, library.name)
            }
        } catch (e: Exception) {
            logJournalRepository.logError(e, LoggedEvent.LIBRARY_NOT_UPDATED, library.name)
            throw e
        }
    }

    private suspend fun doImport(library: KomgaLibrary, mediaServerId: OfflineMediaServerId) {
        val mediaServer = mediaServerRepository.get(mediaServerId)
        // fork (several servers): the same id on another server signed in to is another library: never mix them.
        // Only that: a server's own libraries still follow it to a new address (its account moved there first)
        val existing = libraryRepository.find(library.id)
        if (existing != null && existing.mediaServerId != mediaServerId) {
            val owner = existing.mediaServerId?.let { mediaServerRepository.find(it) }
            val inUse = owner != null && owner.signedIn && userRepository.findAllByServer(owner.id).isNotEmpty()
            if (inUse) throw OtherServersLibraryException(library.name, owner.url)
        }
        val offlineLibrary = library.toOfflineLibrary(mediaServer.id)
        libraryRepository.save(offlineLibrary)

    }

    private fun KomgaLibrary.toOfflineLibrary(serverId: OfflineMediaServerId) = OfflineLibrary(
        id = this.id,
        mediaServerId = serverId,
        name = this.name,
        root = this.root,
        importComicInfoBook = this.importComicInfoBook,
        importComicInfoSeries = this.importComicInfoSeries,
        importComicInfoSeriesAppendVolume = this.importComicInfoSeriesAppendVolume,
        importComicInfoCollection = this.importComicInfoCollection,
        importComicInfoReadList = this.importComicInfoReadList,
        importEpubBook = this.importEpubBook,
        importEpubSeries = this.importEpubSeries,
        importMylarSeries = this.importMylarSeries,
        importLocalArtwork = this.importLocalArtwork,
        importBarcodeIsbn = this.importBarcodeIsbn,
        scanForceModifiedTime = this.scanForceModifiedTime,
        repairExtensions = this.repairExtensions,
        convertToCbz = this.convertToCbz,
        emptyTrashAfterScan = this.emptyTrashAfterScan,
        seriesCover = this.seriesCover,
        hashFiles = this.hashFiles,
        hashPages = this.hashPages,
        hashKoreader = this.hashKoreader,
        analyzeDimensions = this.analyzeDimensions,
        unavailable = this.unavailable,
        scanOnStartup = this.scanOnStartup,
        oneshotsDirectory = this.oneshotsDirectory,
        scanCbx = this.scanCbx,
        scanEpub = this.scanEpub,
        scanPdf = this.scanPdf,
        scanInterval = this.scanInterval,
        scanDirectoryExclusions = this.scanDirectoryExclusions
    )
}