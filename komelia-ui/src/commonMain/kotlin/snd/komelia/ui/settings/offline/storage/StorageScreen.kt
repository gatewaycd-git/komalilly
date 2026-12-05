// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.storage

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_explanation
import snd.komelia.offline.local.LocalDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_empty
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_free_up
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_free_up_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_free_up_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_series_line
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.storage_total
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.AppNotifications
import snd.komelia.ui.common.readableSize
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.series.KomgaSeriesId

/** One downloaded series in the storage overview. */
data class SeriesStorage(
    val seriesId: KomgaSeriesId,
    val name: String,
    val libraryName: String,
    val downloadedBooks: Int,
    val bytes: Long,
    /** Downloaded books that are already read: what "Free up space" deletes. */
    val finishedBookIds: List<KomgaBookId>,
    val finishedBytes: Long,
)

class StorageViewModel(
    private val libraryRepository: OfflineLibraryRepository,
    private val seriesRepository: OfflineSeriesRepository,
    private val bookRepository: OfflineBookRepository,
    private val bookApi: KomgaBookApi,
    private val taskEmitter: OfflineTaskEmitter,
    private val notifications: AppNotifications,
) : ScreenModel {
    val series = MutableStateFlow<List<SeriesStorage>?>(null)

    fun load() {
        screenModelScope.launch {
            notifications.runCatchingToNotifications {
                val result = mutableListOf<SeriesStorage>()
                // local libraries are read in place: their books aren't downloads
                val komgaLibraries = libraryRepository.findAll()
                    .filterNot { LocalDevice.isLocal(it.mediaServerId) }
                    .associateBy { it.id }
                val downloadedBySeries = bookRepository.findAllDownloaded()
                    .filter { it.libraryId in komgaLibraries }
                    .groupBy { it.seriesId }
                for ((seriesId, downloaded) in downloadedBySeries) {
                    val s = seriesRepository.find(seriesId) ?: continue
                    val library = komgaLibraries.getValue(downloaded.first().libraryId)
                    val finishedIds = finishedBookIds(seriesId)
                    val finished = downloaded.filter { it.id in finishedIds }
                    result += SeriesStorage(
                        seriesId = s.id,
                        name = s.name,
                        libraryName = library.name,
                        downloadedBooks = downloaded.size,
                        bytes = downloaded.sumOf { it.sizeBytes },
                        finishedBookIds = finished.map { it.id },
                        finishedBytes = finished.sumOf { it.sizeBytes },
                    )
                }
                series.value = result.sortedByDescending { it.bytes }
            }
        }
    }

    /**
     * The books of [seriesId] that are read, from the current source (the server, or the offline copy when
     * offline): one request for the whole series rather than one per book. Empty when it can't be asked.
     */
    private suspend fun finishedBookIds(seriesId: KomgaSeriesId): Set<KomgaBookId> {
        return try {
            bookApi.getBookList(
                conditionBuilder = allOfBooks { seriesId { isEqualTo(seriesId) } },
                pageRequest = KomgaPageRequest(unpaged = true),
            ).content
                .filter { it.readProgress?.completed == true }
                .map { it.id }
                .toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
            emptySet()
        }
    }

    fun freeUpSpace(items: List<SeriesStorage>) {
        screenModelScope.launch {
            items.flatMap { it.finishedBookIds }.forEach { taskEmitter.deleteBook(it) }
            // deletions run as background tasks; refresh once they've had a moment
            kotlinx.coroutines.delay(1500)
            load()
        }
    }
}

/** Settings > Storage: space used by downloads per series, with "free up space" for books already read. */
class StorageScreen : Screen {
    @Composable
    override fun Content() {
        val factory = LocalViewModelFactory.current
        val vm = rememberScreenModel { factory.getStorageViewModel() }
        LaunchedEffect(Unit) { vm.load() }
        val series = vm.series.collectAsState().value

        SettingsScreenContainer(stringResource(Res.string.storage_title)) {
            if (series == null) return@SettingsScreenContainer
            if (series.isEmpty()) {
                Text(stringResource(Res.string.storage_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@SettingsScreenContainer
            }
            var confirm by remember { mutableStateOf<List<SeriesStorage>?>(null) }
            confirm?.let { items ->
                val count = items.sumOf { it.finishedBookIds.size }
                ConfirmationDialog(
                    body = pluralStringResource(
                        Res.plurals.storage_free_up_confirm,
                        count,
                        count,
                        readableSize(items.sumOf { it.finishedBytes }),
                    ),
                    onDialogConfirm = { vm.freeUpSpace(items) },
                    onDialogDismiss = { confirm = null },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val reclaimable = series.filter { it.finishedBookIds.isNotEmpty() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(Res.string.storage_total, readableSize(series.sumOf { it.bytes })),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (reclaimable.isNotEmpty()) {
                        ElevatedButton(onClick = { confirm = reclaimable }) {
                            Text(stringResource(Res.string.storage_free_up_all))
                        }
                    }
                }
                Text(
                    stringResource(Res.string.storage_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                series.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(
                                    Res.string.storage_series_line,
                                    item.libraryName, item.downloadedBooks, readableSize(item.bytes)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.finishedBookIds.isNotEmpty()) {
                            ElevatedButton(onClick = { confirm = listOf(item) }) {
                                Text(stringResource(Res.string.storage_free_up, readableSize(item.finishedBytes)))
                            }
                        }
                    }
                }
            }
        }
    }
}

