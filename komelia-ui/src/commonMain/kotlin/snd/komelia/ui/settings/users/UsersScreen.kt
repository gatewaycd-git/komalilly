// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.users

import snd.komelia.ui.common.components.ErrorContent
import cafe.adriel.voyager.core.screen.ScreenKey
import snd.komelia.ui.settings.server.ServerAdminPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.settings.SettingsScreenContainer

/** [serverUrl] (fork): the server it's about; null: the one shown. */
class UsersScreen(private val serverUrl: String? = null) : Screen {
    override val key: ScreenKey = "UsersScreen$serverUrl"


    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current

        SettingsScreenContainer(stringResource(Res.string.settings_users_title)) {
            ServerAdminPage(serverUrl) {
                val vm = rememberScreenModel(serverUrl) { viewModelFactory.getUsersViewModel(serverUrl) }
                LaunchedEffect(vm) { vm.initialize() }
                when (val state = vm.state.collectAsState().value) {
                    is Error -> ErrorContent(state.exception, onReload = vm::loadUserList)
                    Uninitialized, Loading -> LoadingMaxSizeIndicator()

                    is Success -> UsersContent(
                        currentUser = vm.currentUser,
                        users = vm.users,
                        onUserReloadRequest = vm::loadUserList,
                        onUserDelete = vm::onUserDelete
                    )
                }
            }
        }
    }
}