// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.offline.local.LocalLibraries
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent

/** Settings › Local libraries: the list, kept current while scans run and libraries come and go. */
class LocalLibrariesViewModel(
    val libraries: LocalLibraries,
    events: SharedFlow<KomgaEvent>,
    private val notifications: AppNotifications,
) : ScreenModel {
    private val mutableRows = MutableStateFlow<List<LocalLibraries.Overview>?>(null)
    val rows: StateFlow<List<LocalLibraries.Overview>?> = mutableRows.asStateFlow()
    val scans = libraries.scans

    /** A refusal from "choose folder again", shown under that library. */
    val relocateProblem = MutableStateFlow<Pair<KomgaLibraryId, LocalLibraries.AddResult>?>(null)

    init {
        screenModelScope.launch { refresh() }
        events.filter { it is KomgaEvent.LibraryEvent }.onEach { refresh() }.launchIn(screenModelScope)
        // a finished scan changes the counts
        scans.onEach { refresh() }.launchIn(screenModelScope)
    }

    private suspend fun refresh() {
        mutableRows.value = libraries.overview()
    }

    fun rescan(id: KomgaLibraryId) {
        libraries.rescan(id)
    }

    fun rename(id: KomgaLibraryId, name: String) = notifications.runCatchingToNotifications(screenModelScope) {
        libraries.rename(id, name)
        refresh()
    }

    fun remove(id: KomgaLibraryId) = notifications.runCatchingToNotifications(screenModelScope) {
        libraries.remove(id)
        refresh()
    }

    fun relocate(id: KomgaLibraryId, folder: PlatformFile) =
        notifications.runCatchingToNotifications(screenModelScope) {
            val result = libraries.relocate(id, folder)
            relocateProblem.value = if (result is LocalLibraries.AddResult.Added) null else id to result
            refresh()
        }
}
