// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series

import snd.komelia.ui.settings.finddetails.FindDetailsPreview
import snd.komelia.ui.LocalDataSourceKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LocalReloadEvents
import snd.komelia.ui.LocalBookDownloadEvents
import snd.komelia.ui.LocalKomgaEvents
import snd.komelia.offline.sync.model.DownloadEvent
import kotlinx.coroutines.launch
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.collection.CollectionScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.library.browseScreen
import snd.komelia.ui.oneshot.OneshotScreen
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.ScreenPullToRefreshBox
import snd.komelia.ui.reader.readerScreen
import snd.komelia.ui.series.SeriesViewModel.SeriesTab
import snd.komelia.ui.series.view.SeriesContent
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import kotlin.jvm.Transient

fun seriesScreen(series: KomeliaSeries): Screen =
    if (series.oneshot) OneshotScreen(series, BookSiblingsContext.Series)
    else SeriesScreen(series)

class SeriesScreen(
    val seriesId: KomgaSeriesId,
    @Transient
    private val series: KomeliaSeries? = null,
    @Transient
    private val startingTab: SeriesTab? = SeriesTab.BOOKS,
) : ReloadableScreen {

    constructor(series: KomeliaSeries, startingTab: SeriesTab = SeriesTab.BOOKS) : this(
        series.id,
        series,
        startingTab
    )

    override val key: ScreenKey = seriesId.toString()

    /** fork (24 Dec): the page was built before, for the data source of then: [series] is as old as that. */
    private var wasBuilt = false

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel("${seriesId.value}:${LocalDataSourceKey.current}") {
            viewModelFactory.getSeriesViewModel(seriesId, series, startingTab, isOld = wasBuilt)
                .also { wasBuilt = true }
        }
        val reloadEvents = LocalReloadEvents.current
        LaunchedEffect(vm) {
            vm.initialize()
            val series = vm.series.value
            if (series != null && series.oneshot) {
                navigator.replace(OneshotScreen(series, BookSiblingsContext.Series))
                return@LaunchedEffect
            }
            reloadEvents.collect { vm.reload() }
        }

        DisposableEffect(vm) {
            vm.startKomgaEventHandler()
            onDispose { vm.stopKomgaEventHandler() }
        }

        // keep the downloaded count current as downloads finish or books are added/removed
        val downloadEvents = LocalBookDownloadEvents.current
        val komgaEvents = LocalKomgaEvents.current
        LaunchedEffect(vm) {
            vm.refreshDownloadedCount()
            launch {
                downloadEvents?.collect { if (it is DownloadEvent.BookDownloadCompleted) vm.refreshDownloadedCount() }
            }
            komgaEvents.collect { vm.refreshDownloadedCount() }
        }

        ScreenPullToRefreshBox(screenState = vm.state, onRefresh = vm::reload) {
            when (val state = vm.state.collectAsState().value) {
                is Error -> ErrorContent(
                    exception = state.exception,
                    onReload = vm::reload
                )

                else -> {
                    SeriesContent(
                        // fork: what Find details would change, shown live behind its sheet
                        series = vm.series.collectAsState().value?.let { s ->
                            FindDetailsPreview.state.collectAsState().value[s.id]
                                ?.let { s.copy(metadata = it.metadata) } ?: s
                        },
                        mangaBaka = vm.mangaBakaState.collectAsState().value,
                        library = vm.library.collectAsState().value,
                        onLibraryClick = { navigator.push(LibraryScreen(it.id)) },
                        seriesMenuActions = vm.seriesMenuActions(),
                        downloadedBooksCount = vm.downloadedBooksCount.collectAsState().value,
                        nextRead = vm.nextRead.collectAsState().value,
                        nextReadLoading = vm.nextReadLoading.collectAsState().value,
                        onRefreshNextRead = { vm.refreshNextRead() },
                        onFilterClick = { filter ->
                            val series = requireNotNull(vm.series.value)
                            navigator.push(browseScreen(series.libraryId, filter))
                        },

                        currentTab = vm.currentTab,
                        onTabChange = vm::onTabChange,

                        booksState = vm.booksState,
                        onBookClick = { navigator push bookScreen(it) },
                        onBookReadClick = { book, markProgress ->
                            navigator.parent?.push(readerScreen(book, markProgress))
                        },

                        collectionsState = vm.collectionsState,
                        onCollectionClick = { collection -> navigator.push(CollectionScreen(collection.id)) },
                        onSeriesClick = { series ->
                            navigator.push(
                                if (series.oneshot) OneshotScreen(series, BookSiblingsContext.Series)
                                else SeriesScreen(series, vm.currentTab)
                            )
                        },
                    )
                }
            }

            BackPressHandler {
                vm.series.value?.let { onBackPress(navigator, it.libraryId) }
            }
        }
    }

    private fun onBackPress(navigator: Navigator, libraryId: KomgaLibraryId?) {
        if (navigator.canPop) {
            navigator.pop()
        } else {
            libraryId?.let { navigator replaceAll LibraryScreen(it) }
        }
    }
}
