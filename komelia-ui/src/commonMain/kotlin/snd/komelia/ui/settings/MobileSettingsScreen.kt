// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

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
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_mobile_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.SettingsLayout
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.settings.hub.LocalSettingsInPane
import snd.komelia.ui.settings.hub.LocalSettingsNavigation
import snd.komelia.ui.settings.hub.SettingsHubChips
import snd.komelia.ui.settings.hub.SettingsHubForLayout
import snd.komelia.ui.settings.hub.SettingsHubRail
import snd.komelia.ui.settings.hub.SettingsSection

/**
 * Settings on phones and tablets. Phones: the grouped hub, sections open as their own screens (layout C: chips
 * across the top instead). Tablets (medium width and up): the hub, or a rail in layout C, on the left and the open
 * section on the right.
 */
class MobileSettingsScreen(private val initialSection: SettingsSection? = null) : Screen {
    @Composable
    override fun Content() {
        val currentNavigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel { viewModelFactory.getSettingsNavigationViewModel(currentNavigator) }
        LaunchedEffect(Unit) { vm.initialize() }
        val layout = vm.layout.collectAsState().value
        val wide = LocalWindowWidth.current >= WindowSizeClass.MEDIUM
        // fork: opened at a section (e.g. from the Wi-Fi only notice): on a phone, open that section's page once
        var initialOpened by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (initialSection != null && !initialOpened && !wide && layout != SettingsLayout.RAIL) {
                initialOpened = true
                currentNavigator.push(initialSection.screen())
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                PlatformTitleBar()
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(5.dp),
                ) {
                    IconButton(onClick = { currentNavigator.pop() }) {
                        Icon(Icons.AutoMirrored.Default.ArrowBack, null)
                    }
                    Text(stringResource(Res.string.settings_mobile_title), style = MaterialTheme.typography.titleLarge)
                }
                HorizontalDivider()

                if (!wide && layout != SettingsLayout.RAIL) {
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
                        CompositionLocalProvider(LocalSettingsInPane provides true, LocalSettingsNavigation provides vm) {
                            if (wide) Row(Modifier.fillMaxSize()) {
                                if (layout == SettingsLayout.RAIL) {
                                    SettingsHubRail(vm, section, open, Modifier.fillMaxHeight())
                                } else {
                                    SettingsHubForLayout(
                                        layout, vm, section, open,
                                        Modifier.width(340.dp).fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.surface)
                                    )
                                }
                                VerticalDivider()
                                Box(Modifier.weight(1f).fillMaxHeight()) { CurrentScreen() }
                            } else Column(Modifier.fillMaxSize()) {
                                SettingsHubChips(vm, section, open, Modifier.padding(vertical = 6.dp))
                                Box(Modifier.weight(1f)) { CurrentScreen() }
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
