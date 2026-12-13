// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** fork: folders of libraries, each with its libraries (which [rows] has too, with their groupId). */
    private val mutableGroups = MutableStateFlow<List<LocalLibraries.GroupOverview>>(emptyList())
    val groups: StateFlow<List<LocalLibraries.GroupOverview>> = mutableGroups.asStateFlow()
    val groupScans = libraries.groupScans

    /** How many passwords of protected books are remembered. */
    private val mutablePasswords = MutableStateFlow(0)
    val passwords: StateFlow<Int> = mutablePasswords.asStateFlow()

    /** A refusal from "choose folder again", shown under that library. */
    val relocateProblem = MutableStateFlow<Pair<KomgaLibraryId, LocalLibraries.AddResult>?>(null)

    // fork: one at a time. They run on several signals at once (an added library's event, its scan starting and
    // ending), and one begun before the library was added could end last and put back the list without it (seen on
    // Android 12: added, scanned, and missing until the page was opened again).
    // Declared before init, which already uses it.
    private val refreshing = Mutex()

    init {
        screenModelScope.launch { refresh() }
        events.filter { it is KomgaEvent.LibraryEvent }.onEach { refresh() }.launchIn(screenModelScope)
        // a finished scan changes the counts
        scans.onEach { refresh() }.launchIn(screenModelScope)
        groupScans.onEach { refresh() }.launchIn(screenModelScope)
    }

    private suspend fun refresh() = refreshing.withLock {
        mutableRows.value = libraries.overview()
        mutableGroups.value = libraries.groupOverview()
        mutablePasswords.value = libraries.rememberedPasswords()
    }

    fun forgetPasswords() = notifications.runCatchingToNotifications(screenModelScope) {
        libraries.forgetPasswords()
        refresh()
    }

    fun rescanGroup(id: String) {
        libraries.rescanGroup(id)
    }

    fun removeGroup(id: String) = notifications.runCatchingToNotifications(screenModelScope) {
        libraries.removeGroup(id)
        refresh()
    }

    /** A refusal from "choose folder again" on a folder of libraries. */
    val relocateGroupProblem = MutableStateFlow<Pair<String, LocalLibraries.AddResult>?>(null)

    fun relocateGroup(id: String, folder: PlatformFile) = notifications.runCatchingToNotifications(screenModelScope) {
        val result = libraries.relocateGroup(id, folder)
        relocateGroupProblem.value = if (result is LocalLibraries.AddResult.GroupAdded) null else id to result
        refresh()
    }

    fun rescan(id: KomgaLibraryId) {
        libraries.rescan(id)
    }

    fun rename(id: KomgaLibraryId, name: String) = notifications.runCatchingToNotifications(screenModelScope) {
        libraries.rename(id, name)
        refresh()
    }

    /** fork (several servers, step 1): a library added on its own: its name and colour. */
    fun setLook(id: KomgaLibraryId, name: String, colour: Long) =
        notifications.runCatchingToNotifications(screenModelScope) {
            libraries.setLook(id, name, colour)
            refresh()
        }

    /** fork (several servers, step 1): a folder of libraries: its name and colour. */
    fun setGroupLook(id: String, name: String, colour: Long) =
        notifications.runCatchingToNotifications(screenModelScope) {
            libraries.setGroupLook(id, name, colour)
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
