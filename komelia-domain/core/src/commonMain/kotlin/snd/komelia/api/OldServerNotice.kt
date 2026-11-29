// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.settings.CommonSettingsRepository

/** Says that a server is older than Komga 1.26.0: once for each server, also across restarts. */
class OldServerNotice(
    private val settings: CommonSettingsRepository,
    private val notifications: AppNotifications,
    /** The name the user gave the server at this address, if any. */
    private val nameOf: suspend (url: String) -> String?,
    private val scope: CoroutineScope,
) {
    private val oneAtATime = Mutex()

    fun onOldServer(url: String) {
        scope.launch {
            oneAtATime.withLock {
                if (url in settings.getOldServersTold().first()) return@withLock
                settings.addOldServerTold(url)
                val name = runCatching { nameOf(url) }.getOrNull() ?: url.substringAfter("://")
                notifications.add(
                    AppNotification.Normal(
                        "$name is older than Komga 1.26.0, so its older lookups are used. All filters work."
                    )
                )
            }
        }
    }
}
