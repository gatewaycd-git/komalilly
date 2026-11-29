// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class AppNotificationsTest {
    @Test
    fun `messages added at the same moment are all kept, in order`() = runBlocking {
        val notifications = AppNotifications()
        repeat(50) { notifications.add(AppNotification.Error("message $it")) }
        val shown = notifications.getNotifications().first().map { (it as AppNotification.Error).message }
        assertEquals((0 until 50).map { "message $it" }, shown)
    }
}
