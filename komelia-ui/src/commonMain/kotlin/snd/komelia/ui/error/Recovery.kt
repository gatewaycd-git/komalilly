// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.recovery_at_home
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.recovery_went_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.recovery_where_it_was
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import kotlin.math.abs

/** What the app does after a fault its screen didn't get over: it starts itself again. */
enum class Recovery {
    /** On the page that was open. */
    WHERE_IT_WAS,

    /** That page may be what fails, so on Home. */
    AT_HOME,

    /** Starting again doesn't help: it says so and waits for the user. */
    STOP;

    companion object {
        /** [before]: when it failed earlier; only what was shortly before [now] counts. In milliseconds. */
        fun after(before: List<Long>, now: Long): Recovery = when (recent(before, now).size) {
            0 -> WHERE_IT_WAS
            1 -> AT_HOME
            else -> STOP
        }

        // abs: the clock can have been set back meanwhile
        fun recent(failures: List<Long>, now: Long): List<Long> = failures.filter { abs(now - it) < SHORTLY }

        private const val SHORTLY = 2 * 60_000L
    }
}

/** Says that the app started itself again, and where it is now. */
suspend fun AppNotifications.sayStartedAgain(recovery: Recovery) {
    val words = if (recovery == Recovery.WHERE_IT_WAS) Res.string.recovery_where_it_was else Res.string.recovery_at_home
    add(AppNotification.Normal(getString(words)))
}

/** Says that something in the background failed and the app went on without it. */
suspend fun AppNotifications.sayWentOn() = add(AppNotification.Error(getString(Res.string.recovery_went_on)))
