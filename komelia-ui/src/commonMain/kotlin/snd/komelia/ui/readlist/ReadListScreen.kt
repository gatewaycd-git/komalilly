// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.readlist

import snd.komelia.ui.common.cards.screenCardWidth
import snd.komelia.ui.LocalDataSourceKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalReloadEvents
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.errorMessage
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.ScreenPullToRefreshBox
import snd.komelia.ui.reader.readerScreen
import snd.komga.client.readlist.KomgaReadListId

class ReadListScreen(val readListId: KomgaReadListId) : ReloadableScreen {

    override val key: ScreenKey = readListId.toString()

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel("${readListId.value}:${LocalDataSourceKey.current}") {
            viewModelFactory.getReadListViewModel(readListId)
        }
        val reloadEvents = LocalReloadEvents.current
        LaunchedEffect(vm) {
            vm.initialize()
            reloadEvents.collect { vm.reload() }
        }
        DisposableEffect(vm) {
            vm.startKomgaEventHandler()
            onDispose { vm.stopKomgaEventHandler() }
        }

        val navigator = LocalNavigator.currentOrThrow

        ScreenPullToRefreshBox(screenState = vm.state, onRefresh = vm::reload) {
            when (val state = vm.state.collectAsState().value) {
                Uninitialized -> LoadingMaxSizeIndicator()
                is Error -> ErrorContent(
                    message = errorMessage(state.exception, "Unknown Error"),
                    onReload = vm::reload
                )

                is LoadState.Success, Loading -> {
                    val readList = vm.readList
                    if (readList == null) LoadingMaxSizeIndicator()
                    else
                        ReadListContent(
                            readList = readList,
                            onReadListDelete = vm::onReadListDelete,

                            books = vm.books,
                            bookMenuActions = vm.bookMenuActions(),
                            onBookClick = { navigator push bookScreen(it, BookSiblingsContext.ReadList(readListId)) },
                            onBookReadClick = { book, markProgress ->
                                navigator.parent?.push(
                                    readerScreen(
                                        book = book,
                                        markReadProgress = markProgress,
                                        bookSiblingsContext = BookSiblingsContext.ReadList(readListId)
                                    )
                                )
                            },

                            selectedBooks = vm.selectedBooks,
                            onBookSelect = vm::onBookSelect,

                            editMode = vm.isInEditMode,
                            onEditModeChange = vm::setEditMode,
                            onReorder = vm::onBookReorder,
                            onReorderDragStateChange = vm::onSeriesReorderDragStateChange,

                            totalPages = vm.totalBookPages,
                            currentPage = vm.currentBookPage,
                            pageSize = vm.pageLoadSize,
                            onPageChange = vm::onPageChange,
                            onPageSizeChange = vm::onPageSizeChange,

                            cardMinSize = screenCardWidth(vm.cardWidth.collectAsState().value),
                        )
                }
            }

            BackPressHandler { navigator.pop() }

        }
    }
}