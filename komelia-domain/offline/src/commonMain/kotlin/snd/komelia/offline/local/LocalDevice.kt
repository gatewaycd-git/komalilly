// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.offline.library.model.OfflineLibrary
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.library.ScanInterval
import snd.komga.client.library.SeriesCover
import snd.komga.client.user.KomgaUserId

/**
 * Local libraries (folders on this device, read in place) live in the offline database under a fixed "this device"
 * media server and user, created by offline migration V12. They are never a Komga server: they don't sync, aren't
 * offered for offline login, and their files are never moved or deleted by the app.
 */
object LocalDevice {
    val SERVER_ID = OfflineMediaServerId("local-device")
    const val SERVER_URL = "local://this-device"
    val USER_ID = KomgaUserId("local-device-user")

    fun isLocal(serverId: OfflineMediaServerId?): Boolean = serverId == SERVER_ID

    /**
     * The LIBRARY row for a new local library. Komga's scan and import options don't apply (the app's own scanner
     * reads the folder), so they are fixed: read ComicInfo.xml and series.json, scan CBZ, PDF and EPUB.
     */
    fun newLibrary(name: String, folder: String) = OfflineLibrary(
        mediaServerId = SERVER_ID,
        name = name,
        root = folder,
        importComicInfoBook = true,
        importComicInfoSeries = true,
        importComicInfoCollection = false,
        importComicInfoReadList = false,
        importComicInfoSeriesAppendVolume = false,
        importEpubBook = true,
        importEpubSeries = true,
        importMylarSeries = true,
        importLocalArtwork = false,
        importBarcodeIsbn = false,
        scanForceModifiedTime = false,
        scanInterval = ScanInterval.entries.first(), // unused: the app's scanner decides when to rescan
        scanOnStartup = false,
        scanCbx = true,
        scanPdf = true,
        scanEpub = true,
        scanDirectoryExclusions = emptyList(),
        repairExtensions = false,
        convertToCbz = false,
        emptyTrashAfterScan = false,
        seriesCover = SeriesCover.entries.first(),
        hashFiles = false,
        hashPages = false,
        hashKoreader = false,
        analyzeDimensions = false,
        oneshotsDirectory = null,
        unavailable = false,
    )
}
