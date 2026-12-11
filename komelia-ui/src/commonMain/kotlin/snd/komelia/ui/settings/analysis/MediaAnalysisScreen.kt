// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.analysis

import snd.komelia.ui.settings.topmost
import snd.komelia.ui.common.components.ErrorContent
import cafe.adriel.voyager.core.screen.ScreenKey
import snd.komelia.ui.settings.server.ServerAdminPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.annotation.InternalVoyagerApi
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_media_analysis_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.MainScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.settings.SettingsScreenContainer

/** [serverUrl] (fork): the server it's about; null: the one shown. */
class MediaAnalysisScreen(private val serverUrl: String? = null) : Screen {
    override val key: ScreenKey = "MediaAnalysisScreen$serverUrl"

    @Composable
    @OptIn(InternalVoyagerApi::class)
    override fun Content() {
        val rootNavigator = LocalNavigator.currentOrThrow.topmost
        val viewModelFactory = LocalViewModelFactory.current

        SettingsScreenContainer(stringResource(Res.string.settings_media_analysis_title)) {
            ServerAdminPage(serverUrl) {
                val vm = rememberScreenModel(serverUrl) { viewModelFactory.getMediaAnalysisViewModel(serverUrl) }
                LaunchedEffect(vm) { vm.initialize() }
                when (val state = vm.state.collectAsState().value) {
                    Uninitialized, Loading -> LoadingMaxSizeIndicator()
                    is Error -> ErrorContent(state.exception, onReload = { vm.loadPage(1) })
                    is Success -> MediaAnalysisContent(
                        books = vm.books,
                        onBookClick = {
                            rootNavigator.pop()
                            rootNavigator.dispose(rootNavigator.lastItem)
                            rootNavigator.replaceAll(MainScreen(bookScreen(it)))
                        },
                        currentPage = vm.currentPage,
                        totalPages = vm.totalPages,
                        onPageChange = vm::loadPage
                    )
                }
            }
        }
    }
}