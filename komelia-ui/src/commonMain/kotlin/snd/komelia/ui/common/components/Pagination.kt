// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import snd.komelia.ui.common.components.LabeledEntry.Companion.intEntry
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_next_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_previous_page
import org.jetbrains.compose.resources.stringResource

@Composable
fun Pagination(
    totalPages: Int,
    currentPage: Int,
    onPageChange: (Int) -> Unit,
    navigationButtons: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (totalPages <= 1) {
        Box(modifier)
        return
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val buttonsRange = remember(maxWidth, currentPage, totalPages) {
            val buttonDistance = when (maxWidth) {
                in 0.dp..500.dp -> 1
                in 0.dp..600.dp -> 2
                in 600.dp..700.dp -> 3
                in 700.dp..800.dp -> 4
                else -> 5
            }
            val minValue = (currentPage - buttonDistance).coerceAtLeast(2)
            val maxValue = (currentPage + buttonDistance).coerceAtMost(totalPages - 1)
            minValue..maxValue
        }

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (navigationButtons)
                IconButton(
                    enabled = currentPage != 1,
                    onClick = { onPageChange(currentPage - 1) },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(
                        Icons.Rounded.ChevronLeft,
                        contentDescription = stringResource(Res.string.button_previous_page),
                    )
                }

            PageNumberButton(1, currentPage, onPageChange)

            if (buttonsRange.first > 2) {
                Text("...", Modifier.width(20.dp))
            }
            for (pageNumber in buttonsRange) {
                PageNumberButton(pageNumber, currentPage, onPageChange)
            }
            if (buttonsRange.last < totalPages - 1) {
                Text("...", Modifier.width(20.dp))
            }

            PageNumberButton(totalPages, currentPage, onPageChange)

            if (navigationButtons)
                IconButton(
                    enabled = currentPage != totalPages,
                    onClick = { onPageChange(currentPage + 1) },
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = stringResource(Res.string.button_next_page),
                    )
                }
        }
    }
}

@Composable
private fun PageNumberButton(
    pageNumber: Int,
    currentPage: Int,
    onClick: (Int) -> Unit
) {
    IconButton(
        enabled = pageNumber != currentPage,
        onClick = { onClick(pageNumber) },
        colors = IconButtonDefaults.iconButtonColors(
            disabledContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            disabledContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)

    ) {
        Text(pageNumber.toString())
    }
}


@Composable
fun PageSizeSelectionDropdown(
    currentSize: Int,
    onPageSizeChange: (Int) -> Unit
) {
    DropdownChoiceMenu(
        selectedOption = intEntry(currentSize),
        options = listOf(
            intEntry(20),
            intEntry(50),
            intEntry(100),
            intEntry(200),
            intEntry(500)
        ),
        onOptionChange = { onPageSizeChange(it.value) },
        contentPadding = PaddingValues(5.dp),
        inputFieldColor = MaterialTheme.colorScheme.surface,
        inputFieldModifier = Modifier
            .widthIn(min = 70.dp)
            .clip(cornerShape(5.dp))
            .padding(end = 10.dp)
    )
}