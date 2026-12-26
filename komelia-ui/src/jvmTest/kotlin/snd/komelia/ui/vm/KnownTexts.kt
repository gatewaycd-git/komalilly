// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_all_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_all_trash
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_no_tasks
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_server_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_tasks_cancelled
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/**
 * Reads the messages of the server's settings before a test begins. A text is read from its file the first time, which
 * the test's own clock doesn't wait for: what comes after the message was still to happen when the test looked.
 */
internal suspend fun readServerMessages() {
    listOf(
        Res.string.notice_all_scan, Res.string.notice_all_trash, Res.string.notice_no_tasks,
        Res.string.notice_server_settings,
    ).forEach { getString(it) }
    getPluralString(Res.plurals.notice_tasks_cancelled, 1, 1)
}
