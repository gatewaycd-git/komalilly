// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import snd.komelia.ui.library.noLibraries
import snd.komelia.ui.common.cards.screenCardWidth
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalDataSourceKey
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalReloadEvents
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.home.edit.FilterEditScreen
import snd.komelia.ui.platform.ScreenPullToRefreshBox
import snd.komelia.ui.reader.readerScreen
import snd.komelia.ui.series.seriesScreen
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.ui.library.LibraryChoice
import snd.komelia.ui.library.LocalHomeLibraries
import snd.komelia.ui.library.LocalSelectHomeLibraries

class HomeScreen(private val libraryId: KomgaLibraryId? = null) : ReloadableScreen {

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        // followed, not read once: the view model below is made again when either changes
        val isOffline = LocalOfflineMode.current.collectAsState().value
        val serverUrl = LocalKomgaState.current.serverUrl.collectAsState().value

        // fork: Home's own libraries, picked from the pill in its header
        val libraryIds = libraryId?.let { listOf(it) } ?: LocalHomeLibraries.current
        val selectLibrary = LocalSelectHomeLibraries.current
        // and when a server is signed in to or out of (see LocalDataSourceKey)
        val dataSource = LocalDataSourceKey.current
        val vmKey = remember(libraryIds, isOffline, serverUrl, dataSource) {
            buildString {
                append(LibraryChoice.stored(libraryIds))
                append(serverUrl)
                append(isOffline.toString())
                append(dataSource)
            }
        }
        val vm = rememberScreenModel(vmKey) { viewModelFactory.getHomeViewModel(libraryIds) }
        val navigator = LocalNavigator.currentOrThrow
        val reloadEvents = LocalReloadEvents.current

        // keyed on the view model: picking another library makes a new one, which has to load too
        LaunchedEffect(vm) {
            vm.initialize()
            reloadEvents.collect { vm.reload() }
        }

        DisposableEffect(vm) {
            vm.startKomgaEventsHandler()
            onDispose { vm.stopKomgaEventsHandler() }
        }

        // fork: Customize opens a sheet to turn shelves on/off and reorder them; the full filter editor is one tap away
        var showCustomize by remember { mutableStateOf(false) }
        if (showCustomize) {
            HomeCustomizeSheet(
                filters = vm.allFilters.collectAsState().value,
                onDone = {
                    vm.saveCustomization(it)
                    showCustomize = false
                },
                onEditFilters = {
                    showCustomize = false
                    navigator.replaceAll(FilterEditScreen(vm.currentFilters.value))
                },
            )
        }
        ScreenPullToRefreshBox(screenState = vm.state, onRefresh = vm::pullToRefresh) {
            // fork: with no library there is nothing to load: that it can't be is no error
            val noLibraries = noLibraries()
            val state = vm.state.collectAsState().value
            when {
                state is LoadState.Error && noLibraries == null -> ErrorContent(
                    exception = state.exception,
                    onReload = vm::reload
                )

                else ->
                    HomeContent(
                        filters = vm.currentFilters.collectAsState().value,
                        hero = vm.hero.collectAsState().value,
                        heroLocal = vm.heroLocal.collectAsState().value,
                        unstartedLocal = vm.unstartedLocal.collectAsState().value,
                        localOnly = vm.localOnly.collectAsState().value,
                        // in offline mode everything shown is on the device already
                        canShowLocalOnly = vm.canShowLocalOnly && !isOffline,
                        onLocalOnlyChange = vm::setLocalOnly,
                        activeFilterNumber = vm.activeFilterNumber.collectAsState().value,
                        onFilterChange = vm::onFilterChange,
                        onEditStart = { showCustomize = true },
                        onRetry = vm::reload,
                        // fork: the bud by the title breathes while Home loads, too (the first time it showed
                        // the title and no rows, with nothing saying it was on the way)
                        refreshing = vm.refreshing.collectAsState().value ||
                            state is LoadState.Loading || state is LoadState.Uninitialized,
                        noLibraries = noLibraries,
                        libraryIds = libraryIds,
                        onLibrarySelect = selectLibrary,

                        cardWidth = screenCardWidth(vm.cardWidth.collectAsState().value),
                        onSeriesClick = { navigator push seriesScreen(it) },
                        seriesMenuActions = vm.seriesMenuActions(),
                        bookMenuActions = vm.bookMenuActions(),
                        onBookClick = { navigator push bookScreen(it) },
                        onBookReadClick = { book, markProgress ->
                            navigator.parent?.push(readerScreen(book, markProgress))
                        },
                    )

            }
        }
    }
}
