// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.search

import snd.komelia.ui.common.components.TITLE_ROW_PADDING
import snd.komelia.ui.common.components.BudTitleRow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.search_from_copy
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.ui.common.components.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Row
import snd.komelia.ui.common.cards.screenCardWidth
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import snd.komelia.ui.theme.LocalPageLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.ScreenPullToRefreshBox
import snd.komelia.ui.series.seriesScreen

class SearchScreen(
    private val initialQuery: String?,
) : ReloadableScreen {

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel(initialQuery) {
            viewModelFactory.getSearchViewModel()
        }
        LaunchedEffect(initialQuery) { vm.initialize(initialQuery) }

        val navigator = LocalNavigator.currentOrThrow

        ScreenPullToRefreshBox(screenState = vm.state, onRefresh = vm::reload) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (LocalPlatform.current == PlatformType.MOBILE)
                    SearchField(vm)
                ServersNotSearched()

                when (val state = vm.state.collectAsState().value) {
                    is LoadState.Error -> ErrorContent(
                        exception = state.exception,
                        onReload = vm::reload
                    )

                    LoadState.Uninitialized, LoadState.Loading -> LoadingMaxSizeIndicator()
                    is LoadState.Success -> {

                        SearchContent(
                            query = vm.query,
                            searchType = vm.currentTab,
                            onSearchTypeChange = vm::onSearchTypeChange,

                            seriesResults = vm.seriesResults,
                            seriesCurrentPage = vm.seriesCurrentPage,
                            seriesTotalPages = vm.seriesTotalPages,
                            onSeriesPageChange = vm::onSeriesPageChange,
                            onSeriesClick = { navigator.push(seriesScreen(it)) },

                            bookResults = vm.bookResults,
                            bookCurrentPage = vm.bookCurrentPage,
                            bookTotalPages = vm.bookTotalPages,
                            onBookPageChange = vm::onBookPageChange,
                            onBookClick = { navigator.push(bookScreen(it)) },
                            cardWidth = screenCardWidth(vm.cardWidth.collectAsState().value),
                        )

                    }
                }
            }
            BackPressHandler { navigator.pop() }
        }
    }

    @Composable
    private fun SearchField(vm: SearchViewModel) {
        val focusRequester = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current

        val margin = LocalPageLayout.current.margin
        // fork: inside the page margin (16 / 24 / 32dp), lined up with the chips and results; the bud at the right end,
        // in the same place as on every screen (the user, 10 Dec)
        BudTitleRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = TITLE_ROW_PADDING),
            startInset = margin,
            endInset = margin,
        ) {
            SearchTextField(
                query = vm.query,
                onQueryChange = vm::query::set,
                onDone = { focusManager.clearFocus() },
                onDismiss = { vm.query = "" },
                modifier = Modifier.weight(1f).focusRequester(focusRequester)
            )
        }
        LaunchedEffect(Unit) {
            // only on a fresh search; coming back to existing results shouldn't pop up the keyboard
            if (vm.query.isEmpty()) focusRequester.requestFocus()
        }
    }
}

/** Servers that don't answer: their results come from the Komga copy (several servers, step 7). */
@Composable
private fun ServersNotSearched() {
    val kinds = LocalLibraryKinds.current
    val silent = kinds.servers
        .filter { kinds.troubles[it.url] in listOf(Trouble.NOT_ANSWERING, Trouble.SIGN_IN_AGAIN) }
        .map { it.name ?: it.url.substringAfter("://") }.sorted()
    if (silent.isEmpty()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = LocalPageLayout.current.margin),
    ) {
        Text(
            stringResource(Res.string.search_from_copy, silent.joinToString(", ")),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        TextButton(onClick = kinds.onAskAgain) { Text(stringResource(Res.string.servers_bar_try_again)) }
    }
}
