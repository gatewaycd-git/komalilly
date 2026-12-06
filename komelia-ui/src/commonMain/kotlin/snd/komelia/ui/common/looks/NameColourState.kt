// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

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
    private val taken: Collection<TakenLook>,
) {
    var flower by mutableStateOf(initialFlower)
        private set
    var ownName by mutableStateOf(ownName)
    var useOwnName by mutableStateOf(startOnOwnName)
    var colour by mutableLongStateOf(initialColour ?: initialFlower.colour)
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
 * yourself" starts with when there's no current name (a folder's own name, say). [taken]: the names and
 * colours already used here, not offered again while others are left.
 */
@Composable
fun rememberNameColourState(
    currentName: String?,
    currentColour: Long?,
    ownNameSuggestion: String = "",
    taken: Collection<TakenLook> = emptyList(),
): NameColourState = remember(currentName, currentColour) {
    NameColourState(
        initialFlower = Flowers.all.firstOrNull { it.name == currentName } ?: Flowers.pick(taken),
        ownName = currentName ?: ownNameSuggestion,
        initialColour = currentColour,
        startOnOwnName = currentName != null && Flowers.all.none { it.name == currentName },
        taken = taken,
    )
}

