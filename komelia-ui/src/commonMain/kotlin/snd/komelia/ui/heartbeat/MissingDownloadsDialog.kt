// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.missing_downloads_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.missing_downloads_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.missing_downloads_none
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.missing_downloads_not_on_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.missing_downloads_off_the_list
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.missing_downloads_title
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.AppNotifications
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.sync.MissingDownloads
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog
import snd.komelia.ui.platform.cursorForHand
import snd.komga.client.book.KomgaBookId

/** A downloaded book whose file is gone, as the dialog lists it. */
class MissingDownload(val book: OfflineBook, val title: String, val series: String) {
    /** Komga has it no more either: it can't be downloaded again. */
    val notOnKomga: Boolean get() = book.remoteUnavailable
}

/** fork (12 Dec): the dialog the bud's card opens for downloaded books that can't be found on the device. */
@Stable
class MissingDownloadsState(
    private val downloads: MissingDownloads,
    private val details: suspend (OfflineBook) -> MissingDownload,
    private val downloadAgain: suspend (KomgaBookId) -> Unit,
    /** The folders are looked at again: the bud follows what was done. */
    private val lookAgain: () -> Unit,
    private val notifications: AppNotifications,
    private val scope: CoroutineScope,
) {
    /** The books listed; null: the dialog is closed. */
    var books by mutableStateOf<List<MissingDownload>?>(null)
        private set
    var chosen by mutableStateOf<Set<KomgaBookId>>(emptySet())
        private set

    fun open() = inScope {
        // looked for now, not as the bud last knew: one may be back
        val missing = downloads.look().map { details(it) }.sortedWith(compareBy({ it.series }, { it.book.number }))
        chosen = missing.map { it.book.id }.toSet()
        books = missing
    }

    fun close() {
        books = null
    }

    fun choose(book: MissingDownload) {
        val id = book.book.id
        chosen = if (id in chosen) chosen - id else chosen + id
    }

    fun downloadChosen() {
        val again = chosenBooks().filterNot { it.notOnKomga }
        close()
        inScope { again.forEach { downloadAgain(it.book.id) } }
    }

    fun takeChosenOffTheList() {
        val off = chosenBooks().map { it.book }
        close()
        inScope {
            downloads.takeOffTheList(off)
            lookAgain()
        }
    }

    private fun chosenBooks() = books.orEmpty().filter { it.book.id in chosen }

    private fun inScope(work: suspend () -> Unit) {
        scope.launch { notifications.runCatchingToNotifications { work() } }
    }
}

@Composable
fun MissingDownloadsDialog(state: MissingDownloadsState) {
    val books = state.books ?: return
    AppDialog(
        onDismissRequest = state::close,
        modifier = Modifier.widthIn(max = 600.dp),
        header = {
            Text(
                stringResource(Res.string.missing_downloads_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
            )
        },
        content = {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    stringResource(
                        if (books.isEmpty()) Res.string.missing_downloads_none else Res.string.missing_downloads_body
                    ),
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(books, key = { it.book.id.value }) { book ->
                        BookRow(book, isChosen = book.book.id in state.chosen) { state.choose(book) }
                    }
                }
            }
        },
        controlButtons = { Buttons(state, books) },
    )
}

@Composable
private fun BookRow(book: MissingDownload, isChosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).cursorForHand()
            .padding(start = 12.dp, end = 24.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = isChosen, onCheckedChange = { onClick() })
        Column {
            Text(
                book.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (book.notOnKomga) stringResource(Res.string.missing_downloads_not_on_komga, book.series)
                else book.series,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Buttons(state: MissingDownloadsState, books: List<MissingDownload>) {
    val chosen = books.filter { it.book.id in state.chosen }
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        TextButton(onClick = state::close, modifier = Modifier.cursorForHand()) {
            Text(stringResource(Res.string.dialog_cancel))
        }
        if (books.isEmpty()) return@FlowRow
        TextButton(
            onClick = state::takeChosenOffTheList,
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.cursorForHand(),
        ) { Text(stringResource(Res.string.missing_downloads_off_the_list)) }
        FilledTonalButton(
            onClick = state::downloadChosen,
            enabled = chosen.any { !it.notOnKomga },
            modifier = Modifier.cursorForHand(),
        ) { Text(stringResource(Res.string.missing_downloads_again)) }
    }
}
