// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import snd.komelia.ui.common.components.ElevatedButton
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_confirm
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.platform.VerticalScrollbar
import snd.komelia.ui.platform.cursorForHand
import kotlin.math.roundToInt

// FIXME starting from compose 1.8.0 Android doesn't properly display animatedContentSize inside dialog
expect val dialogAnimateContentSize: Modifier

/**
 * fork: on Android the dialog fits itself above the keyboard. By default Android pushes the whole window up instead,
 * for each letter typed to where all of the field shows, and then back to where only its line of text does.
 */
expect val appDialogProperties: DialogProperties

/**
 * fork: whether a dialog's window is as large as the screen, with the dialog in the middle of it. On Android it has to
 * be. A window only as high as the dialog gets another height when the dialog does, overlaps the keyboard by another
 * amount, gets another height from that, and so slides until the two agree.
 */
internal expect val dialogFillsWindow: Boolean

/** What a field typed in needs. While the keyboard leaves less, title and buttons make way for it. */
private val LeastBodyHeight = 72.dp

/** The most height a dialog's body had since the keyboard came up. */
private class TallestBody(var height: Int = 0)

/** Whether Android's keyboard is on the screen. */
@Composable
internal fun keyboardShows(): Boolean {
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    return remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }.value
}

@Composable
fun AppDialog(
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
    header: (@Composable () -> Unit)? = null,
    controlButtons: (@Composable () -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    BasicAppDialog(modifier, onDismissRequest, color) {
        val scrollState = rememberScrollState()
        AppDialogLayout(
            header = header,
            body = {
                Box(Modifier.verticalScroll(scrollState)) { content() }
            },
            controlButtons = controlButtons,
            scrollbar = { VerticalScrollbar(scrollState) },
            contentPadding = contentPadding
        )
    }
}

@Composable
fun BasicAppDialog(
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit,
    color: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = appDialogProperties,
        content = { DialogInWindow(modifier, onDismissRequest, color, content = content) }
    )
}

@Composable
internal fun DialogInWindow(
    modifier: Modifier,
    onDismissRequest: () -> Unit,
    color: Color,
    fillsWindow: Boolean = dialogFillsWindow,
    content: @Composable () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val dismiss by rememberUpdatedState(onDismissRequest)
    // Compose closes a dialog tapped beside, but beside a window as large as the screen there is nothing
    val window =
        if (fillsWindow) Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { dismiss() }) }
        else Modifier
    Box(window, contentAlignment = Alignment.Center) {
        // fork: a margin round the dialog; with the platform's width off it ran edge to edge on a phone, its
        // buttons touching the screen's side
        Box(Modifier.safeDrawingPadding().padding(16.dp)) {
        Surface(
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.surfaceContainerHighest),
            shape = cornerShape(12.dp),
            color = color,
            modifier = modifier
                .pointerInput(Unit) { detectTapGestures(onTap = { focusManager.clearFocus() }) }
                .then(dialogAnimateContentSize),
            content = content
        )
        }
    }
}

@Composable
fun AppDialogLayout(
    body: @Composable () -> Unit,
    scrollbar: @Composable () -> Unit,
    header: (@Composable () -> Unit)? = null,
    controlButtons: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues,
    keyboardShows: Boolean = keyboardShows(),
) {
    val tallestBody = remember(keyboardShows) { TallestBody() }
    SubcomposeLayout { constraints ->
        val topPadding = contentPadding.calculateTopPadding().roundToPx()
        val bottomPadding = contentPadding.calculateBottomPadding().roundToPx()
        val leftPadding = contentPadding.calculateLeftPadding(layoutDirection).roundToPx()
        val rightPadding = contentPadding.calculateRightPadding(layoutDirection).roundToPx()
        val verticalPadding = topPadding + bottomPadding
        val horizontalPadding = leftPadding + rightPadding

        val headerPlaceable = header?.let {
            subcompose(DialogSlots.Header, header)
                .map {
                    it.measure(
                        constraints.copy(
                            minHeight = topPadding,
                            maxWidth = constraints.maxWidth - horizontalPadding,
                        )
                    )
                }.first()
        }

        val buttonsPlaceable = controlButtons?.let {
            subcompose(DialogSlots.Buttons, controlButtons)
                .map {
                    it.measure(
                        constraints.copy(
                            minWidth = 0,
                            minHeight = bottomPadding,
                            maxWidth = constraints.maxWidth - horizontalPadding
                        )
                    )
                }.first()
        }

        val dialogMaxHeight = (constraints.maxHeight * 0.9).roundToInt()
        val roomBeside = dialogMaxHeight - verticalPadding -
            (headerPlaceable?.height ?: 0) - (buttonsPlaceable?.height ?: 0)
        // fork: a phone on its side has room for the keyboard and one field
        val bodyAlone = keyboardShows && roomBeside < LeastBodyHeight.roundToPx()
        val headerHeight = if (bodyAlone) 0 else headerPlaceable?.height ?: 0
        val buttonsHeight = if (bodyAlone) 0 else buttonsPlaceable?.height ?: 0

        val bodyRoom = (dialogMaxHeight - verticalPadding - headerHeight - buttonsHeight).coerceAtLeast(0)
        val resizedBodyPlaceable = subcompose(DialogSlots.Body, body).map {
            it.measure(
                Constraints(
                    minHeight = 0,
                    maxHeight = bodyRoom,
                    maxWidth = constraints.maxWidth - horizontalPadding.coerceAtLeast(0)
                )
            )
        }.first()
        // fork: a list that a letter makes shorter doesn't make the dialog shorter: the field typed in would move
        val bodyHeight =
            if (keyboardShows) maxOf(resizedBodyPlaceable.height, tallestBody.height).coerceAtMost(bodyRoom)
            else resizedBodyPlaceable.height
        tallestBody.height = bodyHeight

        val scrollbarPlaceable = subcompose(DialogSlots.Scrollbar, scrollbar)
            .map {
                it.measure(
                    constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxHeight = resizedBodyPlaceable.height
                    )
                )
            }
            .firstOrNull()

        var heightUsed = 0
        layout(
            width = constraints.maxWidth,
            height = headerHeight + bodyHeight + buttonsHeight + verticalPadding
        ) {

            if (!bodyAlone) headerPlaceable?.let {
                it.placeRelative(x = leftPadding, y = topPadding)
                heightUsed += it.height + topPadding
            }

            resizedBodyPlaceable.placeRelative(x = leftPadding, y = heightUsed)
            heightUsed += bodyHeight

            if (!bodyAlone) buttonsPlaceable?.placeRelative(
                x = constraints.maxWidth - buttonsPlaceable.width - rightPadding,
                y = heightUsed
            )

            scrollbarPlaceable?.placeRelative(
                x = constraints.maxWidth - scrollbarPlaceable.width - 2,
                y = headerHeight + topPadding
            )
        }
    }
}

/** fork: [header] with [body] below it, which has the rest of the height; all of it when that would be too little. */
@Composable
internal fun HeaderMakesWay(
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
    keyboardShows: Boolean = keyboardShows(),
) {
    Layout(contents = listOf(header, body), modifier = Modifier.fillMaxSize()) { (headers, bodies), constraints ->
        val top = headers.map { it.measure(constraints.copy(minHeight = 0)) }
        val headerHeight = top.sumOf { it.height }
        val bodyAlone = keyboardShows && constraints.maxHeight - headerHeight < LeastBodyHeight.roundToPx()
        val bodyTop = if (bodyAlone) 0 else headerHeight.coerceAtMost(constraints.maxHeight)
        val room = constraints.maxHeight - bodyTop
        val rest = bodies.map { it.measure(constraints.copy(minHeight = 0, maxHeight = room)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (!bodyAlone) {
                var y = 0
                top.forEach { it.placeRelative(0, y); y += it.height }
            }
            rest.forEach { it.placeRelative(0, bodyTop) }
        }
    }
}

@Composable
fun DialogConfirmCancelButtons(
    confirmText: String = stringResource(Res.string.dialog_confirm),
    cancelText: String = stringResource(Res.string.dialog_cancel),
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    confirmEnabled: Boolean = true,
    showCancelButton: Boolean = true,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showCancelButton)
            ElevatedButton(
                onClick = onCancel,
                modifier = Modifier.cursorForHand()
            ) {
                Text(cancelText)
            }

        FilledTonalButton(
            onClick = onConfirm,
            enabled = confirmEnabled,
            modifier = Modifier.cursorForHand()
        ) {
            if (isLoading) CircularProgressIndicator(Modifier.size(25.dp))
            else Text(confirmText)
        }
    }
}

@Composable
fun DialogSimpleHeader(headerText: String) {
    Column {
        Text(headerText, style = MaterialTheme.typography.headlineMedium)
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
    }

}

private enum class DialogSlots {
    Header,
    Body,
    Scrollbar,
    Buttons
}