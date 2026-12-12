// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sort_and_filter
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.cards.cardAccent

/**
 * One "Sort & filter" button for list toolbars (sort, filters, page size, layout); a dot when filters are on.
 * [label] replaces the text where the same control does something else (Home: Customize).
 */
@Composable
fun SortFilterButton(changed: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = null) {
    FilledTonalButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        // on one line: a button too narrow for its text must not break a word in two
        Text(label ?: stringResource(Res.string.sort_and_filter), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (changed) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(8.dp).background(cardAccent(), CircleShape))
        }
    }
}
