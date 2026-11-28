// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.settings

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import snd.komga.client.user.KomgaUserId

interface OfflineSettingsRepository {
    fun getOfflineMode(): Flow<Boolean>
    suspend fun putOfflineMode(offline: Boolean)

    /**
     * fork: offline by itself, because no server answered: not stored, so the app tries the servers again when it's
     * started the next time. [putOfflineMode], either way, ends it.
     */
    suspend fun goOfflineForNow()
    fun getUserId(): Flow<KomgaUserId>
    suspend fun putUserId(userId: KomgaUserId)

    fun getDownloadDirectory(): Flow<PlatformFile>
    suspend fun putDownloadDirectory(path: PlatformFile)

    fun getPreferLocalContent(): Flow<Boolean>
    suspend fun putPreferLocalContent(prefer: Boolean)

    /** Seconds without a server response before offering to switch to offline mode. */
    fun getServerUnreachableTimeout(): Flow<Int>
    suspend fun putServerUnreachableTimeout(seconds: Int)

    /** Whether to go offline automatically when the server can't be reached at startup. */
    fun getAutoOfflineOnStartup(): Flow<Boolean>
    suspend fun putAutoOfflineOnStartup(enabled: Boolean)

    /** Whether to offer downloading an update when opening a downloaded book that is older than the server's. */
    fun getCheckOutdatedDownloads(): Flow<Boolean>
    suspend fun putCheckOutdatedDownloads(enabled: Boolean)

    /** Move downloaded books to the new storage location when it changes. On by default. */
    fun getMoveDownloadsOnLocationChange(): Flow<Boolean>
    suspend fun putMoveDownloadsOnLocationChange(enabled: Boolean)

    /** Android: only download over Wi-Fi (unmetered networks). On by default. */
    fun getWifiOnlyDownloads(): Flow<Boolean>
    suspend fun putWifiOnlyDownloads(enabled: Boolean)

    /** Series id -> how many unfinished books to keep downloaded ahead ("keep next books downloaded"). */
    fun getKeepNextSeries(): Flow<Map<String, Int>>
    suspend fun putKeepNextSeries(series: Map<String, Int>)

    /** Experimental feature switch for "keep next books downloaded"; off by default. */
    fun getKeepNextEnabled(): Flow<Boolean>
    suspend fun putKeepNextEnabled(enabled: Boolean)

    /** fork: keep a details-only copy of the Komga libraries on the device (on by default) */
    fun getKomgaCopyEnabled(): Flow<Boolean>
    suspend fun putKomgaCopyEnabled(enabled: Boolean)

    /**
     * fork: "Reset all to system defaults". Stays as it is: being offline or not, the account, the sync dates and where
     * downloads are stored.
     */
    suspend fun resetToDefaults()
}
