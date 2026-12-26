// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import snd.komelia.ui.common.components.ChipText
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_date_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_date_clear
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_date_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.edit_date_pick
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.StateHolder
import snd.komelia.ui.common.components.LockIcon
import snd.komelia.ui.common.components.TextButton
import kotlin.time.Instant

/**
 * A date field for the edit dialogs: the date is chosen in a calendar, never typed, so it's always a real date.
 * Tapping the field opens the calendar; the cross clears it (no date).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockableDateField(
    date: LocalDate?,
    onDateChange: (LocalDate?) -> Unit,
    label: String,
    lock: StateHolder<Boolean>,
    modifier: Modifier = Modifier,
) {
    var picking by remember { mutableStateOf(false) }
    Row(modifier) {
        LockIcon(lock)
        TextField(
            value = date?.toString() ?: "",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { ChipText(label) },
            placeholder = { Text(stringResource(Res.string.edit_date_pick)) },
            trailingIcon = {
                if (date != null) {
                    IconButton(onClick = { onDateChange(null).also { if (!lock.value) lock.setValue(true) } }) {
                        Icon(Icons.Default.Clear, stringResource(Res.string.edit_date_clear))
                    }
                } else {
                    IconButton(onClick = { picking = true }) {
                        Icon(Icons.Default.DateRange, stringResource(Res.string.edit_date_pick))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().pointerInput(date) {
                // a read-only text field swallows clicks: watch them before it does
                awaitEachGesture {
                    awaitFirstDown(pass = PointerEventPass.Initial)
                    if (waitForUpOrCancellation(pass = PointerEventPass.Initial) != null) picking = true
                }
            },
        )
    }
    if (picking) {
        // the calendar works in UTC midnights
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        onDateChange(Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date)
                        if (!lock.value) lock.setValue(true) // fork: a changed field is locked
                    }
                    picking = false
                }) { Text(stringResource(Res.string.edit_date_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(Res.string.edit_date_cancel)) }
            },
        ) { DatePicker(state) }
    }
}
