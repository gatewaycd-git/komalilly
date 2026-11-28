// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.account

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_account_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.settings.SettingsScreenContainer

/** [serverUrl] (fork): the server the account is on; null: the one shown. */
class AccountSettingsScreen(private val serverUrl: String? = null) : Screen {

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel(serverUrl) { viewModelFactory.getAccountViewModel(serverUrl) }
        SettingsScreenContainer(title = stringResource(Res.string.settings_account_title)) {
            AccountSettingsContent(user = vm.user, serverUrl = serverUrl)
        }
    }
}