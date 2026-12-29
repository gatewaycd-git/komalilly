// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import snd.komelia.offline.server.ServerConnection
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.common.components.BudStatus
import snd.komelia.ui.common.components.StatusBud
import snd.komelia.ui.LocalKeyEvents
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.color.view.Tooltip
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.search.SearchBar
import snd.komelia.ui.search.SearchResults
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_full_screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_leave_full_screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_refresh
import org.jetbrains.compose.resources.stringResource

@Composable
fun AppBar(
    onMenuButtonPress: suspend () -> Unit,
    /** fork: the sidebar is slid away, and what there is to say about the servers while it is */
    sidebarHidden: Boolean,
    serverTroubles: Map<String, ServerConnection.Trouble>,
    query: String,
    onQueryChange: (String) -> Unit,
    isLoading: Boolean,
    onSearchAllClick: (String) -> Unit,
    searchResults: SearchResults,
    libraryById: (KomgaLibraryId) -> KomgaLibrary?,
    onBookClick: (KomeliaBook) -> Unit,
    onSeriesClick: (KomeliaSeries) -> Unit,
    onRefreshClick: () -> Unit,
    notificationsState: NotificationsState,
    isOffline: Boolean,
    /** fork: offline with a Komga server to go back to (not with only local libraries) */
    showGoOnline: Boolean = isOffline,
    isCheckingServer: Boolean,
    serverReachable: Boolean?,
    /** fork: the latest Go online found the server still not answering */
    stillUnreachable: Boolean = false,
    onGoOnline: () -> Unit,
    /** fork: the servers' state for the bud and its marks (the retrying and server-down chips before) */
    budStatus: BudStatus?,
    /** fork: a page under the bar is refreshing: the bar's bud breathes for it */
    pageRefreshing: Boolean = false,
) {
    PlatformTitleBar {
        val coroutineScope = rememberCoroutineScope()

        SidebarButton(
            hidden = sidebarHidden,
            troubles = serverTroubles,
            onClick = { coroutineScope.launch { onMenuButtonPress() } },
            modifier = Modifier.align(Alignment.Start),
        )

        val navigator = LocalNavigator.currentOrThrow
        IconButton(
            modifier = Modifier.align(Alignment.Start),
            onClick = { navigator.pop() },
            enabled = navigator.canPop
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.button_back))
        }
        val reloadableScreen = remember(navigator.lastItem) { navigator.lastItem as? ReloadableScreen }
        RefreshIndicator(
            onClick = onRefreshClick,
            enabled = reloadableScreen != null,
            modifier = Modifier.align(Alignment.Start),
        )
        DownloadsPopupIcon(notificationsState, Modifier.align(Alignment.Start))

        val searchBarModifier = when (LocalWindowWidth.current) {
            FULL -> Modifier.align(Alignment.CenterHorizontally).width(600.dp)
            else -> Modifier.align(Alignment.Start).width(300.dp)
        }

        SearchBar(
            modifier = searchBarModifier,
            searchResults = searchResults,
            query = query,
            onQueryChange = onQueryChange,
            isLoading = isLoading,
            onSearchAllClick = onSearchAllClick,
            libraryById = libraryById,
            onBookClick = onBookClick,
            onSeriesClick = onSeriesClick
        )


        val windowState = LocalWindowState.current
        val isFullscreen = windowState.isFullscreen.collectAsState(false)
        // fork (the user, 24 Dec): on a computer the way in is here too, not only the way out
        if (isFullscreen.value || LocalPlatform.current == PlatformType.DESKTOP) {
            FullScreenButton(
                isFullScreen = isFullscreen.value,
                onClick = { windowState.setFullscreen(!isFullscreen.value) },
                modifier = Modifier.align(Alignment.End),
            )
        }

        // fork: the bud and its marks, at the bar's right end as on the pages under the top level (the user, 5 Dec)
        StatusBud(
            status = budStatus,
            refreshing = pageRefreshing,
            besideMenu = true,
            modifier = Modifier.align(Alignment.End).padding(end = 6.dp),
        )
        if (showGoOnline) {
            GoOnlineButton(
                isChecking = isCheckingServer,
                serverReachable = serverReachable,
                onClick = onGoOnline,
                modifier = Modifier.align(Alignment.End).padding(end = 10.dp),
            )
            if (stillUnreachable) StillUnreachableText(Modifier.align(Alignment.End).padding(end = 14.dp))
        }
    }
}


@Composable
private fun FullScreenButton(isFullScreen: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val name = stringResource(
        if (isFullScreen) Res.string.button_leave_full_screen else Res.string.button_full_screen
    )
    Box(modifier) {
        Tooltip(if (isFullScreen) "$name (Esc)" else "$name (F11)") {
            IconButton(onClick = onClick) {
                Icon(if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, name)
            }
        }
    }
}

@Composable
private fun RefreshIndicator(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier
) {
    val keyEvents = LocalKeyEvents.current
    var isClicked by remember { mutableStateOf(false) }
    LaunchedEffect(isClicked) {
        if (isClicked) {
            delay(500)
            isClicked = false
        }
    }

    LaunchedEffect(Unit) {
        keyEvents.collect {
            if (it.key == Key.F5 && it.type == KeyEventType.KeyUp) {
                onClick()
                isClicked = true
            }
        }
    }

    IconButton(
        onClick = {
            onClick()
            isClicked = true
        },
        enabled = enabled,
        modifier = modifier
    ) {
        Crossfade(
            targetState = isClicked,
            animationSpec = tween(durationMillis = 200)
        ) { refreshing ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(17.dp)
                    )
                } else {
                    Icon(Icons.Default.Refresh, stringResource(Res.string.button_refresh))
                }
            }
        }
    }
}