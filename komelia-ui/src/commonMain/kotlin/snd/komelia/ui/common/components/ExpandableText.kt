// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.text_less
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.text_more
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.text_collapse
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.text_expand
import org.jetbrains.compose.resources.stringResource

@Composable
fun ExpandableText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    /** fork: lines shown folded (phones show fewer) */
    foldedLines: Int = 9,
    /** fork: a small "More…" / "Less" at the end, under the last line, instead of a full-width EXPAND */
    smallToggle: Boolean = false,
) {
    if (text.isBlank()) return

    var isExpanded by remember { mutableStateOf(false) }
    var isExpandable by remember { mutableStateOf(false) }
    val isButtonShown by remember { derivedStateOf { isExpandable || isExpanded } }


    Column(
        modifier = Modifier.animateContentSize(spring(stiffness = Spring.StiffnessLow))
            // fork: full width, so the small "More…" sits at the right edge
            .then(if (smallToggle) Modifier.fillMaxWidth() else Modifier)
            .then(modifier)
    ) {
        SelectionContainer {
            Text(
                text = text,
                maxLines = if (isExpanded) Int.MAX_VALUE else foldedLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { isExpandable = it.didOverflowHeight },
                style = style
            )
        }

        if (isButtonShown && smallToggle) {
            Text(
                text = stringResource(if (isExpanded) Res.string.text_less else Res.string.text_more),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.End).clickable { isExpanded = !isExpanded }
                    .pointerHoverIcon(PointerIcon.Hand).padding(vertical = 4.dp),
            )
        } else if (isButtonShown) {

            TextButton(
                onClick = { isExpanded = !isExpanded },
                modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand),
                shape = RectangleShape,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            ) {
                Text(
                    text = (if (isExpanded) stringResource(Res.string.text_collapse)
                        else stringResource(Res.string.text_expand)).uppercase()
                )
            }
        }
    }
}
