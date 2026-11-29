// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.finder.FinderSource
import snd.komelia.finder.KeyCheck
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.hub.GroupLabel
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubSwitchRow
import snd.komelia.ui.settings.hub.RowDivider

/** Settings › Find details: on/off (off by default), the sources, the ComicVine key, and what gets sent. */
class FindDetailsSettingsScreen : Screen {
    @Composable
    override fun Content() {
        val factory = LocalViewModelFactory.current.findDetailsModels
        val vm = rememberScreenModel { factory.getFindDetailsSettingsViewModel() }
        var showHelp by remember { mutableStateOf(false) }
        var showKeyHelp by remember { mutableStateOf(false) }

        SettingsScreenContainer(stringResource(Res.string.find_details_title)) {
            FindDetailsSettingsContent(
                enabled = vm.enabled.collectAsState().value,
                onEnabledChange = { vm.setEnabled(it) },
                sources = vm.sources.collectAsState().value,
                onSourceChange = { s, on -> vm.setSource(s, on) },
                showSensitive = vm.showSensitive.collectAsState().value,
                onShowSensitiveChange = { vm.setShowSensitive(it) },
                hasKey = vm.hasKey.collectAsState().value,
                keyStatus = vm.keyStatus.collectAsState().value,
                onSaveKey = { vm.saveKey(it) },
                onRemoveKey = { vm.removeKey() },
                onWhatIsThis = { showHelp = true },
                onHowToGetKey = { showKeyHelp = true },
            )
        }
        if (showHelp) FindDetailsHelpDialog(
            onDismiss = { showHelp = false },
            onHowToGetKey = { showHelp = false; showKeyHelp = true },
        )
        if (showKeyHelp) ComicVineKeyHelpDialog(onDismiss = { showKeyHelp = false })
    }
}

@Composable
fun FindDetailsSettingsContent(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    sources: Set<FinderSource>,
    onSourceChange: (FinderSource, Boolean) -> Unit,
    showSensitive: Boolean,
    onShowSensitiveChange: (Boolean) -> Unit,
    hasKey: Boolean,
    keyStatus: KeyStatus,
    onSaveKey: (String) -> Unit,
    onRemoveKey: () -> Unit,
    onWhatIsThis: () -> Unit,
    onHowToGetKey: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(
            stringResource(Res.string.find_details_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onWhatIsThis) { Text(stringResource(Res.string.find_details_what_is_this)) }
    }
    HubGroup {
        HubSwitchRow(
            stringResource(Res.string.find_details_switch),
            stringResource(Res.string.find_details_switch_desc),
            enabled,
            onEnabledChange,
        )
    }

    GroupLabel(stringResource(Res.string.find_details_sources))
    HubGroup {
        SourceRow(FinderSource.ANILIST, Res.string.find_details_anilist_desc, sources, enabled, onSourceChange)
        RowDivider()
        SourceRow(
            FinderSource.MANGAUPDATES, Res.string.find_details_mangaupdates_desc, sources, enabled, onSourceChange,
        )
        RowDivider()
        SourceRow(FinderSource.COMICVINE, Res.string.find_details_comicvine_desc, sources, enabled, onSourceChange)
        ComicVineKeyField(
            enabled = enabled && FinderSource.COMICVINE in sources,
            hasKey = hasKey,
            status = keyStatus,
            warnMissing = enabled && FinderSource.COMICVINE in sources && !hasKey,
            onSave = onSaveKey,
            onRemove = onRemoveKey,
            onHowToGetKey = onHowToGetKey,
        )
    }

    GroupLabel(stringResource(Res.string.find_details_results))
    HubGroup {
        HubSwitchRow(
            stringResource(Res.string.find_details_sensitive),
            stringResource(Res.string.find_details_sensitive_desc),
            showSensitive,
            onShowSensitiveChange,
            enabled = enabled,
        )
    }

    WhatIsSent()
}

@Composable
private fun SourceRow(
    source: FinderSource,
    description: StringResource,
    sources: Set<FinderSource>,
    enabled: Boolean,
    onChange: (FinderSource, Boolean) -> Unit,
) {
    HubSwitchRow(
        source.displayName,
        stringResource(description),
        source in sources,
        { onChange(source, it) },
        enabled = enabled,
    )
}

/**
 * The ComicVine key: pasted, saved and checked at once. A saved key is never shown again (only that one is saved);
 * pasting a new one replaces it.
 */
@Composable
private fun ComicVineKeyField(
    /** Find details and ComicVine are on: only then can a key be pasted and checked (checking sends it). */
    enabled: Boolean,
    hasKey: Boolean,
    status: KeyStatus,
    warnMissing: Boolean,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onHowToGetKey: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.trim() },
            label = {
                val label = if (hasKey) Res.string.find_details_key_new_label else Res.string.find_details_key_label
                Text(stringResource(label))
            },
            singleLine = true,
            enabled = enabled,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(
                            if (visible) Res.string.find_details_key_hide else Res.string.find_details_key_show
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (hasKey && text.isEmpty() && status !is KeyStatus.Checked) {
            Text(
                stringResource(Res.string.find_details_key_saved),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        KeyStatusLine(status)
        if (warnMissing && status !is KeyStatus.Checking) {
            Text(
                stringResource(Res.string.find_details_key_missing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = { onSave(text); text = ""; visible = false },
                enabled = enabled && text.isNotBlank() && status !is KeyStatus.Checking,
            ) { Text(stringResource(Res.string.find_details_key_save)) }
            if (hasKey) TextButton(onClick = onRemove) { Text(stringResource(Res.string.find_details_key_remove)) }
        }
        TextButton(onClick = onHowToGetKey) { Text(stringResource(Res.string.find_details_key_how)) }
    }
}

@Composable
private fun KeyStatusLine(status: KeyStatus) {
    val (text, isError) = when (status) {
        KeyStatus.None -> return
        KeyStatus.Checking -> Res.string.find_details_key_checking to false
        KeyStatus.Removed -> Res.string.find_details_key_removed to false
        is KeyStatus.Checked -> when (status.result) {
            KeyCheck.WORKS -> Res.string.find_details_key_works to false
            KeyCheck.REFUSED -> Res.string.find_details_key_refused to true
            KeyCheck.NO_CONNECTION -> Res.string.find_details_key_no_connection to true
            KeyCheck.COULD_NOT_CHECK -> Res.string.find_details_key_unchecked to true
        }
    }
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun WhatIsSent() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(top = 16.dp).fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer, cornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(Res.string.find_details_sent_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                stringResource(Res.string.find_details_sent),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}
