// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import androidx.compose.runtime.Composable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import snd.komelia.db.DamagedDatabaseException
import snd.komelia.db.DatabaseRepair
import snd.komelia.db.RepairReport
import snd.komelia.db.Saved
import snd.komelia.ui.error.DamagedDataView
import snd.komelia.ui.error.DamagedFile
import snd.komelia.ui.error.DataKind
import snd.komelia.ui.error.RepairOutcome
import java.io.File

/**
 * fork (19 Dec, integration-test review): the start stopped at a damaged database: what happened, and the repair.
 * [onStart] starts the app again (after the repair, or without it where it can).
 */
@Composable
fun DamagedDataStart(damaged: DamagedDatabaseException, folder: File, onStart: () -> Unit, onExit: () -> Unit) {
    val repair = DatabaseRepair(folder)
    DamagedDataView(
        file = DamagedFile.valueOf(damaged.data.name),
        noticedWhileRunning = damaged.noticedWhileRunning,
        technicalDetails = damaged.stackTraceToString(),
        repair = { withContext(Dispatchers.IO) { repair.repair(damaged.data).toOutcome() } },
        onContinue = onStart,
        onNotNow = if (damaged.noticedWhileRunning) {
            {
                repair.notNow(damaged.data)
                onStart()
            }
        } else null,
        onExit = onExit,
    )
}

private fun RepairReport.toOutcome() = RepairOutcome(
    keptAt = keptAt.parent,
    whole = kinds(Saved.WHOLE),
    part = kinds(Saved.PART),
    none = kinds(Saved.NONE),
)

private fun RepairReport.kinds(saved: Saved) = groupsSaved(saved).map { DataKind.valueOf(it.name) }
