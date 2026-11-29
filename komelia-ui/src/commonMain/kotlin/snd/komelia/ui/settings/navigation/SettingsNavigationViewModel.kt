// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.navigation

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_reset_done
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.ui.settings.hub.SettingsReset
import snd.komelia.settings.model.AlphabetStripStyle
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.model.OfflineMediaServer
import kotlinx.coroutines.flow.flowOf
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.settings.CommonSettingsRepository
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.ui.komf.KomfMainScreen
import snd.komelia.ui.login.LoginScreen
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komelia.updates.AppVersion
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.user.KomgaUser

class SettingsNavigationViewModel(
    private val rootNavigator: Navigator,
    private val appNotifications: AppNotifications,
    private val userApi: KomgaUserApi,
    private val komgaSharedState: KomgaAuthenticationState,
    private val forgetSignIn: suspend (url: String) -> Unit,
    private val offlineSettingsRepository: OfflineSettingsRepository?,
    private val isOffline: StateFlow<Boolean>,
    private val currentServerUrl: Flow<String>,
    private val bookApi: KomgaBookApi,
    private val seriesApi: KomgaSeriesApi,
    private val platformType: PlatformType,
    val user: StateFlow<KomgaUser?>,
    komfEnabled: Flow<Boolean>,
    private val settingsRepository: CommonSettingsRepository,
    private val localLibraries: LocalLibraries? = null,
    /** fork (several servers, step 1): the servers a sign-in is kept for, and switching between them */
    val savedServers: SavedServers? = null,
    private val switchServer: (suspend (url: String, username: String?) -> Unit)? = null,
    private val settingsReset: SettingsReset,
) : ScreenModel {
    /** fork: (libraries, books) for the Local libraries row; null while loading or without local libraries. */
    val localLibraryCounts = MutableStateFlow<Pair<Int, Int>?>(null)

    init {
        // kept current: a library added or removed, or a scan finishing, changes the counts
        localLibraries?.let { local ->
            combine(local.libraryIds, local.scans) { _, _ -> }
                .onEach {
                    val overview = runCatching { local.overview() }.getOrDefault(emptyList())
                    localLibraryCounts.value = overview.size to overview.sumOf { it.books }
                }
                .launchIn(screenModelScope)
        }
    }

    // what the Settings hub shows next to each section
    val theme = settingsRepository.getThemeSettings().stateIn(screenModelScope, Eagerly, ThemeSettings())
    val showDeleted = settingsRepository.getShowDeleted().stateIn(screenModelScope, Eagerly, false)
    // fork: for the Find details row's summary
    val findDetailsEnabled = settingsRepository.getFindDetailsEnabled().stateIn(screenModelScope, Eagerly, false)
    val findDetailsSources = settingsRepository.getFindDetailsSources().stateIn(screenModelScope, Eagerly, emptySet())
    val layout = settingsRepository.getSettingsLayout().stateIn(screenModelScope, Eagerly, SettingsLayout.LIST)
    val wifiOnly = (offlineSettingsRepository?.getWifiOnlyDownloads() ?: flowOf(true))
        .stateIn(screenModelScope, Eagerly, true)
    val preferDownloads = (offlineSettingsRepository?.getPreferLocalContent() ?: flowOf(false))
        .stateIn(screenModelScope, Eagerly, false)
    val serverUrl = currentServerUrl.stateIn(screenModelScope, Eagerly, "")
    val offline: StateFlow<Boolean> = isOffline

    val experimentalFeatures = settingsRepository.getExperimentalFeatures().stateIn(screenModelScope, Eagerly, false)
    fun setExperimentalFeatures(enabled: Boolean) =
        screenModelScope.launch { settingsRepository.putExperimentalFeatures(enabled) }

    fun setLayout(layout: SettingsLayout) = screenModelScope.launch { settingsRepository.putSettingsLayout(layout) }

    val showFileDetails = settingsRepository.getShowFileDetails().stateIn(screenModelScope, Eagerly, false)
    val endlessScroll = settingsRepository.getEndlessScroll().stateIn(screenModelScope, Eagerly, true)
    val hideLibraryTools = settingsRepository.getHideLibraryTools().stateIn(screenModelScope, Eagerly, true)
    fun setHideLibraryTools(hide: Boolean) = screenModelScope.launch { settingsRepository.putHideLibraryTools(hide) }
    val useNewLookups = settingsRepository.getUseNewLookups().stateIn(screenModelScope, Eagerly, true)
    fun setUseNewLookups(use: Boolean) = screenModelScope.launch { settingsRepository.putUseNewLookups(use) }
    val allowPlainHttp = settingsRepository.getAllowPlainHttp().stateIn(screenModelScope, Eagerly, false)
    fun setAllowPlainHttp(allow: Boolean) = screenModelScope.launch { settingsRepository.putAllowPlainHttp(allow) }
    val showSearchTab = settingsRepository.getShowSearchTab().stateIn(screenModelScope, Eagerly, false)
    fun setShowSearchTab(show: Boolean) = screenModelScope.launch { settingsRepository.putShowSearchTab(show) }
    val libraryButtonHomeOnly = settingsRepository.getLibraryButtonHomeOnly().stateIn(screenModelScope, Eagerly, true)
    val addLocalLibraryInMenu = settingsRepository.getAddLocalLibraryInMenu().stateIn(screenModelScope, Eagerly, false)
    val alphabetStrip = settingsRepository.getAlphabetStrip().stateIn(screenModelScope, Eagerly, true)
    fun setAlphabetStrip(show: Boolean) = screenModelScope.launch { settingsRepository.putAlphabetStrip(show) }
    val alphabetStripStyle = settingsRepository.getAlphabetStripStyle()
        .stateIn(screenModelScope, Eagerly, AlphabetStripStyle.PILL)
    fun setAlphabetStripStyle(style: AlphabetStripStyle) =
        screenModelScope.launch { settingsRepository.putAlphabetStripStyle(style) }
    val hideLocalEditTools = settingsRepository.getHideLocalEditTools().stateIn(screenModelScope, Eagerly, false)
    fun setHideLocalEditTools(hide: Boolean) =
        screenModelScope.launch { settingsRepository.putHideLocalEditTools(hide) }
    fun setAddLocalLibraryInMenu(add: Boolean) =
        screenModelScope.launch { settingsRepository.putAddLocalLibraryInMenu(add) }
    fun setLibraryButtonHomeOnly(homeOnly: Boolean) = screenModelScope.launch {
        settingsRepository.putLibraryButtonHomeOnly(homeOnly)
    }
    fun setEndlessScroll(enabled: Boolean) = screenModelScope.launch { settingsRepository.putEndlessScroll(enabled) }
    fun setShowDeleted(show: Boolean) = screenModelScope.launch { settingsRepository.putShowDeleted(show) }
    fun setShowFileDetails(show: Boolean) = screenModelScope.launch { settingsRepository.putShowFileDetails(show) }

    var hasMediaErrors by mutableStateOf(false)
        private set
    val komfEnabledFlow = komfEnabled.stateIn(screenModelScope, Eagerly, false)

    suspend fun initialize() {
        appNotifications.runCatchingToNotifications {
            val pageResponse = bookApi.getBookList(
                conditionBuilder = allOfBooks {
                    mediaStatus { isEqualTo(KomgaMediaStatus.ERROR) }
                    mediaStatus { isEqualTo(KomgaMediaStatus.UNSUPPORTED) }
                },
                pageRequest = KomgaPageRequest(size = 0)
            )
            if (pageResponse.numberOfElements > 0) {
                hasMediaErrors = true
            }
        }
    }

    /**
     * fork: "Reset all to system defaults". [forgetSections]: the other sections may hold the old choices (beside the
     * list, on wide screens, they outlive Settings) and would save them again.
     */
    fun resetAllSettings(forgetSections: () -> Unit) {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            settingsReset.resetAll()
            forgetSections()
            appNotifications.add(AppNotification.Success(getString(Res.string.settings_reset_done)))
        }
    }

    fun logout() {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            if (isOffline.value) {
                checkNotNull(offlineSettingsRepository).putOfflineMode(false)
            } else {
                runCatching { userApi.logout() }
            }

            // marked signed out first: that ends the background work with its sign-in, then the sign-in goes
            val url = currentServerUrl.first()
            runCatching { savedServers?.signedOut(url) }
            forgetSignIn(url)
            komgaSharedState.reset()
            // fork (several servers, step 6): the app goes on with another server signed in to
            savedServers?.all?.value?.firstOrNull { it.signedIn }?.let { switchServer?.invoke(it.url, it.username) }

            when (platformType) {
                MOBILE, DESKTOP -> rootNavigator.replaceAll(LoginScreen())
                WEB_KOMF -> rootNavigator.replaceAll(KomfMainScreen())
            }


        }
    }

    /**
     * fork (several servers, step 1): switches to another server signed in to before: its kept sign-in is used, so
     * no password. The sign-in screen does the signing in, as at start-up (a server that doesn't answer is said
     * there, with going offline when it has downloads).
     */
    fun switchTo(url: String, username: String?) {
        val switch = switchServer ?: return
        appNotifications.runCatchingToNotifications(screenModelScope) {
            switch(url, username)
            offlineSettingsRepository?.putOfflineMode(false)
            komgaSharedState.reset()
            rootNavigator.replaceAll(LoginScreen())
        }
    }

    /** fork (several servers, step 6): the sign-in ran out: the form with [server]'s address filled in. */
    fun signInAgain(server: OfflineMediaServer) {
        komgaSharedState.leaveForSignIn()
        rootNavigator.replaceAll(LoginScreen(addingServer = true, signInTo = server))
    }

    /** "Add another Komga server": the sign-in form, empty; the server used now stays signed in. */
    fun addServer() {
        komgaSharedState.leaveForSignIn()
        rootNavigator.replaceAll(LoginScreen(addingServer = true))
    }

    /**
     * fork (several servers, step 1): logs out of a server that isn't the one shown: forgets the sign-in kept for it
     * on this device (its name, colour and downloads stay).
     */
    fun logOutOf(url: String) {
        appNotifications.runCatchingToNotifications(screenModelScope) {
            savedServers?.signedOut(url)
            forgetSignIn(url)
        }
    }
}