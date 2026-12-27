// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_advanced
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_header_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_header_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_header_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_header_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_header_show
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_header_value
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.http.HeaderEntry
import snd.komelia.http.withName
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.common.components.withTextFieldNavigation
import snd.komelia.ui.platform.cursorForHand

/** "Advanced" on the sign-in form, folded unless it's used: the headers of a sign-in service's token. */
@Composable
internal fun LoginAdvanced(headers: ExtraHeaders) {
    var open by rememberSaveable { mutableStateOf(false) }
    // those known for the server are read a moment after the form shows
    LaunchedEffect(headers.entries.isEmpty()) { if (headers.entries.isNotEmpty()) open = true }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button) {
                    open = !open
                    if (open && headers.entries.isEmpty()) headers.onChange(listOf(HeaderEntry()))
                }
                .cursorForHand(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(Res.string.login_advanced),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
        if (open) HeaderFields(headers)
    }
}

@Composable
private fun HeaderFields(headers: ExtraHeaders) {
    Text(stringResource(Res.string.login_headers_title), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(Res.string.login_headers_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    headers.entries.forEachIndexed { index, entry ->
        HeaderRow(
            entry = entry,
            onChange = { new ->
                headers.onChange(headers.entries.mapIndexed { i, old -> if (i == index) new else old })
            },
            onRemove = { headers.onChange(headers.entries.filterIndexed { i, _ -> i != index }) },
        )
    }
    TextButton(onClick = { headers.onChange(headers.entries + HeaderEntry()) }) {
        Icon(Icons.Default.Add, contentDescription = null)
        Text(stringResource(Res.string.login_header_add), Modifier.padding(start = 8.dp))
    }
}

/** A header's name, and under it its value, hidden like a password unless shown. */
@Composable
private fun HeaderRow(entry: HeaderEntry, onChange: (HeaderEntry) -> Unit, onRemove: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = entry.name,
                onValueChange = { onChange(entry.withName(it)) },
                label = { Text(stringResource(Res.string.login_header_name)) },
                shape = MaterialTheme.shapes.large,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().withTextFieldNavigation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
            OutlinedTextField(
                value = entry.value,
                onValueChange = { onChange(entry.copy(value = it)) },
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                label = { Text(stringResource(Res.string.login_header_value)) },
                shape = MaterialTheme.shapes.large,
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            stringResource(if (visible) Res.string.login_header_hide else Res.string.login_header_show),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().withTextFieldNavigation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, stringResource(Res.string.login_header_remove))
        }
    }
}
