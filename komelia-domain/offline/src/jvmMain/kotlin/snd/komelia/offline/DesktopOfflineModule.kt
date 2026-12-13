// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.mediacontainer.DivinaArchiveExtractor
import snd.komelia.offline.server.ConnectionTimings
import snd.komelia.offline.server.ServerSignIn
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.mediacontainer.DivinaExtractor
import snd.komelia.offline.mediacontainer.EpubExtractor
import snd.komelia.offline.mediacontainer.PdfBoxExtractor
import snd.komelia.offline.mediacontainer.PdfExtractor
import snd.komelia.offline.mediacontainer.divina.EpubZipExtractor
import snd.komelia.offline.mediacontainer.divina.ZipExtractor
import snd.komelia.offline.sync.BookDownloadService
import snd.komelia.offline.sync.DesktopDownloadManager
import snd.komelia.offline.sync.PlatformDownloadManager
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komga.client.KomgaClientFactory

class DesktopOfflineModule(
    repositories: OfflineRepositories,
    signIn: StateFlow<ServerSignIn?>,
    onlineServerUrl: StateFlow<String>,
    isOffline: StateFlow<Boolean>,
    komgaClientFactory: KomgaClientFactory,
    clientsOf: (serverUrl: String) -> KomgaClientFactory,
    connectionTimings: ConnectionTimings = ConnectionTimings(),
) : OfflineModule(
    repositories = repositories,
    signIn = signIn,
    onlineServerUrl = onlineServerUrl,
    isOffline = isOffline,
    komgaClientFactory = komgaClientFactory,
    clientsOf = clientsOf,
    connectionTimings = connectionTimings,
) {
    private val zipExtractor = ZipExtractor()

    override fun createDivinaExtractors(): List<DivinaExtractor> {
        return listOf(DivinaArchiveExtractor(LocalArchiveReader(archivePasswords)))
    }

    override fun createEpubExtractor(): EpubExtractor {
        return EpubZipExtractor(zipExtractor)
    }

    override fun createPdfExtractor(): PdfExtractor {
        return PdfBoxExtractor()
    }

    override fun createPlatformDownloadManager(
        downloadService: BookDownloadService,
        logJournalRepository: LogJournalRepository,
        events: MutableSharedFlow<DownloadEvent>,
    ): PlatformDownloadManager {
        return DesktopDownloadManager(
            bookDownloadService = downloadService,
            logsJournalRepository = logJournalRepository,
            sharedEvents = events
        )
    }
}