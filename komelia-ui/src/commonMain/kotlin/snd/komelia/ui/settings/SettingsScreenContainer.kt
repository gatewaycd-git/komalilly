// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import snd.komelia.ui.common.components.TITLE_ROW_PADDING
import snd.komelia.ui.common.components.BudTitleRow
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.Dp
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowHeight
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komelia.ui.platform.VerticalScrollbar
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_back
import org.jetbrains.compose.resources.stringResource

/** The scroll position of the settings page around the content, so a page that swaps its own sub-pages
 *  (Appearance > Palette) can bring the main page back to where it was. */
val LocalSettingsScroll = compositionLocalOf<ScrollState?> { null }

/**
 * fork: [bottomBar] stays at the bottom of the page while [content] scrolls above it (Accounts & libraries keeps
 * its Add button and note there); on a short window it comes after [content] instead.
 */
@Composable
fun SettingsScreenContainer(
    title: String,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val platform = LocalPlatform.current
    // fork (6 Dec): on a short window (a phone on its side) a pinned bottom took most of the height the content had;
    // there it goes at the end of the content instead, scrolling with it
    val short = LocalWindowHeight.current == WindowSizeClass.COMPACT && bottomBar != null
    val pinned = if (short) null else bottomBar
    val body: @Composable ColumnScope.() -> Unit =
        if (short && bottomBar != null) ({ content(); bottomBar() }) else content
    when {
        // fork: a section shown in the right-hand pane of the tablet Settings
        platform == MOBILE && LocalSettingsInPane.current -> PaneContainer(title, pinned, body)
        platform == MOBILE -> MobileContainer(title, pinned, body)
        else -> DesktopContainer(title, pinned, body)
    }
}

/** fork: the pinned area under a page's scrolling content, with a line above it. */
@Composable
private fun PinnedBottom(horizontalPadding: Dp, bottomBar: @Composable ColumnScope.() -> Unit) {
    HorizontalDivider()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = bottomBar,
    )
}

/** A Settings section in the tablet's right-hand pane: back arrow only on pages opened from the section. */
@Composable
private fun PaneContainer(
    title: String,
    bottomBar: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val navigator = LocalNavigator.currentOrThrow
    val paneScroll = rememberScrollState()
    // clipped: the band behind Appearance's pinned preview is as wide as the window, and lay over the list beside this
    Column(Modifier.fillMaxSize().clipToBounds()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 12.dp),
        ) {
            if (navigator.canPop) IconButton(onClick = { navigator.pop() }) {
                Icon(Icons.AutoMirrored.Default.ArrowBack, stringResource(Res.string.button_back))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 10.dp))
        }
        Column(
            // fork: with a pinned bottom the content takes all the room above it, so the bottom stays at the bottom
            modifier = Modifier.weight(1f, fill = bottomBar != null).imePadding().verticalScroll(paneScroll)
                .padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 1400.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalSettingsScroll provides paneScroll) { content() }
        }
        bottomBar?.let { PinnedBottom(16.dp, it) }
    }
    if (navigator.canPop) BackPressHandler { navigator.pop() }
}

@Composable
private fun MobileContainer(
    title: String,
    bottomBar: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val navigator = LocalNavigator.currentOrThrow
    val mobileScroll = rememberScrollState()
    Column(Modifier.padding()) {
        PlatformTitleBar()
        // fork: the bud at the right end of the title row, as on every screen (the user, 10 Dec)
        BudTitleRow(modifier = Modifier.fillMaxWidth().padding(vertical = TITLE_ROW_PADDING)) {
            IconButton(onClick = { navigator.pop() }) {
                Icon(Icons.AutoMirrored.Default.ArrowBack, stringResource(Res.string.button_back))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HorizontalDivider()

        Column(
            modifier = Modifier.weight(1f, fill = bottomBar != null).imePadding().verticalScroll(mobileScroll)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalSettingsScroll provides mobileScroll) { content() }
        }
        bottomBar?.let { PinnedBottom(10.dp, it) }

        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
    }
    BackPressHandler { navigator.pop() }
}

@Composable
private fun DesktopContainer(
    title: String,
    bottomBar: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
        Box(Modifier.weight(1f).clipToBounds()) { // as in PaneContainer: the list of sections is beside it
            Box(Modifier.fillMaxSize().verticalScroll(scrollState)) {
                CompositionLocalProvider(LocalSettingsScroll provides scrollState) { DesktopContent(title, content) }
            }
            VerticalScrollbar(scrollState, Modifier.align(Alignment.TopEnd))
        }
        if (bottomBar != null) {
            Column(Modifier.widthIn(max = settingsDesktopContentWidth)) { PinnedBottom(30.dp, bottomBar) }
        }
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
                Icon(Icons.AutoMirrored.Default.ArrowBack, stringResource(Res.string.button_back))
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