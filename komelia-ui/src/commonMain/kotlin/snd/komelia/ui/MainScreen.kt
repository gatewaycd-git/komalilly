// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import snd.komelia.ui.library.LocalOpenLibrarySetup
import snd.komelia.ui.heartbeat.FolderKind
import snd.komelia.ui.settings.hub.SettingsSection
import snd.komelia.ui.login.FadeInFromBud
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_waiting
import snd.komelia.ui.common.components.StartupMark
import snd.komelia.ui.common.components.BudStatus
import snd.komelia.ui.common.components.LocalBudStatus
import snd.komelia.ui.common.components.LocalPagesWork
import snd.komelia.ui.common.components.LocalRootBudStatus
import snd.komelia.ui.common.components.PagesWork
import snd.komelia.ui.common.components.StatusMessage
import snd.komelia.ui.library.LocalSelectLibraries
import snd.komelia.ui.library.libraryScreen
import snd.komelia.ui.library.LibraryKinds
import snd.komelia.ui.library.LocalLibraryKinds
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import snd.komelia.ui.LocalWindowHeight
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue.Closed
import androidx.compose.material3.DrawerValue.Open
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_browse
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_home
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_search
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_settings
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.library.LocalOpenLibrariesMenu
import snd.komelia.ui.library.LocalHomeLibraries
import snd.komelia.ui.library.LocalSelectHomeLibraries
import snd.komelia.ui.library.LocalLibraryMenuActions
import androidx.compose.runtime.remember
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.platform.mouseNavigation
import snd.komelia.ui.search.SearchScreen
import snd.komelia.ui.series.seriesScreen
import snd.komelia.ui.settings.MobileSettingsScreen
import snd.komelia.ui.settings.SettingsScreen
import snd.komelia.ui.topbar.AppBar
import snd.komelia.ui.topbar.LibrariesNavBarContent
import snd.komelia.ui.topbar.NavBarContent
import snd.komelia.ui.topbar.OfflineBanner
import snd.komelia.ui.topbar.SidebarState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.flow.first

class MainScreen(
    internal val defaultScreen: Screen = HomeScreen()
) : Screen {

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val platform = LocalPlatform.current

        Navigator(
            screen = defaultScreen,
            onBackPressed = null,
        ) { navigator ->

            val vm = rememberScreenModel { viewModelFactory.getNavigationViewModel() }
            val menuScope = rememberCoroutineScope()
            val homeStored = vm.homeLibrary.collectAsState().value
            val allLibraries = vm.libraries.collectAsState().value
            val homeLibraries = remember(homeStored, allLibraries) { vm.existingLibraries(homeStored, allLibraries) }
            val homeOnly = vm.libraryButtonHomeOnly.collectAsState().value
            // Browse's hamburger opens the libraries drawer to pick the library
            CompositionLocalProvider(
                LocalOpenLibrariesMenu provides { menuScope.launch { vm.toggleNavBar() } },
                // Browse's library dropdown: same as picking a library in the drawer
                LocalSelectLibraries provides { ids ->
                    vm.selectBrowseLibraries(ids)
                    navigator.replaceAll(libraryScreen(ids))
                },
                // fork: Home has its own library; unless "Separate library selectors" is on, Browse follows it
                LocalHomeLibraries provides homeLibraries,
                LocalSelectHomeLibraries provides { ids -> vm.selectHomeLibraries(ids) },
                // fork: Home's and Browse's library buttons offer the same library actions
                LocalLibraryMenuActions provides remember(vm) { vm.getLibraryActions() },
                // fork: Home and Browse without a library lead there
                LocalOpenLibrarySetup provides { openSettings(SettingsSection.ACCOUNT, navigator, platform == MOBILE) },
                LocalLibraryKinds provides LibraryKinds(
                    localIds = vm.localLibraryIds.collectAsState().value,
                    service = vm.localLibraries,
                    addInMenu = vm.addLocalLibraryInMenu.collectAsState().value,
                    localLooks = vm.localLooks.collectAsState().value,
                    server = vm.currentServer.collectAsState().value,
                    serverUrl = vm.serverUrl.collectAsState().value,
                    otherServers = vm.otherServers.collectAsState().value,
                    troubles = vm.serverTroubles.collectAsState().value,
                    chooseSeveral = vm.chooseSeveral.collectAsState().value,
                    onChooseSeveral = vm::setChooseSeveral,
                    servers = vm.signedInServers.collectAsState().value,
                    admins = vm.adminServers.collectAsState().value,
                    onAskAgain = vm.askServersAgain,
                    collectionServers = vm.collectionServers.collectAsState().value,
                    readListServers = vm.readListServers.collectAsState().value,
                    nothingHere = vm.nothingHere.collectAsState().value,
                ),
            ) {
                // the stored library choices are read first, so Home loads once and for the right library
                if (vm.libraryChoiceLoaded.collectAsState().value) {
                    // fork: Home fades in over the start-up bud (it replaced it in one frame)
                    FadeInFromBud {
                        when (platform) {
                            MOBILE -> MobileLayout(navigator, vm)
                            DESKTOP -> DesktopLayout(navigator, vm)
                        }
                    }
                } else {
                    // fork: the start-up bud stays while they're read (a second on a cold start; it was blank)
                    StartupMark(contentDescription = stringResource(Res.string.startup_waiting))
                }
            }
            // "Separate library selectors" switched off, or Home's library changed, while Browse is open
            LaunchedEffect(homeOnly, homeLibraries) {
                val browse = navigator.lastItem as? LibraryScreen
                if (homeOnly && browse != null && browse.libraryIds != homeLibraries) {
                    navigator.replaceAll(vm.browseScreen())
                }
            }
            LaunchedEffect(Unit) {
                vm.initialize(navigator)
            }

            val keyEvents: SharedFlow<KeyEvent> = LocalKeyEvents.current
            LaunchedEffect(Unit) {
                keyEvents.collect { event ->
                    if (event.type == KeyUp && event.key == Key.DirectionLeft && event.isAltPressed) {
                        navigator.pop()
                    }

                }
            }
        }
    }

    @Composable
    private fun DesktopLayout(
        navigator: Navigator,
        vm: MainScreenViewModel
    ) {
        val width = LocalWindowWidth.current
        LaunchedEffect(width) {
            when (width) {
                // fork: as it was left; a narrow window starts without it
                FULL -> vm.navBarState.snapTo(if (vm.sidebarOpen.first()) Open else Closed)
                else -> vm.navBarState.snapTo(Closed)
            }
        }
        val toggleSidebar: suspend () -> Unit = {
            if (width == FULL) {
                val open = vm.navBarState.targetValue != Open
                vm.setSidebarOpen(open)
                vm.navBarState.snapTo(if (open) Open else Closed)
            } else vm.toggleNavBar()
        }
        // fork: on the desktop the bud is the top bar's alone (the pages' headers don't get it: one bud, one card)
        val budStatus = rememberBudStatus(vm, navigator, mobile = false)
        val pagesWork = remember { PagesWork() }
        val page: @Composable () -> Unit = {
            CompositionLocalProvider(LocalPagesWork provides pagesWork) { CurrentScreen() }
        }
        LaunchedEffect(navigator) { snapshotFlow { navigator.items }.collect { vm.pageHistory.seen(it) } }
        val history = vm.pageHistory
        val goBack: () -> Unit = remember(navigator) { { history.back()?.let(navigator::replaceAll) } }
        val goForward: () -> Unit = remember(navigator) { { history.forward()?.let(navigator::replaceAll) } }
        val keyEvents = LocalKeyEvents.current
        LaunchedEffect(width) {
            keyEvents.collect { event ->
                if (event.type == KeyUp && event.key == Key.B && event.isCtrlPressed) toggleSidebar()
            }
        }
        Box(Modifier.fillMaxSize().mouseNavigation(onBack = goBack, onForward = goForward)) {
            Column {
                AppBar(
                    onMenuButtonPress = toggleSidebar,
                    sidebarHidden = vm.navBarState.targetValue != Open,
                    serverTroubles = vm.sidebarTroubles.collectAsState().value,
                    query = vm.searchBarState.currentQuery(),
                    onQueryChange = vm.searchBarState::onQueryChange,
                    isLoading = vm.searchBarState.isLoading,
                    onSearchAllClick = {
                        if (navigator.lastItem is SearchScreen) navigator.replace(SearchScreen(it))
                        else navigator.push(SearchScreen(it))
                    },
                    searchResults = vm.searchBarState.searchResults(),
                    libraryById = vm.searchBarState::getLibraryById,
                    onBookClick = { navigator.replaceAll(bookScreen(it)) },
                    onSeriesClick = {
                        navigator.replaceAll(seriesScreen(it))
                    },
                    onRefreshClick = vm::onScreenReload,
                    notificationsState = vm.notificationsState,
                    isOffline = vm.isOffline.collectAsState().value,
                    showGoOnline = vm.showGoOnline.collectAsState().value,
                    isCheckingServer = vm.isCheckingServer.collectAsState().value,
                    serverReachable = vm.serverReachable.collectAsState().value,
                    stillUnreachable = vm.stillUnreachable.collectAsState().value,
                    onGoOnline = vm::goOnline,
                    budStatus = budStatus,
                    pageRefreshing = pagesWork.isUnderWay,
                )

                when (width) {
                    FULL -> Row {
                        AnimatedVisibility(
                            visible = vm.navBarState.targetValue == Open,
                            enter = expandHorizontally(expandFrom = Alignment.End),
                            exit = shrinkHorizontally(shrinkTowards = Alignment.End),
                        ) { NavBar(vm, navigator, width) }
                        page()
                    }

                    else -> ModalNavigationDrawer(
                        drawerState = vm.navBarState,
                        drawerContent = { NavBar(vm, navigator, width) },
                        content = page,
                    )
                }
            }
            // fork: the message for a server decided unreachable, at the bottom of the window
            StatusMessage(budStatus, Modifier.align(Alignment.BottomCenter))
        }
    }

    @Composable
    private fun MobileLayout(
        navigator: Navigator,
        vm: MainScreenViewModel
    ) {
        // fork: in a short window (a phone on its side) the buttons go down the left edge as a rail; along the
        // bottom they took a fifth of the height and left a strip one cover tall
        val railNavigation = LocalWindowHeight.current == COMPACT
        val budStatus = rememberBudStatus(vm, navigator, mobile = true)
        // fork: left at the root for the screens opened over this one (Settings), which have their own bud
        val rootBud = LocalRootBudStatus.current
        LaunchedEffect(budStatus, rootBud) { rootBud?.status = budStatus }
        // fork: the short messages (AppNotices) stay above the bar
        val barHeight = LocalBottomBarHeight.current
        DisposableEffect(Unit) { onDispose { barHeight.intValue = 0 } }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            bottomBar = {
                Column(Modifier.onSizeChanged { barHeight.intValue = it.height }) {
                    // the top bar isn't shown on mobile, so the manual "Go online" action lives here
                    // fork: the servers' state is the bud's (marks on every top bar, a message once decided); only
                    // offline mode, the user's own choice, keeps its bar with Go online
                    if (vm.isOffline.collectAsState().value && vm.showGoOnline.collectAsState().value) OfflineBanner(
                        isChecking = vm.isCheckingServer.collectAsState().value,
                        serverReachable = vm.serverReachable.collectAsState().value,
                        stillUnreachable = vm.stillUnreachable.collectAsState().value,
                        onGoOnline = vm::goOnline,
                    )
                    if (railNavigation) {
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
                    } else {
                        BottomNavigationBar(
                            navigator = navigator,
                            vm = vm,
                            modifier = Modifier
                        )
                    }
                }
            },
        ) { paddingValues ->
            val layoutDirection = LocalLayoutDirection.current

            ModalNavigationDrawer(
                drawerState = vm.navBarState,
                // fork: the library is picked from the pill in Home's and Browse's header; no swipe-in drawer
                gesturesEnabled = false,
                drawerContent = {
                    LibrariesNavBar(
                        modifier = Modifier.padding(
                            start = paddingValues.calculateStartPadding(layoutDirection),
                            end = paddingValues.calculateEndPadding(layoutDirection),
                            top = paddingValues.calculateTopPadding(),
                            bottom = paddingValues.calculateBottomPadding(),
                        ).consumeWindowInsets(paddingValues),
                        vm = vm,
                        navigator = navigator
                    )
                },
                content = {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(
                                start = paddingValues.calculateStartPadding(layoutDirection),
                                end = paddingValues.calculateEndPadding(layoutDirection),
                                top = paddingValues.calculateTopPadding(),
                                bottom = paddingValues.calculateBottomPadding(),
                            )
                            .consumeWindowInsets(paddingValues)
                    ) {
                        CompositionLocalProvider(LocalBudStatus provides budStatus) {
                            Row {
                                if (railNavigation) SideNavigationRail(navigator, vm)
                                Box(Modifier.weight(1f)) { CurrentScreen() }
                            }
                        }
                        StatusMessage(budStatus, Modifier.align(Alignment.BottomCenter))
                    }
                }
            )
        }
    }

    /** fork: the servers' state for the bud on every top bar, and what its card can do about it. */
    @Composable
    private fun rememberBudStatus(vm: MainScreenViewModel, navigator: Navigator, mobile: Boolean) = remember(vm) {
        BudStatus(
            marks = vm.serverMarks,
            showingDownloads = vm.showingDownloads,
            canGoOffline = vm.canGoOffline,
            tryNow = vm.askServersAgain,
            signIn = vm::signInAgainTo,
            goOffline = vm::showOfflineOffer,
            startupOffline = vm.startupOfflineMark,
            startupOfflineSaid = vm::startupOfflineAnnounced,
            offline = vm.isOffline,
            canGoOnline = vm.showGoOnline,
            goOnline = { vm.goOnline() },
            folderSettings = { kind -> openFolderSettings(kind, navigator, mobile) },
            missingDownloads = vm.missingDownloads,
            chooseAgain = vm::chooseFolderAgain,
        )
    }

    /** Where a missing folder can be chosen again: a library's in Accounts & libraries, the downloads' in Offline. */
    private fun openFolderSettings(kind: FolderKind, navigator: Navigator, mobile: Boolean) {
        val section = when (kind) {
            FolderKind.LOCAL_LIBRARY -> SettingsSection.ACCOUNT
            FolderKind.DOWNLOADS, FolderKind.DOWNLOADED_BOOKS -> SettingsSection.OFFLINE
        }
        openSettings(section, navigator, mobile)
    }

    /** Settings at [section]: its tab on phones and tablets, over the app on the desktop. */
    private fun openSettings(section: SettingsSection, navigator: Navigator, mobile: Boolean) {
        if (mobile) navigator.replaceAll(MobileSettingsScreen(initialSection = section))
        else navigator.parent?.push(SettingsScreen(initialSection = section))
    }

    @Composable
    private fun BottomNavigationBar(
        navigator: Navigator,
        vm: MainScreenViewModel,
        modifier: Modifier
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column {
                HorizontalDivider()
                Row(
                    modifier = modifier,
                    horizontalArrangement = Arrangement.Center
                ) {
                    navItems(navigator, vm).forEach { item ->
                        CompactNavButton(item.text, item.icon, item.onClick, item.isSelected, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
            }
        }
    }

    private class NavItem(
        val text: String,
        val icon: ImageVector,
        val onClick: () -> Unit,
        val isSelected: Boolean,
    )

    /** The main buttons, the same along the bottom and in the side rail. */
    @Composable
    private fun navItems(navigator: Navigator, vm: MainScreenViewModel): List<NavItem> = buildList {
        // Browse: series and issues across libraries; the library is picked from its hamburger
        add(
            NavItem(
                text = stringResource(Res.string.navbar_browse),
                icon = Icons.Default.CollectionsBookmark,
                // fork: also from a Browse opened on top of a series or book (a pill, a genre...): the bottom bar's
                // Browse is always the one that follows Home, without that page's filter
                onClick = {
                    val rootBrowse = navigator.lastItem is LibraryScreen && !navigator.canPop
                    if (!rootBrowse) navigator.replaceAll(vm.browseScreen())
                },
                isSelected = navigator.lastItem is LibraryScreen,
            )
        )
        add(
            NavItem(
                text = stringResource(Res.string.navbar_home),
                icon = Icons.Default.Home,
                onClick = { navigator.replaceAll(HomeScreen()) },
                isSelected = navigator.lastItem is HomeScreen,
            )
        )
        // fork: Browse has its own search box, so this button is a setting (off by default)
        if (LocalShowSearchTab.current) {
            add(
                NavItem(
                    text = stringResource(Res.string.navbar_search),
                    icon = Icons.Default.Search,
                    onClick = { navigator.push(SearchScreen(null)) },
                    isSelected = navigator.lastItem is SearchScreen,
                )
            )
        }
        add(
            NavItem(
                text = stringResource(Res.string.navbar_settings),
                icon = Icons.Default.Settings,
                // fork (10 Dec): a tab like Home and Browse, opened inside the app with the bottom bar still there
                // (it used to cover the whole app, with only a back arrow out); its pages open on top as Home's do
                onClick = {
                    val rootSettings = navigator.lastItem is MobileSettingsScreen && !navigator.canPop
                    if (!rootSettings) navigator.replaceAll(MobileSettingsScreen())
                },
                isSelected = navigator.lastItem is SettingsScreen || navigator.lastItem is MobileSettingsScreen,
            )
        )
    }

    /** fork: the main buttons down the left edge, for short windows. */
    @Composable
    private fun SideNavigationRail(navigator: Navigator, vm: MainScreenViewModel) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(80.dp)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start)),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    navItems(navigator, vm).forEach { item ->
                        CompactNavButton(item.text, item.icon, item.onClick, item.isSelected, Modifier.fillMaxWidth())
                    }
                }
                VerticalDivider()
            }
        }
    }

    @Composable
    private fun CompactNavButton(
        text: String,
        icon: ImageVector,
        onClick: () -> Unit,
        isSelected: Boolean,
        modifier: Modifier
    ) {
        Surface(
            modifier = modifier,
            contentColor =
                if (isSelected) MaterialTheme.colorScheme.secondary
                else contentColorFor(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .clickable { onClick() }
                    .cursorForHand()
                    .padding(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, null)
                Text(text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }


    @Composable
    private fun NavBar(
        vm: MainScreenViewModel,
        navigator: Navigator,
        width: WindowSizeClass
    ) {
        val coroutineScope = rememberCoroutineScope()
        NavBarContent(
            currentScreen = navigator.lastItem,
            libraries = vm.libraries.collectAsState().value,
            libraryActions = vm.getLibraryActions(),
            sidebar = SidebarState(
                troubles = vm.sidebarTroubles.collectAsState().value,
                folded = vm.sidebarFolded.collectAsState().value,
                onFold = vm::toggleSidebarFold,
                onTryAgain = vm.askServersAgain,
                onSignIn = vm::signInAgainTo,
            ),
            onHomeClick = {
                navigator.replaceAll(HomeScreen())
                if (width != FULL) coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },
            onLibrariesClick = {
                navigator.replaceAll(vm.browseScreen())
                if (width != FULL) coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },

            onLibraryClick = {
                vm.selectBrowseLibraries(listOfNotNull(it))
                navigator.replaceAll(LibraryScreen(it))
                if (width != FULL) coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },
            onSettingsClick = { navigator.parent!!.push(SettingsScreen()) },
            taskQueueStatus = vm.komgaTaskQueueStatus.collectAsState().value
        )
    }

    @Composable
    private fun LibrariesNavBar(
        modifier: Modifier,
        vm: MainScreenViewModel,
        navigator: Navigator,
    ) {
        val coroutineScope = rememberCoroutineScope()
        LibrariesNavBarContent(
            modifier = modifier,
            currentScreen = navigator.lastItem,
            libraries = vm.libraries.collectAsState().value,
            libraryActions = vm.getLibraryActions(),
            onLibrariesClick = {
                navigator.replaceAll(vm.browseScreen())
                coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },

            onLibraryClick = {
                vm.selectBrowseLibraries(listOfNotNull(it))
                navigator.replaceAll(LibraryScreen(it))
                coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },
        )
    }
}
