// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.color.view

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_leave
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.color_correction
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalNotifications
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.backKey
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komga.client.book.KomgaBookId

class ColorCorrectionScreen(
    val bookId: KomgaBookId,
    val page: Int,
    /** fork: which version of the book's file the page is of */
    val fileVersion: String = "",
) : Screen {

    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel { viewModelFactory.getCurvesViewModel(bookId, page, fileVersion) }
        LaunchedEffect(Unit) { vm.initialize() }
        val navigator = LocalNavigator.currentOrThrow

        val coroutineScope = rememberCoroutineScope()
        val notifications = LocalNotifications.current
        var leaving by remember { mutableStateOf(false) }
        val leave: () -> Unit = {
            // a second press while saving would leave the book too
            if (!leaving) {
                leaving = true
                coroutineScope.launch {
                    notifications.runCatchingToNotifications { vm.onSave() }
                    leaving = navigator.pop()
                }
            }
        }
        // fork: Back did nothing here
        BackPressHandler(leave)
        // fork (6 Dec): clear of the navigation bar: on Android 8 and 12 the curve's bottom point was under it
        Column(Modifier.backKey(leave).navigationBarsPadding()) {
            PlatformTitleBar {
                IconButton(
                    onClick = leave,
                    modifier = Modifier
                        .align(Alignment.Start)
                        .height(32.dp)
                        .widthIn(min = 32.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        stringResource(Res.string.reader_leave),
                    )
                }
                Spacer(Modifier.width(10.dp).align(Alignment.Start).nonInteractive())
                Text(
                    text = stringResource(Res.string.color_correction),
                    modifier = Modifier.heightIn(max = 32.dp).align(Alignment.Start).nonInteractive()
                )

            }
            when (val state = vm.state.collectAsState().value) {
                LoadState.Loading, LoadState.Uninitialized -> LoadingMaxSizeIndicator()
                is LoadState.Error -> ErrorContent(
                    exception = state.exception,
                    onReload = { coroutineScope.launch { vm.initialize() } },
                    onExit = { navigator.pop() },
                )
                is LoadState.Success<Unit> -> ColorCorrectionContent(
                    currentCurveType = vm.correctionType.collectAsState().value,
                    onCurveTypeChange = vm::onCurveTypeChange,
                    curvesState = vm.curvesState,
                    levelsState = vm.levelsState,
                    displayImage = vm.displayImage.collectAsState().value,
                    onImageMaxSizeChange = vm::onImageMaxSizeChange
                )
            }
        }
    }
}