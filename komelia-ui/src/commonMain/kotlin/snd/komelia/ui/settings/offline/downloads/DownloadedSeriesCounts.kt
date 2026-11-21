// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import kotlinx.coroutines.CoroutineScope
import snd.komelia.offline.local.LocalDevice
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent

/**
 * How many books of each series are downloaded, for the badge on series cards. Counted from the offline database
 * at start and again (debounced) after a download finishes or a downloaded book is deleted or changed.
 */
@OptIn(FlowPreview::class)
class DownloadedSeriesCounts(
    downloadEvents: SharedFlow<DownloadEvent>,
    offlineEvents: SharedFlow<KomgaEvent>,
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val scope: CoroutineScope,
) {
    private val mutableCounts = MutableStateFlow<Map<KomgaSeriesId, Int>>(emptyMap())
    val counts: StateFlow<Map<KomgaSeriesId, Int>> = mutableCounts

    init {
        merge(
            downloadEvents.filter { it is DownloadEvent.BookDownloadCompleted }.map { },
            offlineEvents.filter {
                it is KomgaEvent.BookDeleted || it is KomgaEvent.BookChanged || it is KomgaEvent.SeriesDeleted
            }.map { },
        )
            .onStart { emit(Unit) }
            .debounce(500)
            .onEach { recount() }
            .launchIn(scope)
    }

    fun refresh() {
        scope.launch { recount() }
    }

    private suspend fun recount() {
        runCatching {
            val result = HashMap<KomgaSeriesId, Int>()
            for (library in libraryRepository.findAll()) {
                if (LocalDevice.isLocal(library.mediaServerId)) continue // local libraries aren't downloads
                for (series in seriesRepository.findAllByLibraryId(library.id)) {
                    val downloaded = bookRepository.findAll(series.id).count { it.fileDownloaded && !it.deleted }
                    if (downloaded > 0) result[series.id] = downloaded
                }
            }
            mutableCounts.value = result
        }
    }
}
