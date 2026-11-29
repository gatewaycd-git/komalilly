// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.oneshot

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_retry
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_title
import snd.komelia.ui.error.plainError
import snd.komelia.ui.dialogs.ConfirmationDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_save
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.dialogs.DialogLoadIndicator
import snd.komelia.ui.dialogs.tabs.TabDialog
import snd.komga.client.series.KomgaSeriesId

@Composable
fun OneshotEditDialog(
    seriesId: KomgaSeriesId,
    series: KomeliaSeries?,
    book: KomeliaBook?,
    onDismissRequest: () -> Unit,
) {
    val viewModelFactory = LocalViewModelFactory.current
    val coroutineScope = rememberCoroutineScope()
    val vm = remember {
        viewModelFactory.getOneshotEditDialogViewModel(seriesId, series, book, onDismissRequest)
    }
    LaunchedEffect(book) { vm.initialize() }
    when (val loadState = vm.loadState.collectAsState().value) {
        Uninitialized, Loading -> DialogLoadIndicator(onDismissRequest)
        is Success -> TabDialog(
            title = stringResource(Res.string.dialog_edit, loadState.value.seriesMetadataState.series.metadata.title),
            currentTab = loadState.value.currentTab,
            tabs = loadState.value.tabs,
            confirmationText = stringResource(Res.string.dialog_save),
            confirmEnabled = loadState.value.seriesMetadataState.isValid && loadState.value.bookMetadataState.isValid,
            onConfirm = { coroutineScope.launch { vm.saveChanges() } },
            onTabChange = { loadState.value.currentTab = it },
            onDismissRequest = onDismissRequest
        )

        // fork: says why instead of closing without a word
        is Error -> ConfirmationDialog(
            title = stringResource(Res.string.error_page_title),
            body = plainError(loadState.exception),
            buttonConfirm = stringResource(Res.string.error_page_retry),
            dismissOnConfirm = false,
            onDialogConfirm = { coroutineScope.launch { vm.reload() } },
            onDialogDismiss = onDismissRequest,
        )
    }

}
