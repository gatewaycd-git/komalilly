// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.authactivity

import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.settings.server.ServerAdminPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_auth_activity_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.settings.SettingsScreenContainer

/** [serverUrl] (fork): the server it's about; null: the one shown. */
class AuthenticationActivityScreen(val forMe: Boolean, private val serverUrl: String? = null) : Screen {
    override val key: ScreenKey = "SettingsAuthActivityScreen$forMe$serverUrl"

    @Composable
    override fun Content() {
        SettingsScreenContainer(stringResource(Res.string.settings_auth_activity_title)) {
            if (forMe) Activity(serverUrl)
            else ServerAdminPage(serverUrl) { Activity(serverUrl) }
        }
    }

    @Composable
    private fun Activity(server: String?) {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel("$forMe$server") {
            viewModelFactory.getAuthenticationActivityViewModel(forMe, server)
        }
        LaunchedEffect(vm) { vm.initialize() }

        when (val state = vm.state.collectAsState().value) {
            Uninitialized, Loading -> LoadingMaxSizeIndicator()
            is Error -> ErrorContent(state.exception, onReload = { vm.loadPage(1) })
            is Success -> AuthenticationActivityContent(
                activity = vm.activity,
                forMe = forMe,
                totalPages = vm.totalPages,
                currentPage = vm.currentPage,
                onPageChange = vm::loadPage
            )
        }
    }
}
