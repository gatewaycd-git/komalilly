// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries

/**
 * Settings › Accounts & libraries, the Komga card: the server's libraries with their counts and a switch each
 * (switched off = hidden in this app only, see [snd.komelia.api.HiddenLibrariesKomgaApi]), Komga's library actions
 * and "Scan library files" for all of them.
 */
class AccountsLibrariesViewModel(
    allLibraries: StateFlow<List<KomgaLibrary>>,
    localLibraryIds: StateFlow<Set<KomgaLibraryId>>?,
    private val settingsRepository: CommonSettingsRepository,
    private val libraryApi: KomgaLibraryApi,
    private val seriesApi: KomgaSeriesApi,
    private val bookApi: KomgaBookApi,
    private val notifications: AppNotifications,
    private val taskEmitter: OfflineTaskEmitter?,
) : ScreenModel {
    /** The Komga (or downloaded) libraries, switched off ones included; local libraries have their own cards. */
    val komgaLibraries: StateFlow<List<KomgaLibrary>> =
        combine(allLibraries, localLibraryIds ?: flowOf(emptySet())) { all, local -> all.filterNot { it.id in local } }
            .stateIn(screenModelScope, Eagerly, emptyList())

    val hidden: StateFlow<Set<KomgaLibraryId>> = settingsRepository.getHiddenLibraries()
        .map { ids -> ids.map { KomgaLibraryId(it) }.toSet() }
        .stateIn(screenModelScope, Eagerly, emptySet())

    /** (series, books) per library; missing while loading or when the count failed. */
    private val mutableCounts = MutableStateFlow<Map<KomgaLibraryId, Pair<Int, Int>>>(emptyMap())
    val counts = mutableCounts.asStateFlow()

    init {
        komgaLibraries.map { libraries -> libraries.map { it.id } }
            .distinctUntilChanged()
            .onEach { ids -> ids.forEach { loadCounts(it) } }
            .launchIn(screenModelScope)
    }

    // naming the library keeps these counts whole even while it's switched off
    private fun loadCounts(id: KomgaLibraryId) = screenModelScope.launch {
        runCatching {
            val series = seriesApi.getSeriesList(
                allOfSeries { library { isEqualTo(id) } }, null, KomgaPageRequest(size = 0)
            ).totalElements
            val books = bookApi.getBookList(
                allOfBooks { library { isEqualTo(id) } }, null, KomgaPageRequest(size = 0)
            ).totalElements
            mutableCounts.value += id to (series to books)
        }
    }

    fun setShown(id: KomgaLibraryId, shown: Boolean) = screenModelScope.launch {
        val ids = hidden.value.let { if (shown) it - id else it + id }
        settingsRepository.putHiddenLibraries(ids.map { it.value }.toSet())
    }

    /** "Scan library files" on the card: every library of the server, like Komga's "Scan all libraries". */
    fun scanAll() = notifications.runCatchingToNotifications(screenModelScope) {
        komgaLibraries.value.forEach { libraryApi.scan(it.id) }
        notifications.add(AppNotification.Normal("Launched library scan"))
    }

    /** fork (several servers, step 1): names a server and sets its colour. */
    fun setServerLook(saved: SavedServers?, server: OfflineMediaServer, name: String, colour: Long) =
        notifications.runCatchingToNotifications(screenModelScope) { saved?.setLook(server.id, name, colour) }

    fun libraryActions() = LibraryMenuActions(libraryApi, notifications, taskEmitter, screenModelScope)
}
