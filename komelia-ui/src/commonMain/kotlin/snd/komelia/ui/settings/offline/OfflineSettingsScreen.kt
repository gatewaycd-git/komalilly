// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_downloads_tab
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_logs_tab
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_users_tab
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.offline.downloads.OfflineDownloadsContent
import snd.komelia.ui.settings.offline.logs.OfflineLogsContent
import snd.komelia.ui.settings.offline.users.OfflineUserSettingsContent

class OfflineSettingsScreen : Screen {

    @Composable
    override fun Content() {
        val currentNavigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel { viewModelFactory.getOfflineModeSettingsViewModel() }

        LaunchedEffect(Unit) {
            vm.initialize(currentNavigator)
        }

        SettingsScreenContainer(stringResource(Res.string.settings_offline_mode_title)) {
            var selectedTab by rememberSaveable { mutableIntStateOf(0) }

            SecondaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.heightIn(min = 40.dp).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Default.Person, null)
                        Text(stringResource(Res.string.settings_offline_mode_users_tab))
                    }
                }
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.heightIn(min = 40.dp).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Default.Download, null)
                        Text(stringResource(Res.string.settings_offline_mode_downloads_tab))
                    }
                }

                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    modifier = Modifier.heightIn(min = 40.dp).pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Default.Cached, null)
                        Text(stringResource(Res.string.settings_offline_mode_logs_tab))
                    }
                }
            }
            when (selectedTab) {
                0 -> {
                    val userState = vm.usersState
                    OfflineUserSettingsContent(
                        loginAs = userState::loginAs,
                        serverUsers = userState.offlineUsers.collectAsState().value,
                        onServerDelete = userState::onServerDelete,
                        onUserDelete = userState::onUserDelete,
                        signedInId = userState.currentUser.collectAsState().value?.id,
                    )
                }

                1 -> {
                    val downloadsState = vm.downloadsSate
                    OfflineDownloadsContent(
                        preferLocalContent = downloadsState.preferLocalContent.collectAsState().value,
                        onPreferLocalContentChange = downloadsState::onPreferLocalContentChange,
                        checkOutdatedDownloads = downloadsState.checkOutdatedDownloads.collectAsState().value,
                        onCheckOutdatedDownloadsChange = downloadsState::onCheckOutdatedDownloadsChange,
                        wifiOnlyDownloads = downloadsState.wifiOnlyDownloads.collectAsState(true).value,
                        onWifiOnlyDownloadsChange = downloadsState::onWifiOnlyDownloadsChange,
                        autoOfflineOnStartup = downloadsState.autoOfflineOnStartup.collectAsState().value,
                        onAutoOfflineOnStartupChange = downloadsState::onAutoOfflineOnStartupChange,
                        serverUnreachableTimeout = downloadsState.serverUnreachableTimeout.collectAsState().value,
                        onServerUnreachableTimeoutChange = downloadsState::onServerUnreachableTimeoutChange,
                        storageLocation = downloadsState.storageLocation.collectAsState().value,
                        storageIsInternal = downloadsState.isInternal(
                            downloadsState.storageLocation.collectAsState().value
                        ),
                        onStorageLocationChange = downloadsState::onStorageLocationChange,
                        onStorageLocationReset = downloadsState::onStorageLocationReset,
                moveDownloads = downloadsState.moveDownloadsOnLocationChange.collectAsState().value,
                onMoveDownloadsChange = downloadsState::onMoveDownloadsOnLocationChange,
                moveProgress = downloadsState.moveProgress.collectAsState().value,
                locationRefused = downloadsState.locationRefused.collectAsState().value,
                    )
                }

                2 -> {
                    val state = vm.logsState
                    OfflineLogsContent(
                        logs = state.logs.collectAsState().value,
                        totalPages = state.totalPages.collectAsState().value,
                        currentPage = state.pageNumber.collectAsState().value,
                        onPageChange = state::onPageChange,
                        selectedTab = state.tab.collectAsState().value,
                        onTabSelect = state::onTabChange,
                        onDelete = state::onLogsDelete
                    )
                }
            }


        }
    }
}