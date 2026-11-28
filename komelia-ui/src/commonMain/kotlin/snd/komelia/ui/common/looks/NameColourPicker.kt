// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_colour
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_colour_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_flower_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_own_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_own_name_label
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_spin
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.theme.cornerShape

/**
 * What the name-and-colour picker holds: a flower offered (spun again on request) or a name of your own, and a
 * colour. Starts on a flower when nothing was named yet; on the current name when there is one.
 */
@Stable
class NameColourState(
    initialFlower: Flower,
    ownName: String,
    initialColour: Long?,
    startOnOwnName: Boolean,
    private val taken: Collection<String>,
) {
    var flower by mutableStateOf(initialFlower)
        private set
    var ownName by mutableStateOf(ownName)
    var useOwnName by mutableStateOf(startOnOwnName)
    var colour by mutableStateOf(initialColour ?: initialFlower.colour)
        private set

    /** Another flower, with its colour. */
    fun spin() {
        flower = Flowers.spin(flower, taken)
        colour = flower.colour
        useOwnName = false
    }

    fun pickColour(value: Long) {
        colour = value
    }

    val name: String get() = if (useOwnName) ownName.trim() else flower.name
    val isValid: Boolean get() = name.isNotBlank()
}

/**
 * [currentName]: the name it has now (null: none chosen, start on a flower). [ownNameSuggestion]: what "Name it
 * yourself" starts with when there's no current name (a folder's own name, say). [taken]: names already used here,
 * not offered again while other flowers are left.
 */
@Composable
fun rememberNameColourState(
    currentName: String?,
    currentColour: Long?,
    ownNameSuggestion: String = "",
    taken: Collection<String> = emptyList(),
): NameColourState = remember(currentName, currentColour) {
    NameColourState(
        initialFlower = Flowers.all.firstOrNull { it.name == currentName } ?: Flowers.pick(taken),
        ownName = currentName ?: ownNameSuggestion,
        initialColour = currentColour,
        startOnOwnName = currentName != null && Flowers.all.none { it.name == currentName },
        taken = taken,
    )
}

/** The picker: the name in a card with its colour, the colours, and Spin again / Name it yourself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NameColourPicker(state: NameColourState, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = cornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(state.colour)),
                ) {
                    Icon(Icons.Default.LocalFlorist, null, tint = OnLookColour, modifier = Modifier.size(34.dp))
                }
                if (state.useOwnName) {
                    OutlinedTextField(
                        value = state.ownName,
                        onValueChange = { state.ownName = it },
                        label = { Text(stringResource(Res.string.looks_own_name_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = cornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(state.flower.name, style = MaterialTheme.typography.headlineMedium)
                }
                Text(
                    stringResource(Res.string.looks_colour),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Flowers.swatches.forEachIndexed { index, swatch ->
                        val selected = swatch == state.colour
                        val label = stringResource(Res.string.looks_colour_number, index + 1)
                        Box(
                            Modifier.size(44.dp)
                                .clip(CircleShape)
                                .selectable(selected = selected, role = Role.RadioButton) { state.pickColour(swatch) }
                                .semantics { contentDescription = label; this.selected = selected },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(Color(swatch))
                                    .then(
                                        if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    )
                            )
                        }
                    }
                }
            }
        }
        // side by side when there's room; one under the other in a narrow dialog (a phone held upright)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val spin = @Composable { modifier: Modifier ->
                OutlinedButton(onClick = state::spin, modifier = modifier) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Text(stringResource(Res.string.looks_spin), modifier = Modifier.padding(start = 6.dp))
                }
            }
            val ownName = @Composable { modifier: Modifier ->
                OutlinedButton(onClick = { state.useOwnName = !state.useOwnName }, modifier = modifier) {
                    if (!state.useOwnName) Icon(Icons.Default.Edit, null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(if (state.useOwnName) Res.string.looks_flower_name else Res.string.looks_own_name),
                        modifier = Modifier.padding(start = if (state.useOwnName) 0.dp else 6.dp),
                    )
                }
            }
            if (maxWidth >= 360.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    spin(Modifier.weight(1f))
                    ownName(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    spin(Modifier.fillMaxWidth())
                    ownName(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
