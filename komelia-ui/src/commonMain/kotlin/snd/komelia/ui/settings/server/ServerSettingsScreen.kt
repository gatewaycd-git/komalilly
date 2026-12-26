// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.server

import snd.komelia.ui.common.components.ErrorContent
import cafe.adriel.voyager.core.screen.ScreenKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.screen_error
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server
import kotlinx.coroutines.Dispatchers
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.OptionsStateHolder
import snd.komelia.ui.StateHolder
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komga.client.settings.KomgaThumbnailSize

/** [serverUrl] (fork): the server it's about; null: the one shown. */
class ServerSettingsScreen(private val serverUrl: String? = null) : Screen {
    override val key: ScreenKey = "ServerSettingsScreen$serverUrl"


    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current

        SettingsScreenContainer(stringResource(Res.string.settings_server)) {
            ServerAdminPage(serverUrl) {
                val vm = rememberScreenModel(serverUrl) { viewModelFactory.getServerSettingsViewModel(serverUrl) }
                LaunchedEffect(vm) { vm.initialize() }
                val state = vm.state.collectAsState().value
                when (state) {
                    is LoadState.Error -> ErrorContent(state.exception, onReload = vm::reload)
                    LoadState.Loading, LoadState.Uninitialized -> LoadingMaxSizeIndicator()
                    is LoadState.Success -> {
                        val thumbnailSize = vm.thumbnailSize.collectAsState()
                        val currentSettings = vm.currentSettings.collectAsState().value

                        ServerSettingsContent(
                            deleteEmptyCollections = StateHolder(
                                vm.deleteEmptyCollections.collectAsState().value,
                                vm::onDeleteEmptyCollectionsChange
                            ),
                            deleteEmptyReadLists = StateHolder(
                                vm.deleteEmptyReadLists.collectAsState().value,
                                vm::onDeleteEmptyReadListsChange
                            ),
                            taskPoolSize = StateHolder(
                                value = vm.taskPoolSize.collectAsState(Dispatchers.Main.immediate).value,
                                setValue = vm::onTaskPoolSizeChange,
                                errorMessage = vm.taskPoolSizeValidationMessage.collectAsState().value
                                    ?.let { stringResource(it) }
                            ),

                            rememberMeDurationDays = StateHolder(
                                value = vm.rememberMeDurationDays.collectAsState(Dispatchers.Main.immediate).value,
                                setValue = vm::onRememberMeDurationDaysChange,
                                errorMessage = vm.rememberMeDurationDaysValidationMessage.collectAsState().value
                                    ?.let { stringResource(it) }
                            ),
                            renewRememberMeKey = StateHolder(
                                vm.renewRememberMeKey.collectAsState(Dispatchers.Main.immediate).value,
                                vm::onRenewRememberMeKeyChange
                            ),
                            serverPort = StateHolder(
                                vm.serverPort.collectAsState(Dispatchers.Main.immediate).value,
                                vm::onServerPortChange
                            ),
                            configServerPort = vm.configServerPort.collectAsState(Dispatchers.Main.immediate).value
                                ?: 25600,
                            serverContextPath = StateHolder(
                                vm.serverContextPath.collectAsState(Dispatchers.Main.immediate).value,
                                vm::onServerContextPathChange
                            ),

                            thumbnailSize = OptionsStateHolder(
                                value = thumbnailSize.value,
                                options = KomgaThumbnailSize.entries,
                                onValueChange = vm::onThumbnailSizeChange
                            ),
                            thumbnailSizeChanged = currentSettings.thumbnailSize != thumbnailSize.value,
                            onThumbnailRegenerate = vm::regenerateThumbnails,
                            generalSettingsChanged = vm.isChanged.collectAsState().value,
                            onGeneralSettingsSave = vm::updateSettings,
                            onGeneralSettingsDiscard = vm::resetChanges,
                            onScanAllLibraries = vm::onScanAllLibraries,
                            onEmptyTrash = vm::onEmptyTrashForAllLibraries,
                            onCancelAllTasks = vm::onCancelAllTasks,
                            onShutdown = vm::onShutDown,
                        )
                    }
                }
            }
        }
    }
}
