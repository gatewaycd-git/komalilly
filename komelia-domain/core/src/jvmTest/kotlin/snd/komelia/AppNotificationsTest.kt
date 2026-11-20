// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Connection errors wake the server check instead of popping up as raw "Failed to connect" messages. */
class AppNotificationsTest {

    @Test
    fun connectionErrorWakesTheServerCheckInsteadOfAMessage() = runTest {
        val notifications = AppNotifications()
        var checks = 0
        notifications.onServerUnreachableError = { checks++ }

        notifications.addErrorNotification(IOException("Failed to connect to /10.0.0.1:25600"))

        assertEquals(1, checks)
        assertTrue(notifications.getNotifications().first().isEmpty())
    }

    @Test
    fun otherErrorsStillShow() = runTest {
        val notifications = AppNotifications()
        var checks = 0
        notifications.onServerUnreachableError = { checks++ }

        notifications.addErrorNotification(IllegalStateException("Something else broke"))

        assertEquals(0, checks)
        assertEquals(1, notifications.getNotifications().first().size)
    }

    @Test
    fun withoutAServerCheckConnectionErrorsStillShow() = runTest {
        val notifications = AppNotifications()

        notifications.addErrorNotification(IOException("Failed to connect"))

        assertEquals(1, notifications.getNotifications().first().size)
    }
}
