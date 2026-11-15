// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import snd.komelia.ui.library.LocalSelectLibrary
import snd.komelia.ui.library.LibraryKinds
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komelia.ui.topbar.ReconnectingBanner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.LocalLibrary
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_search
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.navbar_settings
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.library.LocalOpenLibrariesMenu
import snd.komelia.ui.library.LocalHomeLibrary
import snd.komelia.ui.library.LocalSelectHomeLibrary
import snd.komelia.ui.library.LocalLibraryButtonHomeOnly
import androidx.compose.runtime.remember
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.search.SearchScreen
import snd.komelia.ui.series.seriesScreen
import snd.komelia.ui.settings.MobileSettingsScreen
import snd.komelia.ui.settings.SettingsScreen
import snd.komelia.ui.topbar.AppBar
import snd.komelia.ui.topbar.LibrariesNavBarContent
import snd.komelia.ui.topbar.NavBarContent
import snd.komelia.ui.topbar.OfflineBanner
import snd.komelia.ui.topbar.ServerDownBanner

class MainScreen(
    private val defaultScreen: Screen = HomeScreen()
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
            val homeLibraryId = remember(homeStored, allLibraries) { vm.existingLibrary(homeStored, allLibraries) }
            val homeOnly = vm.libraryButtonHomeOnly.collectAsState().value
            // Browse's hamburger opens the libraries drawer to pick the library
            CompositionLocalProvider(
                LocalOpenLibrariesMenu provides { menuScope.launch { vm.toggleNavBar() } },
                // Browse's library dropdown: same as picking a library in the drawer
                LocalSelectLibrary provides { id ->
                    vm.selectBrowseLibrary(id)
                    navigator.replaceAll(LibraryScreen(id))
                },
                // fork: Home has its own library; unless "Separate library selectors" is on, Browse follows it
                LocalHomeLibrary provides homeLibraryId,
                LocalSelectHomeLibrary provides { id -> vm.selectHomeLibrary(id) },
                LocalLibraryButtonHomeOnly provides homeOnly,
                LocalLibraryKinds provides LibraryKinds(
                    localIds = vm.localLibraryIds.collectAsState().value,
                    service = vm.localLibraries,
                    addInMenu = vm.addLocalLibraryInMenu.collectAsState().value,
                ),
            ) {
                // the stored library choices are read first, so Home loads once and for the right library
                if (vm.libraryChoiceLoaded.collectAsState().value) {
                    when (platform) {
                        MOBILE -> MobileLayout(navigator, vm)
                        DESKTOP, WEB_KOMF -> DesktopLayout(navigator, vm)
                    }
                }
            }
            // "Separate library selectors" switched off, or Home's library changed, while Browse is open
            LaunchedEffect(homeOnly, homeLibraryId) {
                val browse = navigator.lastItem as? LibraryScreen
                if (homeOnly && browse != null && browse.libraryId != homeLibraryId) {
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
                FULL -> vm.navBarState.snapTo(Open)
                else -> vm.navBarState.snapTo(Closed)
            }
        }
        Column {
            AppBar(
                onMenuButtonPress = { vm.toggleNavBar() },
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
                isCheckingServer = vm.isCheckingServer.collectAsState().value,
                serverReachable = vm.serverReachable.collectAsState().value,
                onGoOnline = vm::goOnline,
                serverDown = vm.serverDown.collectAsState().value,
                reconnecting = vm.reconnecting.collectAsState().value,
                canGoOffline = vm.canGoOffline.collectAsState().value,
                showingDownloads = vm.showingDownloads.collectAsState().value,
                onGoOffline = vm::showOfflineOffer,
            )

            when (width) {
                FULL -> Row {
                    if (vm.navBarState.targetValue == Open) NavBar(vm, navigator, width)
                    CurrentScreen()
                }

                else -> ModalNavigationDrawer(
                    drawerState = vm.navBarState,
                    drawerContent = { NavBar(vm, navigator, width) },
                    content = { CurrentScreen() }
                )
            }
        }
    }

    @Composable
    private fun MobileLayout(
        navigator: Navigator,
        vm: MainScreenViewModel
    ) {
        val coroutineScope = rememberCoroutineScope()
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            bottomBar = {
                Column {
                    // the top bar isn't shown on mobile, so the manual "Go online" action lives here
                    if (vm.isOffline.collectAsState().value) {
                        OfflineBanner(
                            isChecking = vm.isCheckingServer.collectAsState().value,
                            serverReachable = vm.serverReachable.collectAsState().value,
                            onGoOnline = vm::goOnline,
                        )
                    } else if (vm.reconnecting.collectAsState().value) {
                        ReconnectingBanner(
                            switchesToDownloads = vm.canGoOffline.collectAsState().value &&
                                    vm.autoOffline.collectAsState().value
                        )
                    } else if (vm.serverDown.collectAsState().value) {
                        ServerDownBanner(
                            canGoOffline = vm.canGoOffline.collectAsState().value,
                            showingDownloads = vm.showingDownloads.collectAsState().value,
                            onGoOffline = vm::showOfflineOffer,
                        )
                    }
                    BottomNavigationBar(
                        navigator = navigator,
                        vm = vm,
                        modifier = Modifier
                    )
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
                        CurrentScreen()
                    }
                }
            )
        }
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
                    // Browse: series and issues across libraries; the library is picked from its hamburger
                    CompactNavButton(
                        text = stringResource(Res.string.navbar_browse),
                        icon = Icons.Default.CollectionsBookmark,
                        onClick = { if (navigator.lastItem !is LibraryScreen) navigator.replaceAll(vm.browseScreen()) },
                        isSelected = navigator.lastItem is LibraryScreen,
                        modifier = Modifier.weight(1f)
                    )

                    CompactNavButton(
                        text = stringResource(Res.string.navbar_home),
                        icon = Icons.Default.Home,
                        onClick = { navigator.replaceAll(HomeScreen()) },
                        isSelected = navigator.lastItem is HomeScreen,
                        modifier = Modifier.weight(1f)
                    )


                    // fork: Browse has its own search box, so this button is a setting (off by default)
                    if (LocalShowSearchTab.current) {
                        CompactNavButton(
                            text = stringResource(Res.string.navbar_search),
                            icon = Icons.Default.Search,
                            onClick = { navigator.push(SearchScreen(null)) },
                            isSelected = navigator.lastItem is SearchScreen,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    CompactNavButton(
                        text = stringResource(Res.string.navbar_settings),
                        icon = Icons.Default.Settings,
                        onClick = { navigator.parent!!.push(MobileSettingsScreen()) },
                        isSelected = navigator.lastItem is SettingsScreen,
                        modifier = Modifier.weight(1f)
                    )

                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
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
            onHomeClick = {
                navigator.replaceAll(HomeScreen())
                if (width != FULL) coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },
            onLibrariesClick = {
                navigator.replaceAll(vm.browseScreen())
                if (width != FULL) coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },

            onLibraryClick = {
                vm.selectBrowseLibrary(it)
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
                vm.selectBrowseLibrary(it)
                navigator.replaceAll(LibraryScreen(it))
                coroutineScope.launch { vm.navBarState.snapTo(Closed) }
            },
        )
    }
}
