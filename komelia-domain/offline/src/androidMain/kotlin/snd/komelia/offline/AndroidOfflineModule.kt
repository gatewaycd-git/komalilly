// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.mediacontainer.DivinaArchiveExtractor
import snd.komelia.offline.server.ServerSignIn
import kotlinx.coroutines.flow.first
import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.mediacontainer.DivinaExtractor
import snd.komelia.offline.mediacontainer.EpubExtractor
import snd.komelia.offline.mediacontainer.EpubZipExtractor
import snd.komelia.offline.mediacontainer.PdfExtractor
import snd.komelia.offline.mediacontainer.PdfRendererExtractor
import snd.komelia.offline.mediacontainer.ZipExtractor
import snd.komelia.offline.sync.AndroidDownloadManager
import snd.komelia.offline.sync.BookDownloadService
import snd.komelia.offline.sync.PlatformDownloadManager
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komga.client.KomgaClientFactory

class AndroidOfflineModule(
    repositories: OfflineRepositories,
    signIn: StateFlow<ServerSignIn?>,
    onlineServerUrl: StateFlow<String>,
    isOffline: StateFlow<Boolean>,
    komgaClientFactory: KomgaClientFactory,
    clientsOf: (serverUrl: String) -> KomgaClientFactory,
    private val context: Context,
) : OfflineModule(
    repositories = repositories,
    signIn = signIn,
    onlineServerUrl = onlineServerUrl,
    isOffline = isOffline,
    komgaClientFactory = komgaClientFactory,
    clientsOf = clientsOf,
) {
    private val zipExtractor = ZipExtractor()

    override fun createDivinaExtractors(): List<DivinaExtractor> {
        return listOf(DivinaArchiveExtractor(LocalArchiveReader(archivePasswords)))
    }

    override fun createEpubExtractor(): EpubExtractor {
        return EpubZipExtractor(zipExtractor)
    }

    override fun createPdfExtractor(): PdfExtractor {
        return PdfRendererExtractor(context)
    }


    override fun createPlatformDownloadManager(
        downloadService: BookDownloadService,
        logJournalRepository: LogJournalRepository,
        events: MutableSharedFlow<DownloadEvent>,
    ): PlatformDownloadManager {
        return AndroidDownloadManager(
            context = context,
            wifiOnly = { repositories.offlineSettingsRepository.getWifiOnlyDownloads().first() },
            events = events,
        )
    }
}