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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_client_id
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_client_secret
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_service
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_service_cloudflare
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_service_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_service_none
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_service_other
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_service_pangolin
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_token
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_token_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_token_id
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.http.FrontService
import snd.komelia.http.HeaderEntry
import snd.komelia.http.withName
import snd.komelia.http.withValue
import snd.komelia.ui.common.components.DropdownChoiceMenu
import snd.komelia.ui.common.components.LabeledEntry
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.common.components.withTextFieldNavigation
import snd.komelia.ui.platform.cursorForHand

/** "Advanced" on the sign-in form, folded unless it's used: the token of a sign-in service in front of the server. */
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
                .clickable(role = Role.Button) { open = !open }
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
        if (open) ServiceToken(headers)
    }
}

@Composable
private fun ServiceToken(headers: ExtraHeaders) {
    val service = FrontService.of(headers.entries)
    val names = FrontService.entries.associateWith { stringResource(it.label) }
    DropdownChoiceMenu(
        selectedOption = LabeledEntry(service, names.getValue(service)),
        options = names.map { (value, name) -> LabeledEntry(value, name) },
        onOptionChange = { if (it.value != service) headers.onChange(it.value.emptyHeaders()) },
        label = { Text(stringResource(Res.string.login_service)) },
        inputFieldModifier = Modifier.fillMaxWidth(),
    )
    Text(
        stringResource(
            if (service == FrontService.NONE) Res.string.login_service_desc else Res.string.login_token_desc
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    when (service) {
        FrontService.NONE -> Unit
        FrontService.CLOUDFLARE ->
            TokenFields(service, headers, Res.string.login_client_id, Res.string.login_client_secret)

        FrontService.PANGOLIN -> TokenFields(service, headers, Res.string.login_token_id, Res.string.login_token)
        FrontService.OTHER -> HeaderFields(headers)
    }
}

private val FrontService.label
    get() = when (this) {
        FrontService.NONE -> Res.string.login_service_none
        FrontService.CLOUDFLARE -> Res.string.login_service_cloudflare
        FrontService.PANGOLIN -> Res.string.login_service_pangolin
        FrontService.OTHER -> Res.string.login_service_other
    }

/** The two parts of a token whose header names are known, under the names the service calls them by. */
@Composable
private fun TokenFields(service: FrontService, headers: ExtraHeaders, id: StringResource, secret: StringResource) {
    val (idHeader, secretHeader) = service.headerNames
    for ((header, label) in listOf(idHeader to id, secretHeader to secret)) {
        val entry = headers.entries.first { it.name.trim().equals(header, ignoreCase = true) }
        ValueField(
            entry = entry,
            onChange = { new -> headers.onChange(headers.entries.map { if (it === entry) new else it }) },
            label = stringResource(label),
            hidden = header == secretHeader,
        )
    }
}

@Composable
private fun HeaderFields(headers: ExtraHeaders) {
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

/** A header's name, and its value under it. */
@Composable
private fun HeaderRow(entry: HeaderEntry, onChange: (HeaderEntry) -> Unit, onRemove: () -> Unit) {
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
            ValueField(entry, onChange, stringResource(Res.string.login_header_value), hidden = true)
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, stringResource(Res.string.login_header_remove))
        }
    }
}

/** [hidden]: like a password, unless shown. */
@Composable
private fun ValueField(entry: HeaderEntry, onChange: (HeaderEntry) -> Unit, label: String, hidden: Boolean) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = entry.value,
        onValueChange = { onChange(entry.withValue(it)) },
        visualTransformation = if (visible || !hidden) VisualTransformation.None else PasswordVisualTransformation(),
        label = { Text(label) },
        shape = MaterialTheme.shapes.large,
        singleLine = true,
        trailingIcon = if (!hidden) null else {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        stringResource(if (visible) Res.string.login_header_hide else Res.string.login_header_show),
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth().withTextFieldNavigation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}
