// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import snd.komelia.ui.common.components.TITLE_ROW_PADDING
import snd.komelia.ui.common.components.BudTitleRow
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.home.TWO_ROW_HEADER_BELOW
import snd.komelia.ui.theme.LocalPageLayout
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_mobile_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_back
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.settings.hub.LocalSettingsInPane
import snd.komelia.ui.settings.hub.LocalSettingsNavigation
import snd.komelia.ui.settings.hub.SettingsHubForLayout
import snd.komelia.ui.settings.hub.SettingsSection
import snd.komelia.ui.common.cards.windowWidthOfThisScreen

/**
 * Settings on phones and tablets. Phones: the grouped hub, sections open as their own screens (layout C: chips
 * across the top instead). Tablets from 720 dp wide: the hub, or a rail in layout C, on the left and the open
 * section on the right. (From 600 dp, a 7" tablet's right pane broke words in two: "Comi / cs".)
 */
class MobileSettingsScreen(private val initialSection: SettingsSection? = null) : Screen {
    // fork (22 Dec): opened at a section, each its own: one opened later took over the saved state of an earlier one,
    // which had opened its section already, and showed the list of sections instead
    override val key: ScreenKey = if (initialSection == null) "MobileSettingsScreen" else uniqueScreenKey

    @Composable
    override fun Content() {
        val currentNavigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel { viewModelFactory.getSettingsNavigationViewModel(currentNavigator.topmost) }
        LaunchedEffect(Unit) { vm.initialize() }
        val layout = vm.layout.collectAsState().value
        val wide = windowWidthOfThisScreen() >= 720.dp
        // fork: opened at a section (e.g. from the Wi-Fi only notice): on a phone, open that section's page once
        var initialOpened by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (initialSection != null && !initialOpened && !wide) {
                initialOpened = true
                currentNavigator.push(initialSection.screen())
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                PlatformTitleBar()
                // fork: the bud at the right end of the title row, as on Home (the user, 10 Dec). Opened from the
                // bottom bar, Settings is a top-level screen like Home and Browse: their title, at their margin, no
                // back arrow and no line under it; opened from somewhere to go back to, the arrow and line stay
                val topLevel = !currentNavigator.canPop
                val page = LocalPageLayout.current
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val oneRow = LocalWindowWidth.current != WindowSizeClass.COMPACT && maxWidth >= TWO_ROW_HEADER_BELOW
                    BudTitleRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = TITLE_ROW_PADDING),
                        startInset = if (topLevel) page.margin else 5.dp,
                    ) {
                        if (!topLevel) {
                            IconButton(onClick = { currentNavigator.pop() }) {
                                Icon(Icons.AutoMirrored.Default.ArrowBack, stringResource(Res.string.button_back))
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            stringResource(Res.string.settings_mobile_title),
                            style = when {
                                !topLevel -> MaterialTheme.typography.titleLarge
                                oneRow -> MaterialTheme.typography.headlineMedium
                                else -> MaterialTheme.typography.headlineSmall
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!topLevel) HorizontalDivider()

                if (!wide) {
                    SettingsHubForLayout(
                        layout = layout,
                        vm = vm,
                        selected = null,
                        onOpen = { currentNavigator.push(it.screen()) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    var section by rememberSaveable { mutableStateOf(initialSection ?: SettingsSection.APPEARANCE) }
                    Box(Modifier.weight(1f)) {
                    Navigator(screen = section.screen(), onBackPressed = null, key = "settings-pane") { pane ->
                        val open: (SettingsSection) -> Unit = { section = it; pane.replaceAll(it.screen()) }
                        CompositionLocalProvider(
                            LocalSettingsInPane provides true,
                            LocalSettingsNavigation provides vm
                        ) {
                            Row(Modifier.fillMaxSize()) {
                                SettingsHubForLayout(
                                    layout, vm, section, open,
                                    Modifier.width(340.dp).fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.surface)
                                )
                                VerticalDivider()
                                Box(Modifier.weight(1f).fillMaxHeight()) { CurrentScreen() }
                            }
                        }
                    }
                    }
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
            }
        }
        BackPressHandler { currentNavigator.pop() }
    }
}
