// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.ScrollState
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.hub.LocalSettingsInPane
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komelia.ui.platform.VerticalScrollbar

/** The scroll position of the settings page around the content, so a page that swaps its own sub-pages
 *  (Appearance > Palette) can bring the main page back to where it was. */
val LocalSettingsScroll = compositionLocalOf<ScrollState?> { null }

@Composable
fun SettingsScreenContainer(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val platform = LocalPlatform.current
    when {
        // fork: a section shown in the right-hand pane of the tablet Settings
        platform == MOBILE && LocalSettingsInPane.current -> PaneContainer(title, content)
        platform == MOBILE -> MobileContainer(title, content)
        else -> DesktopContainer(title, content)
    }
}

/** A Settings section in the tablet's right-hand pane: back arrow only on pages opened from the section. */
@Composable
private fun PaneContainer(title: String, content: @Composable ColumnScope.() -> Unit) {
    val navigator = LocalNavigator.currentOrThrow
    val paneScroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 12.dp),
        ) {
            if (navigator.canPop) IconButton(onClick = { navigator.pop() }) {
                Icon(Icons.AutoMirrored.Default.ArrowBack, null)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 10.dp))
        }
        Column(
            modifier = Modifier.weight(1f, false).imePadding().verticalScroll(paneScroll)
                .padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 1400.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalSettingsScroll provides paneScroll) { content() }
        }
    }
    if (navigator.canPop) BackPressHandler { navigator.pop() }
}

@Composable
private fun MobileContainer(title: String, content: @Composable ColumnScope.() -> Unit) {
    val navigator = LocalNavigator.currentOrThrow
    val mobileScroll = rememberScrollState()
    Column(Modifier.padding()) {
        PlatformTitleBar()
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { navigator.pop() }) {
                Icon(Icons.AutoMirrored.Default.ArrowBack, null)
            }

            Text(title, style = MaterialTheme.typography.titleLarge)
        }

        HorizontalDivider()

        Column(
            modifier = Modifier.weight(1f, false).imePadding().verticalScroll(mobileScroll).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalSettingsScroll provides mobileScroll) { content() }
        }

        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
    }
    BackPressHandler { navigator.pop() }
}

@Composable
private fun DesktopContainer(title: String, content: @Composable ColumnScope.() -> Unit) {
    val scrollState = rememberScrollState()
    Box(Modifier.background(MaterialTheme.colorScheme.surface)) {
        Box(Modifier.fillMaxSize().verticalScroll(scrollState)) {
            CompositionLocalProvider(LocalSettingsScroll provides scrollState) { DesktopContent(title, content) }
        }
        VerticalScrollbar(scrollState, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun DesktopContent(title: String, content: @Composable ColumnScope.() -> Unit) {
    val navigator = LocalNavigator.current
    Column(Modifier.widthIn(min = 0.dp, max = settingsDesktopContentWidth)) {
        Spacer(Modifier.height(50.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 30.dp)) {
            // fork: pages opened from a section (e.g. Account > My account) can go back to it
            if (navigator?.canPop == true) IconButton(
                onClick = { navigator.pop() },
                modifier = Modifier.cursorForHand()
            ) {
                Icon(Icons.AutoMirrored.Default.ArrowBack, null)
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(20.dp))

        Column(
            modifier = Modifier.padding(horizontal = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}