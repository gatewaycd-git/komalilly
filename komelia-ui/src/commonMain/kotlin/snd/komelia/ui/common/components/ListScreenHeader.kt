// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import snd.komelia.ui.theme.LocalPageLayout

/**
 * The top of a collection or read list page: back, what it is above its name, and [actions] on one line; the count
 * and the page size below. All of it used to share one row, which on a phone pushed the page size off the screen
 * and squeezed the edit button to a sliver.
 */
@Composable
fun ListScreenHeader(
    kind: String,
    name: String,
    count: String,
    pageSize: Int,
    onPageSizeChange: (Int) -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    val margin = LocalPageLayout.current.margin
    // the back arrow lines up with the page margin (16 / 24 / 32dp)
    val startInset = (margin - 12.dp).coerceAtLeast(0.dp)
    Column {
        // fork: the bud at the right end of the title row (the user, 10 Dec); the margins are the row's own, so it is
        // as far from the edge as on every screen
        BudTitleRow(
            modifier = Modifier.fillMaxWidth().padding(top = TITLE_ROW_PADDING),
            startInset = startInset,
            endInset = margin,
            end = actions,
        ) {
            ScreenBackButton()
            Column(Modifier.weight(1f, fill = false).padding(start = 4.dp)) {
                Text(
                    kind,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = startInset + 12.dp, end = margin),
        ) {
            SuggestionChip(
                onClick = {},
                label = { Text(count, style = MaterialTheme.typography.bodyMedium) },
            )
            Spacer(Modifier.weight(1f))
            PageSizeSelectionDropdown(pageSize, onPageSizeChange)
        }
    }
}
