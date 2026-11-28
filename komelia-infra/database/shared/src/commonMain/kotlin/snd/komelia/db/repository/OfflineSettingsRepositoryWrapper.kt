// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.repository

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import snd.komelia.db.OfflineSettings
import snd.komelia.db.SettingsStateWrapper
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komga.client.user.KomgaUserId

class OfflineSettingsRepositoryWrapper(
    private val wrapper: SettingsStateWrapper<OfflineSettings>,
) : OfflineSettingsRepository {

    override fun getOfflineMode(): Flow<Boolean> {
        return combine(wrapper.mapState { it.isOfflineModeEnabled }, offlineForNow) { chosen, forNow ->
            chosen || forNow
        }.distinctUntilChanged()
    }

    private val offlineForNow = MutableStateFlow(false)

    override suspend fun goOfflineForNow() {
        offlineForNow.value = true
    }

    override suspend fun putOfflineMode(offline: Boolean) {
        wrapper.transform { it.copy(isOfflineModeEnabled = offline) }
        offlineForNow.value = false
    }

    override fun getUserId(): Flow<KomgaUserId> {
        return wrapper.mapState { it.userId }
    }

    override suspend fun putUserId(userId: KomgaUserId) {
        wrapper.transform { it.copy(userId = userId) }
    }

    override fun getDownloadDirectory(): Flow<PlatformFile> {
        return wrapper.mapState { it.downloadDirectory }
    }

    override suspend fun putDownloadDirectory(path: PlatformFile) {
        wrapper.transform { it.copy(downloadDirectory = path) }
    }

    override fun getPreferLocalContent(): Flow<Boolean> {
        return wrapper.mapState { it.preferLocalContent }
    }

    override suspend fun putPreferLocalContent(prefer: Boolean) {
        wrapper.transform { it.copy(preferLocalContent = prefer) }
    }

    override fun getServerUnreachableTimeout(): Flow<Int> {
        return wrapper.mapState { it.serverUnreachableTimeoutSeconds }
    }

    override suspend fun putServerUnreachableTimeout(seconds: Int) {
        wrapper.transform { it.copy(serverUnreachableTimeoutSeconds = seconds) }
    }

    override fun getAutoOfflineOnStartup(): Flow<Boolean> {
        return wrapper.mapState { it.autoOfflineOnStartup }
    }

    override suspend fun putAutoOfflineOnStartup(enabled: Boolean) {
        wrapper.transform { it.copy(autoOfflineOnStartup = enabled) }
    }

    override fun getCheckOutdatedDownloads(): Flow<Boolean> {
        return wrapper.mapState { it.checkOutdatedDownloads }
    }

    override suspend fun putCheckOutdatedDownloads(enabled: Boolean) {
        wrapper.transform { it.copy(checkOutdatedDownloads = enabled) }
    }

    override fun getMoveDownloadsOnLocationChange(): Flow<Boolean> {
        return wrapper.mapState { it.moveDownloadsOnLocationChange }
    }

    override suspend fun putMoveDownloadsOnLocationChange(enabled: Boolean) {
        wrapper.transform { it.copy(moveDownloadsOnLocationChange = enabled) }
    }

    override fun getWifiOnlyDownloads(): Flow<Boolean> {
        return wrapper.mapState { it.wifiOnlyDownloads }
    }

    override suspend fun putWifiOnlyDownloads(enabled: Boolean) {
        wrapper.transform { it.copy(wifiOnlyDownloads = enabled) }
    }

    override fun getKeepNextSeries(): Flow<Map<String, Int>> {
        return wrapper.mapState { it.keepNextSeries }
    }

    override suspend fun putKeepNextSeries(series: Map<String, Int>) {
        wrapper.transform { it.copy(keepNextSeries = series) }
    }

    override fun getKeepNextEnabled(): Flow<Boolean> {
        return wrapper.mapState { it.keepNextEnabled }
    }

    override suspend fun putKeepNextEnabled(enabled: Boolean) {
        wrapper.transform { it.copy(keepNextEnabled = enabled) }
    }

    override fun getKomgaCopyEnabled(): Flow<Boolean> {
        return wrapper.mapState { it.komgaCopyEnabled }
    }

    override suspend fun putKomgaCopyEnabled(enabled: Boolean) {
        wrapper.transform { it.copy(komgaCopyEnabled = enabled) }
    }

    override suspend fun resetToDefaults() {
        wrapper.transform {
            OfflineSettings(
                isOfflineModeEnabled = it.isOfflineModeEnabled,
                downloadDirectory = it.downloadDirectory,
                userId = it.userId,
                serverId = it.serverId,
            )
        }
    }
}
