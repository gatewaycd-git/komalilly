// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.serialization.Serializable
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.user.KomgaUserId
import kotlin.time.Instant

@Serializable
data class OfflineSettings(
    val isOfflineModeEnabled: Boolean = false,
    val downloadDirectory: PlatformFile ,
    val userId: KomgaUserId = OfflineUser.ROOT,
    val serverId: OfflineMediaServerId? = null,
    val readProgressSyncDate: Instant? = null,
    val dataSyncDate: Instant? = null,
    /** Read downloaded books from the device even when online. On by default. */
    val preferLocalContent: Boolean = true,
    val serverUnreachableTimeoutSeconds: Int = 15,
    val autoOfflineOnStartup: Boolean = true,
    val checkOutdatedDownloads: Boolean = false,
    /** Android: downloads wait for Wi-Fi (an unmetered network). */
    val wifiOnlyDownloads: Boolean = true,
    val moveDownloadsOnLocationChange: Boolean = true,
    /** Series id -> how many unfinished books to keep downloaded ahead ("keep next books downloaded"). */
    val keepNextSeries: Map<String, Int> = emptyMap(),
    /** Experimental: "keep next books downloaded" is switched on in Settings > Experimental. */
    val keepNextEnabled: Boolean = false,
    /** Keep a details-only copy of the Komga libraries on the device (for "All libraries"). On by default. */
    val komgaCopyEnabled: Boolean = true,
)
