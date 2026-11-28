// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.api

import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.local.LocalDevice
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.offline.action.OfflineActions
import snd.komelia.offline.library.actions.LibraryAnalyzeAction
import snd.komelia.offline.komgacopy.DownloadRemoveAction
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.actions.LibraryEmptyTrashAction
import snd.komelia.offline.library.actions.LibraryPatchAction
import snd.komelia.offline.library.actions.LibraryRefreshMetadataAction
import snd.komelia.offline.library.actions.LibraryScanAction
import snd.komelia.offline.library.model.OfflineLibrary
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryCreateRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.KomgaLibraryUpdateRequest
import snd.komga.client.user.KomgaUserId

class OfflineLibraryApi(
    private val libraryRepository: OfflineLibraryRepository,
    private val mediaServer: StateFlow<OfflineMediaServer?>,
    private val offlineUserId: StateFlow<KomgaUserId>,
    private val actions: OfflineActions,
    /**
     * fork (several servers): the account and its server read from storage when listing. [offlineUserId] and
     * [mediaServer] follow a moment later, so right after going offline as another server's account (switching to a
     * server that doesn't answer) they still named the server before, and its libraries were listed.
     */
    private val currentUserId: (suspend () -> KomgaUserId)? = null,
    private val serverOf: (suspend (KomgaUserId) -> OfflineMediaServer?)? = null,
) : KomgaLibraryApi {

    override suspend fun getLibraries(): List<KomgaLibrary> {
        val userId = currentUserId?.invoke() ?: offlineUserId.value
        val currentMediaServer = if (serverOf != null) serverOf.invoke(userId) else mediaServer.value
        val libraries =
            if (userId == OfflineUser.ROOT || (currentMediaServer == null && serverOf == null)) {
                libraryRepository.findAll().map { it.toKomgaLibrary() }
            } else if (currentMediaServer == null) {
                // fork (several servers): an account not in the device's data yet has no server here: only this
                // device's libraries, never every server's
                libraryRepository.findAllByMediaServer(LocalDevice.SERVER_ID).map { it.toKomgaLibrary() }
            } else {
                // fork: this device's local libraries are listed whoever is signed in
                (libraryRepository.findAllByMediaServer(currentMediaServer.id) +
                    libraryRepository.findAllByMediaServer(LocalDevice.SERVER_ID))
                    .distinctBy { it.id }
                    .map { it.toKomgaLibrary() }
            }

        return libraries
    }

    override suspend fun getLibrary(libraryId: KomgaLibraryId): KomgaLibrary {
        return libraryRepository.get(libraryId).toKomgaLibrary()
    }

    override suspend fun addOne(request: KomgaLibraryCreateRequest): KomgaLibrary {
        // fork: not built offline or for local libraries; an ordinary error instead of TODO(), which crashed the app
        throw UnsupportedOperationException("Not available offline or in local libraries")
//        return actions.get<LibraryAddAction>()
//            .run(request, mediaServer.value)
//            .toKomgaLibrary()
    }

    override suspend fun patchOne(
        libraryId: KomgaLibraryId,
        request: KomgaLibraryUpdateRequest
    ) {
        actions.get<LibraryPatchAction>()
            .run(libraryId, request)
    }

    override suspend fun deleteOne(libraryId: KomgaLibraryId) {
        // fork: with the Komga copy kept, deleting a library's downloads keeps it listed
        val removal = actions.get<DownloadRemoveAction>()
        if (removal.keepsListing(libraryId)) removal.removeLibrary(libraryId)
        else actions.get<LibraryDeleteAction>().execute(libraryId)
    }

    override suspend fun scan(libraryId: KomgaLibraryId, deep: Boolean) {
        actions.get<LibraryScanAction>()
            .run(libraryId)
    }

    override suspend fun analyze(libraryId: KomgaLibraryId) {
        actions.get<LibraryAnalyzeAction>()
            .run(libraryId)
    }

    override suspend fun refreshMetadata(libraryId: KomgaLibraryId) {
        actions.get<LibraryRefreshMetadataAction>()
            .run(libraryId)
    }

    override suspend fun emptyTrash(libraryId: KomgaLibraryId) {
        actions.get<LibraryEmptyTrashAction>()
            .execute(libraryId)
    }

    private fun OfflineLibrary.toKomgaLibrary() = KomgaLibrary(
        id = this.id,
        name = this.name,
        root = this.root,
        importComicInfoBook = this.importComicInfoBook,
        importComicInfoSeries = this.importComicInfoSeries,
        importComicInfoCollection = this.importComicInfoCollection,
        importComicInfoReadList = this.importComicInfoReadList,
        importComicInfoSeriesAppendVolume = this.importComicInfoSeriesAppendVolume,
        importEpubBook = this.importEpubBook,
        importEpubSeries = this.importEpubSeries,
        importMylarSeries = this.importMylarSeries,
        importLocalArtwork = this.importLocalArtwork,
        importBarcodeIsbn = this.importBarcodeIsbn,
        scanForceModifiedTime = this.scanForceModifiedTime,
        scanInterval = this.scanInterval,
        scanOnStartup = this.scanOnStartup,
        scanCbx = this.scanCbx,
        scanPdf = this.scanPdf,
        scanEpub = this.scanEpub,
        scanDirectoryExclusions = this.scanDirectoryExclusions,
        repairExtensions = this.repairExtensions,
        convertToCbz = this.convertToCbz,
        emptyTrashAfterScan = this.emptyTrashAfterScan,
        seriesCover = this.seriesCover,
        hashFiles = this.hashFiles,
        hashPages = this.hashPages,
        hashKoreader = this.hashKoreader,
        analyzeDimensions = this.analyzeDimensions,
        oneshotsDirectory = this.oneshotsDirectory,
        unavailable = this.unavailable
    )
}