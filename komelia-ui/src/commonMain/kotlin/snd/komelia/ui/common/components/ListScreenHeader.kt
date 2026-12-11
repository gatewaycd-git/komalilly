// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
    Column(
        // the back arrow lines up with the page margin (16 / 24 / 32dp)
        modifier = Modifier.padding(start = (margin - 12.dp).coerceAtLeast(0.dp), end = margin),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenBackButton()
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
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
            // fork: the bud and its marks, just before the menu (the user, 5 Dec)
            StatusBud(besideMenu = true)
            actions()
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
            SuggestionChip(
                onClick = {},
                label = { Text(count, style = MaterialTheme.typography.bodyMedium) },
            )
            Spacer(Modifier.weight(1f))
            PageSizeSelectionDropdown(pageSize, onPageSizeChange)
        }
    }
}
