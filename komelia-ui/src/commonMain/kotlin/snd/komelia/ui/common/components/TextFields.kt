// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_show
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.graphics.Color
import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import snd.komelia.formatDecimal
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.platform.PlatformType

@Composable
fun PasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable () -> Unit,
    supportingText: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    /** fork: Enter, or the keyboard's own button for being through */
    onDone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var passwordVisible by remember { mutableStateOf(false) }

    TextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = label,
        singleLine = true,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = if (onDone == null) ImeAction.Default else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = onDone?.let { done -> { done() } }),
        trailingIcon = {
            val image = if (passwordVisible)
                Icons.Default.Visibility
            else Icons.Default.VisibilityOff

            val description = stringResource(
                if (passwordVisible) Res.string.login_password_hide else Res.string.login_password_show
            )

            IconButton(
                onClick = { passwordVisible = !passwordVisible },
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
            ) {
                Icon(imageVector = image, description)
            }
        },
        modifier = modifier.withTextFieldNavigation(onEnterPress = onDone)
    )
}

/**
 * fork (26 Dec): on a computer this field can be typed in as soon as it is there, and again each time it is
 * [enabled] once more: after a wrong password the cursor was gone. Not on a phone, where the keyboard would come up.
 */
@Composable
fun Modifier.readyToType(enabled: Boolean = true): Modifier {
    if (LocalPlatform.current != PlatformType.DESKTOP) return this
    val field = remember { FocusRequester() }
    LaunchedEffect(enabled) { if (enabled) field.requestFocus() }
    return this.focusRequester(field)
}

@Composable
fun Modifier.withTextFieldNavigation(onEnterPress: (() -> Unit)? = null): Modifier {
    val focusManager = LocalFocusManager.current

    return this.then(
        Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

            when (event.key) {
                Key.Enter -> {
                    onEnterPress?.let { it() }
                    true
                }

                Key.Tab -> {
                    focusManager.moveFocus(FocusDirection.Next)
                    true
                }

                else -> false
            }
        }
    )
}


@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun NoPaddingTextField(
    text: String,
    placeholder: String,
    onTextChange: (String) -> Unit,
    shape: Shape = cornerShape(5.dp),
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
    trailingIcon: @Composable () -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val isFocused = interactionSource.collectIsFocusedAsState()
    val textColor =
        if (isFocused.value) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onPrimaryContainer

    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor)

    BasicTextField(
        value = text,
        onValueChange = onTextChange,
        modifier = modifier,
        singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        interactionSource = interactionSource,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions
    ) { innerTextField ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = text,
            innerTextField = innerTextField,
            placeholder = { Text(placeholder, style = textStyle) },
            enabled = true,
            singleLine = true,
            visualTransformation = VisualTransformation.None,
            interactionSource = interactionSource,
            trailingIcon = trailingIcon,
            contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(
                top = 0.dp,
                bottom = 0.dp
            ),
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = true,
                    isError = false,
                    interactionSource = interactionSource,
                    colors = colors,
                    shape = shape
                )
            }
        )
    }
}

/** fork (6 Dec): only a scheme at the start is taken off (as typed or pasted, any case, more than one too) */
private val leadingScheme = "^\\s*(?:(https?)://)+".toRegex(RegexOption.IGNORE_CASE)

/** [value] without the scheme at its start. */
internal fun withoutScheme(value: String): String = value.replaceFirst(leadingScheme, "")

/**
 * fork (6 Dec): what an edit of an address field becomes: the scheme typed or pasted at its start, if any (true for
 * https), and the edit without it, its cursor moved back by what was taken off.
 */
internal fun takeOffScheme(edit: TextFieldValue): Pair<Boolean?, TextFieldValue> {
    val match = leadingScheme.find(edit.text) ?: return null to edit
    val cut = match.range.last + 1
    val https = match.groupValues[1].equals("https", ignoreCase = true)
    fun moved(index: Int) = (index - cut).coerceAtLeast(0)
    return https to TextFieldValue(
        text = edit.text.substring(cut),
        selection = TextRange(moved(edit.selection.start), moved(edit.selection.end)),
    )
}

/**
 * fork (6 Dec): the text of an address field, kept by the field itself. Upstream showed its value with the scheme
 * taken off, rewriting the text as "http://" was typed. That value also goes up to the screen and comes back a frame
 * later, so the field was handed its old text again. Each rewrite under the keyboard restarted it, and keys still on
 * their way were lost: "http://192..." typed in one go gave "12...", "https://komga..." gave "kga...".
 * Now the text is never rewritten while it is typed in: a scheme typed or pasted at the start stays in it (the scheme
 * button hides meanwhile, see [hasOwnScheme]) and moves into the button when the field is left ([settle]). The value
 * sent is always one scheme plus the rest. An address handed in is taken only when it is new: not one this field
 * sent (those come back late, one by one or only the last); the cursor then goes to its end.
 */
internal class AddressEdit(initial: String) {
    var field by mutableStateOf(TextFieldValue(withoutScheme(initial), TextRange(withoutScheme(initial).length)))
        private set
    private var seen = initial
    private val sent = ArrayDeque<String>()

    /** Whether the text starts with a scheme of its own (typed or pasted, not settled yet). */
    val hasOwnScheme: Boolean get() = takeOffScheme(this.field).first != null

    fun shownFor(value: String): TextFieldValue {
        if (value != seen) {
            seen = value
            val echo = sent.indexOf(value)
            if (echo >= 0) {
                repeat(echo + 1) { sent.removeFirst() }
            } else {
                sent.clear()
                val text = withoutScheme(value)
                if (text != withoutScheme(field.text)) field = TextFieldValue(text, TextRange(text.length))
            }
        }
        return field
    }

    /** The value for [edit]: the scheme typed at its start, else [scheme], and the rest. */
    fun edited(edit: TextFieldValue, scheme: String): String {
        field = edit
        val (typedHttps, rest) = takeOffScheme(edit)
        val newScheme = when (typedHttps) {
            null -> scheme
            true -> "https://"
            false -> "http://"
        }
        return (newScheme + rest.text).also {
            sent.addLast(it)
            if (sent.size > MAX_UNANSWERED_EDITS) sent.removeFirst()
        }
    }

    /** The field was left: a scheme of its own moves into the button (the value already has it). */
    fun settle() {
        val (typedHttps, rest) = takeOffScheme(field)
        if (typedHttps != null) field = rest
    }
}

private const val MAX_UNANSWERED_EDITS = 64

/** An address field's [AddressEdit], with the text to show for [value] and what to do with an edit. */
@Composable
private fun rememberAddressEdit(
    value: String,
    scheme: String,
    onValueChange: (String) -> Unit,
): Triple<AddressEdit, TextFieldValue, (TextFieldValue) -> Unit> {
    val edit = remember { AddressEdit(value) }
    val currentScheme by rememberUpdatedState(scheme)
    val onChange by rememberUpdatedState(onValueChange)
    val onEdit: (TextFieldValue) -> Unit = remember(edit) { { onChange(edit.edited(it, currentScheme)) } }
    return Triple(edit, edit.shownFor(value), onEdit)
}

@Composable
fun HttpTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    supportingText: @Composable (() -> Unit)? = null,
    singleLine: Boolean = false,
    shape: Shape = OutlinedTextFieldDefaults.shape,
) {
    var isHttps by remember(value) { mutableStateOf(value.startsWith("https://")) }
    val httpText = if (isHttps) "https://" else "http://"
    val interactionSource = remember { MutableInteractionSource() }
    val (edit, shown, onEdit) = rememberAddressEdit(value, httpText, onValueChange)
    val strippedValue = withoutScheme(shown.text)
    TextField(
        value = shown,
        onValueChange = onEdit,
        modifier = modifier.onFocusChanged { if (!it.isFocused) edit.settle() },
        prefix = {
            // fork: a scheme typed at the start shows in the text until the field is left
            if (!edit.hasOwnScheme) HttpPrefixButton(
                httpText = httpText,
                https = isHttps,
                onHttpsChange = {
                    isHttps = it
                    // fork (24 Dec): httpText is still the one from before the tap here: https:// was shown and
                    // http:// handed on
                    onValueChange((if (it) "https://" else "http://") + strippedValue)
                },
                interactionSource = interactionSource
            )
        },
        label = label,
        placeholder = placeholder,
        isError = isError,
        supportingText = supportingText,
        singleLine = singleLine,
        interactionSource = interactionSource,
    )
}

@Composable
fun OutlinedHttpTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    singleLine: Boolean = false,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    /** fork: the scheme shown while the value has none yet (an empty field) */
    defaultHttps: Boolean = false,
    /** fork: http:// shows in red with an open lock, as unencrypted (the sign-in form) */
    warnInsecure: Boolean = false,
) {
    var isHttps by remember(value, defaultHttps) {
        mutableStateOf(value.startsWith("https://") || (!value.startsWith("http://") && defaultHttps))
    }
    val httpText = if (isHttps) "https://" else "http://"
    val interactionSource = remember { MutableInteractionSource() }
    val (edit, shown, onEdit) = rememberAddressEdit(value, httpText, onValueChange)
    val strippedValue = withoutScheme(shown.text)

    OutlinedTextField(
        value = shown,
        onValueChange = onEdit,
        modifier = modifier.onFocusChanged { if (!it.isFocused) edit.settle() },
        prefix = {
            // fork: a scheme typed at the start shows in the text until the field is left
            if (!edit.hasOwnScheme) HttpPrefixButton(
                httpText = httpText,
                https = isHttps,
                warnInsecure = warnInsecure,
                onHttpsChange = {
                    isHttps = it
                    // fork (24 Dec): httpText is still the one from before the tap here: https:// was shown and
                    // http:// handed on
                    onValueChange((if (it) "https://" else "http://") + strippedValue)
                },
                interactionSource = interactionSource
            )
        },
        label = label,
        placeholder = placeholder,
        supportingText = supportingText,
        singleLine = singleLine,
        shape = shape,
    )
}

@Composable
private fun HttpPrefixButton(
    httpText: String,
    https: Boolean,
    onHttpsChange: (Boolean) -> Unit,
    interactionSource: MutableInteractionSource?,
    warnInsecure: Boolean = false,
) {
    val insecure = warnInsecure && !https
    Row(
        modifier = Modifier
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current
            ) { onHttpsChange(!https) }
            .clip(MaterialTheme.shapes.small)
            .background(
                if (insecure) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .2f)
            )
            .pointerHoverIcon(PointerIcon.Hand)
    ) {
        Icon(
            if (https) Icons.Default.Lock else Icons.Default.LockOpen,
            contentDescription = null,
            tint = when {
                https -> MaterialTheme.colorScheme.tertiary
                insecure -> MaterialTheme.colorScheme.onErrorContainer
                else -> LocalContentColor.current
            }
        )
        Text(httpText, color = if (insecure) MaterialTheme.colorScheme.onErrorContainer else Color.Unspecified)
    }
}


@Composable
fun NumberField(
    value: Int?,
    onValueChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = TextFieldDefaults.shape,
    colors: TextFieldColors = TextFieldDefaults.colors()
) {
    TextField(
        value = value?.toString() ?: "",
        onValueChange = { newValue ->
            if (newValue.isBlank()) onValueChange(null)
            else newValue.toIntOrNull()?.let { onValueChange(it) }
        },
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = interactionSource,
        shape = shape,
        colors = colors
    )
}


@Composable
fun NumberFieldWithIncrements(
    value: Float?,
    onvValueChange: (Float) -> Unit,
    label: @Composable (() -> Unit)? = null,
    stepSize: Float,
    minValue: Float,
    maxValue: Float,
    digitsAfterDecimal: Int,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
    ) {
        var isTextFieldBlank by remember(value) { mutableStateOf(false) }
        val valueString = remember(value) { value?.formatDecimal(digitsAfterDecimal) ?: "" }
        OutlinedTextField(
            value = if (isTextFieldBlank) "" else valueString,
            onValueChange = { newValue ->
                if (newValue.isBlank()) {
                    isTextFieldBlank = true
                } else {
                    isTextFieldBlank = false
                    val newFloat = newValue.toFloatOrNull() ?: return@OutlinedTextField
                    onvValueChange(newFloat.coerceIn(minValue, maxValue))
                }
            },
            enabled = value != null,
            label = label,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f, false)
        )
        Column(Modifier.widthIn(min = 25.dp)) {
            val ripple = ripple()
            Icon(
                imageVector = Icons.Default.ArrowUpward,
                contentDescription = null,
                modifier = Modifier
                    .size(25.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .indication(remember { MutableInteractionSource() }, ripple)
                    .doWhilePointerPressed { value?.let { onvValueChange((it + stepSize).coerceAtMost(maxValue)) } }
                    .clip(cornerShape(5.dp))
                    .clickable(enabled = value != null) { }
            )
            Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = null,
                modifier = Modifier
                    .size(25.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .indication(remember { MutableInteractionSource() }, ripple)
                    .doWhilePointerPressed { value?.let { onvValueChange((it - stepSize).coerceAtLeast(minValue)) } }
                    .clip(cornerShape(5.dp))
                    .clickable(enabled = value != null) { }
            )
        }
    }
}

private fun Modifier.doWhilePointerPressed(
    action: () -> Unit,
): Modifier = composed {
    var isPointerPressed by remember { mutableStateOf(false) }
    val currentAction by rememberUpdatedState(action)

    LaunchedEffect(isPointerPressed) {
        if (!isPointerPressed) return@LaunchedEffect
        withContext(Dispatchers.Default) {
            currentAction()
            delay(200)
            while (isActive) {
                currentAction()
                delay(10)
            }
        }
    }

    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                when (event.type) {
                    PointerEventType.Press -> isPointerPressed = true
                    PointerEventType.Release -> isPointerPressed = false

                }
            }
        }
    }
}
