// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import snd.komelia.ui.settings.hub.SettingsSection
import snd.komelia.ui.settings.hub.SettingsHubForLayout
import snd.komelia.settings.model.SettingsLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.flow.SharedFlow
import snd.komelia.ui.LocalKeyEvents
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.mouseNavigation
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.appearance.AppSettingsScreen

val settingsDesktopNavMenuWidth = 340.dp
val settingsDesktopContentWidth = 700.dp
val settingsDesktopTopPadding = 50.dp

/** [initialSection]: fork: opened at that section (Accounts & libraries again after logging out). */
class SettingsScreen(private val initialSection: SettingsSection? = null) : Screen {
    @Composable
    override fun Content() {
        val currentNavigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val keyEvents: SharedFlow<KeyEvent> = LocalKeyEvents.current
        val vm = rememberScreenModel { viewModelFactory.getSettingsNavigationViewModel(currentNavigator) }

        LaunchedEffect(Unit) { vm.initialize() }
        // fork (24 Dec): when it is pressed only: let go it may have left full screen or closed a menu
        LaunchedEffect(Unit) {
            keyEvents.collect { if (it.key == Key.Escape && it.type == KeyDown) currentNavigator.pop() }
        }

        val layout = vm.layout.collectAsState().value
        var section by rememberSaveable { mutableStateOf(initialSection ?: SettingsSection.APPEARANCE) }
        Navigator(
            screen = initialSection?.screen() ?: AppSettingsScreen(),
            onBackPressed = null
        ) { navigator ->
            val open: (SettingsSection) -> Unit = { section = it; navigator.openSection(it.screen()) }
            // fork (29 Dec): the mouse's Back button leaves Settings, as Escape does
            Column(Modifier.mouseNavigation(onBack = { currentNavigator.pop() })) {
                PlatformTitleBar()
                SettingsScreenLayout(
                    navMenu = {
                        Row(
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(top = settingsDesktopTopPadding, start = 10.dp, end = 10.dp)
                        ) {
                            Spacer(Modifier.weight(1f))
                            // fork: the reorganised Settings hub
                            SettingsHubForLayout(layout, vm, section, open, Modifier.width(settingsDesktopNavMenuWidth))
                        }
                    },
                    dismissButton = {
                        OutlinedIconButton(
                            onClick = { currentNavigator.pop() },
                            modifier = Modifier.cursorForHand().padding(top = settingsDesktopTopPadding),
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                            content = { Icon(Icons.Default.Close, null) }
                        )
                    },
                    // fork: no fade: it draws two pages at once, and crashed when both were the same section
                    content = { CurrentScreen() },
                )

            }
        }
        BackPressHandler { currentNavigator.pop() }

    }

}
