// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import com.dokar.sonner.Toast
import com.dokar.sonner.ToastType
import snd.komelia.AppNotification
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

fun AppNotification.toToast(): Toast {
    return when (this) {
        is AppNotification.Error -> toast(message, ToastType.Error, atLeast = 5.seconds)
        is AppNotification.Success -> toast(message, ToastType.Success, atLeast = 4.seconds)
        is AppNotification.Normal -> toast(message, ToastType.Normal, atLeast = 3.seconds)
    }
}

private fun AppNotification.toast(message: String, type: ToastType, atLeast: Duration) =
    Toast(id = id, message = message, type = type, duration = maxOf(atLeast, timeToRead(message)))

/** fork (12 Dec): long enough to notice and read it: two sentences were gone after 3 seconds like two words were. */
internal fun timeToRead(text: String): Duration =
    (NOTICING + PER_CHARACTER * text.length).coerceAtMost(LONGEST)

private val NOTICING = 1.5.seconds
private val PER_CHARACTER = 70.milliseconds
private val LONGEST = 10.seconds
