// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import snd.komelia.ui.error.plainError
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_appearance_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.settings.SettingsScreenContainer

class AppSettingsScreen : Screen {

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel { viewModelFactory.getAppearanceViewModel() }
        LaunchedEffect(Unit) { vm.initialize() }
        val state = vm.state.collectAsState()

        SettingsScreenContainer(stringResource(Res.string.settings_appearance_title)) {
            when (val result = state.value) {
                is LoadState.Error -> Text(plainError(result.exception))
                LoadState.Uninitialized, LoadState.Loading -> LoadingMaxSizeIndicator()
                is LoadState.Success -> AppearanceSettingsContent(
                    theme = vm.theme,
                    onThemeChange = vm::onThemeChange,
                    cardWidth = vm.cardWidth,
                    onCardWidthChange = vm::onCardWidthChange,
                    onCardSizeChange = vm::onCardSizeChange,
                    preview = vm.preview,
                    textSize = vm.textSize,
                    onTextSizeChange = vm::onTextSizeChange,
                    switches = AppearanceSwitches(
                        keepCoverCount = vm.keepCoverCount,
                        onKeepCoverCountChange = vm::onKeepCoverCountChange,
                        seriesCountTotal = vm.seriesCountTotal,
                        onSeriesCountTotalChange = vm::onSeriesCountTotalChange,
                    ),
                )
            }
        }
    }
}