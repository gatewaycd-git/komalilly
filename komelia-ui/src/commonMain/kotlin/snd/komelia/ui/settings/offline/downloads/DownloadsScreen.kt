// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import snd.komelia.ui.common.readableSize
import snd.komelia.ui.theme.coverShape
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.common.cards.cardAccent
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.ContentScale
import snd.komelia.ui.common.images.BookThumbnail
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Refresh
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_cancelled
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_clear_finished
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_done
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_empty
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_interrupted
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_section_active
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_section_finished
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_waiting
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_try_again
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.offline.downloads.DownloadEntry.State

/** Settings > Downloads: what's downloading, waiting (e.g. for Wi-Fi), failed (retry) or done this session. */
class DownloadsScreen : Screen {
    @Composable
    override fun Content() {
        val tracker = LocalViewModelFactory.current.getDownloadsTracker()
        SettingsScreenContainer(stringResource(Res.string.downloads_title)) {
            if (tracker == null) return@SettingsScreenContainer
            DownloadsContent(
                entries = tracker.entries.collectAsState().value.values.toList(),
                onCancel = tracker::cancel,
                onRetry = tracker::retry,
                onClearFinished = tracker::clearFinished,
            )
        }
    }
}

@Composable
private fun DownloadsContent(
    entries: List<DownloadEntry>,
    onCancel: (snd.komga.client.book.KomgaBookId) -> Unit,
    onRetry: (snd.komga.client.book.KomgaBookId) -> Unit,
    onClearFinished: () -> Unit,
) {
    if (entries.isEmpty()) {
        Text(stringResource(Res.string.downloads_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val active = entries.filter { it.state == State.DOWNLOADING || it.state == State.WAITING }
        .sortedBy { if (it.state == State.DOWNLOADING) 0 else 1 }
    val finished = entries - active.toSet()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (active.isNotEmpty()) {
            Text(stringResource(Res.string.downloads_section_active), style = MaterialTheme.typography.titleSmall)
            GroupedBySeries(active) { DownloadRow(it, onCancel, onRetry) }
        }
        if (finished.isNotEmpty()) {
            if (active.isNotEmpty()) HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.downloads_section_finished),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                ElevatedButton(onClick = onClearFinished) { Text(stringResource(Res.string.downloads_clear_finished)) }
            }
            GroupedBySeries(finished.sortedBy { if (it.state == State.FAILED) 0 else 1 }) {
                DownloadRow(it, onCancel, onRetry)
            }
        }
    }
}

@Composable
private fun DownloadRow(
    entry: DownloadEntry,
    onCancel: (snd.komga.client.book.KomgaBookId) -> Unit,
    onRetry: (snd.komga.client.book.KomgaBookId) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        BookThumbnail(
            bookId = entry.bookId,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 44.dp, height = 64.dp).clip(coverShape(4.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.title, style = MaterialTheme.typography.bodyLarge)
            when (entry.state) {
                State.DOWNLOADING -> {
                    if (entry.totalBytes > 0) {
                        LinearProgressIndicator(
                            progress = { entry.completedBytes / entry.totalBytes.toFloat() },
                            color = cardAccent(),
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "${readableSize(entry.completedBytes)} / ${readableSize(entry.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                State.WAITING -> Status(
                    stringResource(
                        if (entry.interrupted) Res.string.downloads_interrupted else Res.string.downloads_waiting
                    )
                )
                State.FAILED -> Status(
                    stringResource(Res.string.downloads_failed, entry.error ?: ""),
                    error = true,
                )

                State.CANCELLED -> Status(stringResource(Res.string.downloads_cancelled))
                State.DONE -> {
                    val done = stringResource(Res.string.downloads_done)
                    Status(if (entry.sizeBytes > 0) "$done · ${readableSize(entry.sizeBytes)}" else done)
                }
            }
        }
        Spacer(Modifier.padding(4.dp))
        when (entry.state) {
            State.DOWNLOADING, State.WAITING ->
                IconButton(onClick = { onCancel(entry.bookId) }) {
                    Icon(Icons.Default.Cancel, stringResource(Res.string.dialog_cancel))
                }

            State.FAILED, State.CANCELLED ->
                // fork: not for a refused CBR, which can only be refused again
                if (entry.canRetry) {
                    IconButton(onClick = { onRetry(entry.bookId) }) {
                        Icon(Icons.Default.Refresh, stringResource(Res.string.status_try_again))
                    }
                }

            State.DONE -> {}
        }
    }
}

/** Entries under a small series heading each, in the order given (unknown series last). */
@Composable
private fun GroupedBySeries(entries: List<DownloadEntry>, row: @Composable (DownloadEntry) -> Unit) {
    val groups = entries.groupBy { it.seriesTitle }.toList().sortedBy { (series, _) -> series.isEmpty() }
    groups.forEach { (series, items) ->
        if (series.isNotEmpty()) {
            Text(
                series,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        items.forEach { row(it) }
    }
}

@Composable
private fun Status(text: String, error: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

