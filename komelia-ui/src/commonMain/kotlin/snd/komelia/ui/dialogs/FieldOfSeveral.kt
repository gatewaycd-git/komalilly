// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import snd.komga.client.common.PatchValue
import kotlin.reflect.KProperty

/**
 * A field in a dialog that edits several books or series at once. It opens with what they all have there, or empty
 * when they differ. Left as it opened, it changes nothing: an empty field used to be saved, which wiped what each of
 * them had.
 */
internal class FieldOfSeveral<T>(private val opened: T) {
    private var value by mutableStateOf(opened)

    operator fun getValue(owner: Any?, property: KProperty<*>): T = value
    operator fun setValue(owner: Any?, property: KProperty<*>, new: T) {
        value = new
    }

    /** What is sent for one of them: [patch] of the field's value, nothing when the field is as it opened. */
    fun <R> change(patch: (T) -> PatchValue<R>): PatchValue<R> =
        if (value == opened) PatchValue.Unset else patch(value)

    companion object {
        /** What all [items] have there, or [whenDifferent]. */
        fun <I, T> of(items: List<I>, whenDifferent: T, there: (I) -> T): FieldOfSeveral<T> =
            FieldOfSeveral(items.map(there).distinct().singleOrNull() ?: whenDifferent)
    }
}
