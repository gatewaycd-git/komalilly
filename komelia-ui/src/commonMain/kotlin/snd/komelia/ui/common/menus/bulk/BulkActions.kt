// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.menus.bulk

import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.actions_show_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.bulk_select_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.bulk_selected_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_close
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.platform.cursorForHand
import kotlin.math.roundToInt

@Composable
fun BulkActionsContainer(
    onCancel: () -> Unit,
    selectedCount: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    // fork (23 Dec): choosing begins, so typing is over: with this bar, the actions and the keyboard, a small phone
    // had room for the upper halves of three covers, without their titles
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { keyboard?.hide() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(cornerShape(5.dp))
            .background(MaterialTheme.colorScheme.secondary.copy(alpha = .3f))
    ) {
        IconButton(onClick = onCancel) { Icon(Icons.Default.Close, stringResource(Res.string.dialog_close)) }
        Row(
            modifier = Modifier
                .clip(cornerShape(5.dp))
                .clickable { onSelectAll() }
                .cursorForHand()
                .padding(end = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = allSelected,
                onClick = { onSelectAll() }
            )
            Text(stringResource(Res.string.bulk_select_all))
        }
        Text(
            stringResource(Res.string.bulk_selected_count, selectedCount),
            modifier = Modifier.width(110.dp).padding(start = 10.dp)
        )

        content()
    }
}

/**
 * What can be done with the things chosen, along the bottom of the window, over the app's own bar.
 *
 * fork (23 Dec): above Android's buttons, or the keyboard. It was as far down as the part of the screen without
 * Android's bars is high, but counted from the top of the screen: right only where the status bar is as high as this
 * bar, and under Android's three buttons on most devices.
 */
/** The bar of [BottomPopupBulkActionsPanel] lies over the end of the list: that much room is left there. */
val BulkActionsPanelHeight = 52.dp

@Composable
fun BottomPopupBulkActionsPanel(content: @Composable RowScope.() -> Unit) {
    // looked at here: a popup is a window of its own, and Android doesn't tell that one of its bars
    val covered = WindowInsets.navigationBars.union(WindowInsets.ime).getBottom(LocalDensity.current)
    val sides = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val position = BottomOfWindow(LocalWindowInfo.current.containerSize.height, covered)
    Popup(popupPositionProvider = position) {
        Surface {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BulkActionsPanelHeight)
                    .clip(cornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = .3f))
                    .padding(sides)
            ) {
                content()
            }
        }
    }

}

/** Along the bottom of a window of this height, above what covers it there. */
internal data class BottomOfWindow(val windowHeight: Int, val covered: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ) = IntOffset(0, windowHeight - covered - popupContentSize.height)
}

@Composable
private fun BulkActionButton(
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    compact: Boolean
) {
    if (compact) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(min = 50.dp)
                .clickable { onClick() }
                .padding(horizontal = 10.dp)
                .pointerHoverIcon(PointerIcon.Hand),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null)
            Text(description, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }

    } else {
        ElevatedButton(onClick = onClick) {
            Icon(icon, null)
            Text(
                text = description,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun BulkActionsButtonsLayout(
    buttons: List<BulkActionButtonData>,
    compact: Boolean,
) = SubcomposeLayout { constraints ->
    val spacing = 5.dp.toPx().roundToInt()
    val buttonPlaceables = mutableListOf<Placeable>()
    val tempDropdown = subcompose(-1, { MoreActionsDropdown(emptyList(), compact) }).first().measure(constraints)
    val dropdownWidth = tempDropdown.width + spacing
    val dropdownHeight = tempDropdown.height
    var availableWidth = constraints.maxWidth - dropdownWidth

    var currentButtonIndex = 0
    for ((index, data) in buttons.withIndex()) {
        val measurable = subcompose(index, content = {
            BulkActionButton(
                description = stringResource(data.description),
                icon = data.icon,
                onClick = data.onClick,
                compact = compact
            )
        }).first()

        val placeable = measurable.measure(constraints)
        val newAvailableWidth = availableWidth - (placeable.width + spacing)
        if (newAvailableWidth <= 0) {
            break
        }
        buttonPlaceables.add(placeable)
        availableWidth = newAvailableWidth
        currentButtonIndex = index
    }

    val moreActionsButton: Placeable? =
        if (currentButtonIndex < buttons.size - 1) {
            val moreActionsEntries = buttons.slice(currentButtonIndex + 1 until buttons.size)
            subcompose(-2, { MoreActionsDropdown(moreActionsEntries, compact) }).first()
                .measure(constraints)
        } else null

    val buttonsSpacing = (buttonPlaceables.size) * spacing
    val buttonsWidth = buttonPlaceables.sumOf { it.width }
    val moreActionsWidth = (moreActionsButton?.width?.plus(spacing) ?: 0)
    val width = buttonsSpacing + buttonsWidth + moreActionsWidth
    val y = (constraints.maxHeight - dropdownHeight) / 2

    layout(width, constraints.maxHeight) {
        var x = 0
        for (button in buttonPlaceables) {
            button.placeRelative(x, y)
            x += button.width + spacing
        }
        moreActionsButton?.placeRelative(x = x, y = 0)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreActionsDropdown(actions: List<BulkActionButtonData>, compact: Boolean) {
    var showDropdown by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = showDropdown,
        onExpandedChange = { showDropdown = it },
    ) {
        BulkActionButton(
            description = stringResource(Res.string.actions_show_more),
            icon = if (compact) Icons.Default.MoreHoriz else Icons.Default.MoreVert,
            onClick = { showDropdown = true },
            compact = compact
        )
        ExposedDropdownMenu(
            expanded = showDropdown,
            onDismissRequest = { showDropdown = false },
            matchAnchorWidth = false
        ) {
            for (actionData in actions) {
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (compact)
                                Icon(actionData.icon, null)
                            Text(stringResource(actionData.description))
                        }
                    },
                    // fork: the menu closes as its action opens (it stayed open behind the action's window)
                    onClick = { showDropdown = false; actionData.onClick() }
                )
            }
        }
    }
}

data class BulkActionButtonData(
    val description: StringResource,
    val icon: ImageVector,
    val onClick: () -> Unit,
)
