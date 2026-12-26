// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import snd.komelia.ui.common.cards.LocalCardTurns
import snd.komelia.ui.common.cards.rememberCardTurns
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.place_local_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.place_unnamed_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.place_internal_storage
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.place_removable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.place_app_storage
import snd.komelia.offline.local.PlaceNames
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.navigationBarsPadding
import snd.komelia.ui.common.components.LocalRootBudStatus
import snd.komelia.ui.common.components.RootBudStatus
import snd.komelia.ui.common.components.RootStatusMessage
import snd.komelia.ui.error.LocalSignInAgain
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.opened.FileToOpen
import snd.komelia.ui.opened.OpenFileContent
import snd.komelia.settings.model.AlphabetStripStyle
import androidx.compose.ui.platform.LocalWindowInfo
import snd.komelia.ui.theme.LocalCoverCornerStyle
import snd.komelia.ui.theme.LocalPageLayout
import snd.komelia.ui.theme.pageLayout
import snd.komelia.ui.theme.headingFontFamily
import snd.komelia.ui.theme.LocalCornerStyle
import snd.komelia.ui.theme.appShapes
import snd.komelia.settings.model.CornerStyle
import snd.komelia.ui.common.cards.BadgeStyle
import snd.komelia.ui.common.cards.LocalBadgeStyle
import snd.komelia.settings.model.HeadingFont
import snd.komelia.ui.settings.hub.SettingsSection
import snd.komelia.ui.settings.MobileSettingsScreen
import snd.komelia.ui.settings.offline.downloads.SettingsHighlight
import snd.komelia.ui.settings.offline.downloads.WifiOnlyDownloadNotice
import snd.komelia.ui.theme.textScale
import snd.komelia.ui.theme.scaledTypography
import snd.komelia.settings.model.TextSize
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_waiting
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import snd.komelia.settings.model.CardSizing
import snd.komelia.ui.common.cards.LocalCardSizing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import snd.komelia.KomgaAuthenticationState
import snd.komelia.KomgaAuthenticationState.DataState.AuthenticationRequired
import snd.komelia.KomgaAuthenticationState.DataState.Loaded
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.settings.model.DetailsLayout
import snd.komelia.ui.common.details.LocalDetailsLayout
import snd.komelia.ui.theme.ThemeBuilder
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.mutableIntStateOf
import snd.komelia.ui.common.components.StartupMark
import snd.komelia.ui.error.Recovery
import snd.komelia.ui.error.sayStartedAgain
import snd.komelia.ui.heartbeat.LocalServerAvailability
import snd.komelia.ui.heartbeat.ServerAvailabilityDialog
import snd.komelia.ui.heartbeat.ServerHeartbeatDialogs
import snd.komelia.ui.komf.KomfMainScreen
import snd.komelia.ui.login.LoginScreen
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.ConfigurePlatformTheme
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komelia.ui.platform.WindowSizeClass

private val vmFactory = MutableStateFlow<ViewModelFactory?>(null)

@Composable
fun MainView(
    dependencies: DependencyContainer?,
    windowWidth: WindowSizeClass,
    windowHeight: WindowSizeClass,
    platformType: PlatformType,
    keyEvents: SharedFlow<KeyEvent>,
    /** fork: the theme last used, read at start-up before the settings are ready (null: the default theme) */
    startupTheme: ThemeSettings? = null,
    /** fork: told the theme settings each time they're read or change, to keep [startupTheme]'s copy current */
    onThemeSettings: (ThemeSettings) -> Unit = {},
    /** fork: shown in place of the app: a file another app asked to have opened */
    fileToOpen: FileToOpen? = null,
    /** fork: the app just started itself again after a fault */
    startedAgain: Recovery? = null,
) {
    // the fork's themes are generated from the theme settings (mode, palette, accents); System follows the device
    var themeSettings by remember { mutableStateOf(startupTheme) }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getThemeSettings()?.collect {
            themeSettings = it
            onThemeSettings(it)
        }
    }
    var showFileDetails by remember { mutableStateOf(false) }
    var endlessScroll by remember { mutableStateOf(true) }
    var hideLibraryTools by remember { mutableStateOf(true) }
    var hideLocalEditTools by remember { mutableStateOf(false) }
    var seriesCountTotal by remember { mutableStateOf(false) }
    var alphabetStrip by remember { mutableStateOf(true) }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getSeriesCountTotal()?.collect { seriesCountTotal = it }
    }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getAlphabetStrip()?.collect { alphabetStrip = it }
    }
    var alphabetStripStyle by remember { mutableStateOf(AlphabetStripStyle.PILL) }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getAlphabetStripStyle()?.collect { alphabetStripStyle = it }
    }
    var showSearchTab by remember { mutableStateOf(false) }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getShowSearchTab()?.collect { showSearchTab = it }
    }
    var textSize by remember { mutableStateOf(TextSize.AUTO) }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getTextSize()?.collect { textSize = it }
    }
    // fork: card size as covers per row (Settings > Appearance > Card width), read by screenCardWidth()
    var cardSizing by remember { mutableStateOf<CardSizing?>(null) }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getCardSizing()?.collect { cardSizing = it }
    }
    // fork: text a little bigger on tablets (or the size chosen in Settings > Appearance)
    val headingFamily = headingFontFamily(themeSettings?.headingFont ?: HeadingFont.LITERATA)
    // fork: how round corners are, app-wide (Settings > Appearance > Corners)
    val corners = themeSettings?.interfaceCornerStyle ?: CornerStyle.ROUND
    val coverCorners = themeSettings?.coverCornerStyle ?: CornerStyle.ROUND
    val shapes = remember(corners) { appShapes(corners) }
    val typography = remember(textSize, platformType, windowWidth, headingFamily) {
        scaledTypography(textScale(textSize, platformType, windowWidth), headingFamily)
    }
    val pageLayout = remember(platformType, windowWidth, windowHeight) {
        pageLayout(platformType, windowWidth, windowHeight)
    }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getHideLibraryTools()?.collect { hideLibraryTools = it }
    }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getHideLocalEditTools()?.collect { hideLocalEditTools = it }
    }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getEndlessScroll()?.collect { endlessScroll = it }
    }
    LaunchedEffect(dependencies) {
        dependencies?.appRepositories?.settingsRepository?.getShowFileDetails()?.collect { showFileDetails = it }
    }
    val systemDark = isSystemInDarkTheme()
    val theme = remember(themeSettings, systemDark) {
        themeSettings?.let { ThemeBuilder.build(it, systemDark) } ?: Theme.DEFAULT
    }

    // fork: where cover badges sit and how they look (Settings > Appearance > Badges)
    val badgeStyle = themeSettings?.let { BadgeStyle(it) } ?: BadgeStyle()
    CompositionLocalProvider(
        LocalCornerStyle provides corners,
        LocalCoverCornerStyle provides coverCorners,
        LocalBadgeStyle provides badgeStyle,
        // fork: how series and book details look (Settings > Appearance)
        LocalDetailsLayout provides (themeSettings?.detailsLayout ?: DetailsLayout.PILLS),
    ) {
    MaterialTheme(colorScheme = theme.colorScheme, typography = typography, shapes = shapes) {
        ConfigurePlatformTheme(theme)
        val focusManager = LocalFocusManager.current
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { focusManager.clearFocus() }) }
        ) {
            if (dependencies == null) {
                // fork: the splash's bud carries on while the app sets itself up (was a spinner)
                Box(Modifier.fillMaxSize()) {
                    StartupMark(contentDescription = stringResource(Res.string.startup_waiting))
                    PlatformTitleBar { }
                }
                return@Surface
            }

            val viewModelFactory = vmFactory.collectAsState().value
            LaunchedEffect(Unit) {
                if (vmFactory.value == null) {
                    vmFactory.value = ViewModelFactory(dependencies, platformType)
                }
            }

            // fork: the start-up bud stays for the frame the screens take to be built (it was blank)
            if (viewModelFactory == null) {
                Box(Modifier.fillMaxSize()) {
                    StartupMark(contentDescription = stringResource(Res.string.startup_waiting))
                    PlatformTitleBar { }
                }
                return@Surface
            }

            val dataSourceGeneration = remember(dependencies) {
                val saved = dependencies.offlineDependencies?.savedServers
                val signedIn = if (saved == null) flowOf(emptySet())
                else combine(saved.all, saved.loaded) { all, loaded ->
                    if (loaded) all.filter { it.signedIn }.map { it.url }.toSet() else null
                }
                dataSourceGenerations(dependencies.komgaApi, signedIn)
            }.collectAsState(0).value
            // Back with nothing else to do (Home) keeps the app open. fork: composed BEFORE the screens: the handler
            // added last takes Back, and after the device turns everything is added again in composition order;
            // this one, after the screens, then took Back from the reader, which could no longer be left with Back
            BackPressHandler {}
            CompositionLocalProvider(
                LocalViewModelFactory provides viewModelFactory,
                LocalCardTurns provides rememberCardTurns(platformType),
                LocalNotifications provides dependencies.appNotifications,
                LocalKomgaEvents provides dependencies.komgaEvents.events,
                LocalKomfIntegration provides dependencies.appRepositories.komfSettingsRepository.getKomfEnabled(),
                LocalKomfMangaBakaIntegration provides dependencies.appRepositories.komfSettingsRepository
                    .getMangaBakaEnabled(),
                LocalKeyEvents provides keyEvents,
                LocalPlatform provides platformType,
                LocalLanguageChoice provides dependencies.languageChoice,
                LocalLanguageChanges provides (dependencies.languageChoice?.changes?.collectAsState()?.value ?: 0),
                LocalTheme provides theme,
                LocalShowFileDetails provides showFileDetails,
                LocalEndlessScroll provides endlessScroll,
                LocalHideLibraryTools provides hideLibraryTools,
                LocalHideLocalEditTools provides hideLocalEditTools,
                LocalSeriesCountTotal provides seriesCountTotal,
                LocalAlphabetStrip provides alphabetStrip,
                LocalAlphabetStripStyle provides alphabetStripStyle,
                LocalShowSearchTab provides showSearchTab,
                LocalPageLayout provides pageLayout,
                LocalCardSizing provides cardSizing,
                LocalDownloadedSeriesCounts provides viewModelFactory.getDownloadedSeriesCounts()?.counts,
                LocalDownloadingSeries provides viewModelFactory.getDownloadsTracker()?.activeSeries,
                LocalWindowState provides dependencies.windowState,
                LocalWindowWidth provides windowWidth,
                LocalWindowHeight provides windowHeight,
                LocalLibraries provides dependencies.komgaSharedState.libraries,
                LocalReloadEvents provides viewModelFactory.screenReloadEvents,
                LocalBookDownloadEvents provides dependencies.offlineDependencies?.bookDownloadEvents,
                LocalOfflineMode provides dependencies.isOffline,
                LocalKomgaState provides dependencies.komgaSharedState,
                LocalOfflineAvailable provides (dependencies.offlineDependencies != null),
                LocalFindDetailsAvailable provides (dependencies.findDetails != null),
                LocalServerAvailability provides viewModelFactory.getServerAvailability(),
                // fixed-key screens rebuild their view model when the data source switches. A counter, not the
                // api's identity: the offline api is one long-lived instance, so switching back to it would
                // otherwise hand screens their old (stale) view model again
                LocalDataSourceKey provides dataSourceGeneration,
                LocalBottomBarHeight provides remember { mutableIntStateOf(0) },
            ) {
                // before the pages, which show them
                PlaceNames.current = PlaceNames(
                    internalStorage = stringResource(Res.string.place_internal_storage),
                    removable = stringResource(Res.string.place_removable),
                    appStorage = stringResource(Res.string.place_app_storage),
                    library = stringResource(Res.string.place_local_library),
                    book = stringResource(Res.string.place_unnamed_book),
                )
                if (fileToOpen != null) OpenFileContent(fileToOpen)
                else MainContent(platformType, dependencies.komgaSharedState)

                val notifications = dependencies.appNotifications
                AppNotices(notifications)
                LaunchedEffect(startedAgain) { startedAgain?.let { notifications.sayStartedAgain(it) } }
                // fork: back in front (woken up, unlocked, switched back to): check the server right away
                val windowFocused = LocalWindowInfo.current.isWindowFocused
                LaunchedEffect(windowFocused) {
                    if (windowFocused) {
                        dependencies.serverHeartbeat?.wake()
                        dependencies.offlineDependencies?.serverConnections?.wake()
                        // files may have been put in, or taken from, the local libraries meanwhile
                        dependencies.offlineDependencies?.folderWatch?.wake()
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun MainContent(
    platformType: PlatformType,
    komgaSharedState: KomgaAuthenticationState
) {
    val loginScreen = remember(platformType) {
        when (platformType) {
            MOBILE, DESKTOP -> LoginScreen()
            WEB_KOMF -> KomfMainScreen()
        }
    }

    Navigator(
        screen = loginScreen,
        disposeBehavior = NavigatorDisposeBehavior(disposeNestedNavigators = false),
        onBackPressed = null
    ) { navigator ->
        var canProceed by remember { mutableStateOf(komgaSharedState.authenticationState.value == Loaded) }
        // FIXME this looks like a hack. Find a multiplatform way to handle this outside of composition?
        // variable to track if Android app was killed in background and later restored
        var wasInitializedBefore by rememberSaveable { mutableStateOf(false) }
        navigator.clearEvent()

        LaunchedEffect(Unit) {
            if (canProceed) return@LaunchedEffect

            // not really necessary since Voyager navigator doesn't dispose existing MainScreen when it's replaced with
            // LoginScreen
            // when LoginScreen replaces itself back to MainScreen, it's restored to old state
            // not sure if it's intended, do proper initialization here to avoid loading LoginScreen
            if (wasInitializedBefore) {
                komgaSharedState.tryReloadState()
            }

            val currentState = komgaSharedState.authenticationState.value
            when (currentState) {
                AuthenticationRequired -> navigator.replaceAll(loginScreen)
                Loaded -> {}
            }
            canProceed = true

            komgaSharedState.authenticationState.collect {
                wasInitializedBefore = when (it) {
                    AuthenticationRequired -> false
                    Loaded -> true
                }
            }
        }

        val viewModelFactory = LocalViewModelFactory.current
        val knownServers = remember { viewModelFactory.getSignedInServers() }.collectAsState(emptyList()).value
        val signInAgain: (OfflineMediaServer?) -> Unit = { server ->
            val shown = komgaSharedState.serverUrl.value
            komgaSharedState.leaveForSignIn()
            navigator.replaceAll(
                LoginScreen(addingServer = true, signInTo = server ?: knownServers.firstOrNull { it.url == shown })
            )
        }
        // fork: the bud's state for the screens opened over the main screen (Settings on phones)
        val rootBud = remember { RootBudStatus() }
        if (canProceed) {
            CompositionLocalProvider(LocalSignInAgain provides signInAgain, LocalRootBudStatus provides rootBud) {
                Box(Modifier.fillMaxSize()) {
                    CurrentScreen()
                    RootStatusMessage(rootBud, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
                }
            }
        } else {
            // fork: the start-up bud stays while the sign-in is looked at (it was blank for a moment)
            StartupMark(contentDescription = stringResource(Res.string.startup_waiting))
        }

        val heartbeatState = remember { viewModelFactory.getServerHeartbeatState() }
        if (heartbeatState != null) ServerHeartbeatDialogs(heartbeatState, navigator)
        ServerAvailabilityDialog(viewModelFactory.getServerAvailability(), heartbeatState, navigator)
        // fork: a download waiting for Wi-Fi says so, with a way to the setting
        val wifiOnlySources = remember { viewModelFactory.getWifiOnlyNoticeSources() }
        if (wifiOnlySources != null) {
            WifiOnlyDownloadNotice(
                downloadEvents = wifiOnlySources.first,
                wifiOnly = wifiOnlySources.second,
                onOpenSetting = {
                    SettingsHighlight.wifiOnly = true
                    navigator.push(MobileSettingsScreen(initialSection = SettingsSection.OFFLINE))
                },
            )
        }
        // start recording downloads for the Downloads screen right away (each is made on first use)
        LaunchedEffect(Unit) {
            viewModelFactory.getDownloadsTracker()
            viewModelFactory.getKeepNextDownloader()
        }
    }

}
