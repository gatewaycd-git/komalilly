// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.server

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.form_required
import org.jetbrains.compose.resources.StringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_server_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_all_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_all_trash
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_no_tasks
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_tasks_cancelled
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getPluralString
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaActuatorApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaSettingsApi
import snd.komelia.komga.api.KomgaTaskApi
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Uninitialized
import snd.komga.client.common.PatchValue
import snd.komga.client.common.patch
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.settings.KomgaSettings
import snd.komga.client.settings.KomgaSettingsUpdateRequest
import snd.komga.client.settings.KomgaThumbnailSize
import snd.komga.client.settings.SettingMultiSource

class ServerSettingsViewModel(
    private val appNotifications: AppNotifications,
    private val settingsApi: KomgaSettingsApi,
    private val bookApi: KomgaBookApi,

    private val libraryApi: KomgaLibraryApi,
    /** fork: the server's own libraries, asked for when acting on all of them (never another server's) */
    private val libraries: suspend () -> List<KomgaLibrary>,
    private val taskApi: KomgaTaskApi,
    private val actuatorApi: KomgaActuatorApi,
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {

    val currentSettings = MutableStateFlow(
        KomgaSettings(
            deleteEmptyCollections = false,
            deleteEmptyReadLists = false,
            rememberMeDurationDays = 365,
            thumbnailSize = KomgaThumbnailSize.DEFAULT,
            taskPoolSize = 1,
            serverPort = SettingMultiSource(25600, null, 25600),
            serverContextPath = SettingMultiSource(null, null, null),
        )
    )

    val deleteEmptyCollections = MutableStateFlow(false)
    val deleteEmptyReadLists = MutableStateFlow(false)

    val rememberMeDurationDays = MutableStateFlow<Int?>(365)
    val rememberMeDurationDaysValidationMessage = MutableStateFlow<StringResource?>(null)

    val renewRememberMeKey = MutableStateFlow(false)

    val taskPoolSize = MutableStateFlow<Int?>(1)
    val taskPoolSizeValidationMessage = MutableStateFlow<StringResource?>(null)

    val serverPort = MutableStateFlow<Int?>(null)
    val configServerPort = MutableStateFlow<Int?>(25600)
    val serverContextPath = MutableStateFlow<String?>(null)

    val thumbnailSize = MutableStateFlow(KomgaThumbnailSize.DEFAULT)
    private val regenerateThumbnails = MutableStateFlow(ThumbnailRegenerateOption.NONE)

    val isChanged = MutableStateFlow(false)

    /** fork: "Try again" after the settings couldn't be loaded. */
    fun reload() {
        mutableState.value = Uninitialized
        screenModelScope.launch { initialize() }
    }

    suspend fun initialize() {
        if (state.value != Uninitialized) return
        mutableState.value = LoadState.Loading
        appNotifications.runCatchingToNotifications {

            loadSettings()
            mutableState.value = LoadState.Success(Unit)
        }.onFailure {
            mutableState.value = LoadState.Error(it)
        }
    }

    fun regenerateThumbnails(forBiggerResultOnly: Boolean) {
        // fork: a failure (server down) shows as a message; uncaught, it closed the app
        screenModelScope.launch {
            appNotifications.runCatchingToNotifications { bookApi.regenerateThumbnails(forBiggerResultOnly) }
        }
    }

    fun updateSettings() {
        screenModelScope.launch {
            val currentSettings = currentSettings.value
            val request = KomgaSettingsUpdateRequest(
                deleteEmptyCollections = patch(currentSettings.deleteEmptyCollections, deleteEmptyCollections.value),
                deleteEmptyReadLists = patch(currentSettings.deleteEmptyReadLists, deleteEmptyReadLists.value),
                rememberMeDurationDays = patch(currentSettings.rememberMeDurationDays, rememberMeDurationDays.value),
                renewRememberMeKey = if (renewRememberMeKey.value) PatchValue.Some(true) else PatchValue.Unset,
                thumbnailSize = patch(currentSettings.thumbnailSize, thumbnailSize.value),
                taskPoolSize = patch(currentSettings.taskPoolSize, taskPoolSize.value),
                serverPort = patch(currentSettings.serverPort.databaseSource, serverPort.value),
                serverContextPath = patch(currentSettings.serverContextPath.databaseSource, serverContextPath.value)
            )
            appNotifications.runCatchingToNotifications {
                settingsApi.updateSettings(request)
                appNotifications.add(AppNotification.Success(getString(Res.string.notice_server_settings)))
                loadSettings()
            }
        }
    }

    fun resetChanges() {
        val settings = requireNotNull(currentSettings.value)
        deleteEmptyCollections.value = settings.deleteEmptyCollections
        deleteEmptyReadLists.value = settings.deleteEmptyReadLists
        rememberMeDurationDays.value = settings.rememberMeDurationDays
        thumbnailSize.value = settings.thumbnailSize
        taskPoolSize.value = settings.taskPoolSize
        serverPort.value = settings.serverPort.databaseSource
        configServerPort.value = settings.serverPort.configurationSource
        serverContextPath.value = settings.serverContextPath.databaseSource
        // fork (24 Dec): it stayed on after a save or Discard: each later save renewed the key, signing everyone out
        renewRememberMeKey.value = false
        isChanged.value = false
    }

    fun onDeleteEmptyCollectionsChange(deleteEmptyCollections: Boolean) {
        isChanged.value = true
        this.deleteEmptyCollections.value = deleteEmptyCollections
    }

    fun onDeleteEmptyReadListsChange(deleteEmptyReadLists: Boolean) {
        isChanged.value = true
        this.deleteEmptyReadLists.value = deleteEmptyReadLists
    }

    fun onRenewRememberMeKeyChange(renewRememberMeKey: Boolean) {
        isChanged.value = true
        this.renewRememberMeKey.value = renewRememberMeKey

    }

    fun onServerPortChange(serverPort: Int?) {
        isChanged.value = true
        this.serverPort.value = serverPort
    }

    fun onServerContextPathChange(serverContextPath: String?) {
        isChanged.value = true
        this.serverContextPath.value = serverContextPath
    }

    fun onRememberMeDurationDaysChange(days: Int?) {
        isChanged.value = true
        if (days == null) rememberMeDurationDaysValidationMessage.value = Res.string.form_required
        else rememberMeDurationDaysValidationMessage.value = null
        this.rememberMeDurationDays.value = days

    }

    fun onTaskPoolSizeChange(taskPoolSize: Int?) {
        isChanged.value = true
        if (taskPoolSize == null) taskPoolSizeValidationMessage.value = Res.string.form_required
        else taskPoolSizeValidationMessage.value = null
        this.taskPoolSize.value = taskPoolSize
    }

    fun onThumbnailSizeChange(size: KomgaThumbnailSize) {
        isChanged.value = true
        thumbnailSize.value = size
        regenerateThumbnails.value = ThumbnailRegenerateOption.ONLY_IF_BIGGER
    }

    private suspend fun loadSettings() {
        currentSettings.value = settingsApi.getSettings()
        resetChanges()
    }


    fun onScanAllLibraries(deep: Boolean) {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            libraries().forEach { libraryApi.scan(it.id, deep) }
            appNotifications.add(AppNotification.Success(getString(Res.string.notice_all_scan)))
        }
    }

    fun onEmptyTrashForAllLibraries() {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            libraries().forEach { libraryApi.emptyTrash(it.id) }
            appNotifications.add(AppNotification.Success(getString(Res.string.notice_all_trash)))
        }
    }

    fun onCancelAllTasks() {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            val cancelledTasks = taskApi.emptyTaskQueue()

            if (cancelledTasks == 0) {
                appNotifications.add(AppNotification.Normal(getString(Res.string.notice_no_tasks)))
            } else {
                val message = getPluralString(Res.plurals.notice_tasks_cancelled, cancelledTasks, cancelledTasks)
                appNotifications.add(AppNotification.Success(message))
            }
        }
    }

    fun onShutDown() {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            actuatorApi.shutdown()
        }

    }

    enum class ThumbnailRegenerateOption {
        NONE,
        ONLY_IF_BIGGER,
        ALL
    }
}