// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import snd.komelia.offline.server.ServerConnections
import kotlinx.coroutines.flow.first
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.heartbeat.HeartbeatState
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.offline.user.model.accountOf
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.login.LoginScreen
import snd.komga.client.book.KomgaBookId
import kotlin.time.Duration.Companion.seconds

/** Actions behind the server heartbeat dialog: switching to offline mode. */
class ServerHeartbeatState(
    private val heartbeat: ServerHeartbeat,
    private val settingsRepository: CommonSettingsRepository,
    private val offlineSettingsRepository: OfflineSettingsRepository,
    private val offlineUserRepository: OfflineUserRepository,
    private val offlineServerRepository: OfflineMediaServerRepository,
    private val authState: KomgaAuthenticationState,
    private val notifications: AppNotifications,
    private val bookApi: KomgaBookApi,
    /** fork (several servers, step 5): the other servers signed in to */
    private val connections: ServerConnections? = null,
) {
    /** Whether another server answers: the app goes on by itself, with nothing to ask. */
    val othersAnswer: Flow<Boolean> = connections?.othersAnswer ?: flowOf(false)

    val state: StateFlow<HeartbeatState> = heartbeat.state

    /** "Go offline automatically": the app switches to the downloads by itself after the retry phase. */
    val autoOffline = offlineSettingsRepository.getAutoOfflineOnStartup()

    /** The offline user for the current server, if books from it were downloaded. */
    suspend fun findOfflineUser(): OfflineUser? {
        val url = settingsRepository.getServerUrl().first()
        val server = offlineServerRepository.findByUrl(url) ?: return null
        // fork: the account signed in now, not whichever account of this server was stored first
        return offlineUserRepository.findAll().accountOf(server.id, authState.authenticatedUser.value?.id)
    }

    /**
     * Whether [bookId] can't be opened right now: online, its content isn't on the device, and the server
     * doesn't answer. Uses the latest heartbeat result when it says the server is up, otherwise pings once.
     */
    suspend fun isBookUnavailable(bookId: KomgaBookId): Boolean {
        if (offlineSettingsRepository.getOfflineMode().first()) return false
        if (bookApi.isContentLocal(bookId)) return false
        connections?.isOtherServerDown(bookId)?.let { return it }
        if (heartbeat.state.value.serverReachable == true) return false
        return !heartbeat.checkNow()
    }

    /** Whether [bookId]'s content is on the device (reading it doesn't need the server). */
    suspend fun isLocal(bookId: KomgaBookId): Boolean = bookApi.isContentLocal(bookId)

    /**
     * Opening a downloaded book failed because its server just went away: waits until the app reads from the device
     * (another server's at once, the one shown after the retry phase) or the server answers again.
     */
    suspend fun waitForCopyOrServer() {
        heartbeat.waitUntilUpOrDown()
        delay(FALLBACK_SETTLES)
    }

    suspend fun isOffline(): Boolean = offlineSettingsRepository.getOfflineMode().first()

    suspend fun serverAnswersNow(): Boolean = heartbeat.checkNow()

    suspend fun otherServerAnswersNow(bookId: KomgaBookId): Boolean? = connections?.otherAnswersNow(bookId)

    private companion object {
        val FALLBACK_SETTLES = 1.seconds
    }

    suspend fun goOffline(navigator: Navigator) {
        notifications.runCatchingToNotifications {
            val user = findOfflineUser() ?: return@runCatchingToNotifications
            heartbeat.dismissUnreachable()
            offlineSettingsRepository.putUserId(user.id)
            offlineSettingsRepository.putOfflineMode(true)
            // fork: still opening with what was remembered (the server never answered since the start): like the
            // start-up switch before, back online by itself once it answers
            if (authState.unconfirmed.value) heartbeat.markStartupOffline() else heartbeat.markAutoOffline()
            authState.reset()
            // the login screen logs in as the offline user, like the offline user switch in settings
            navigator.replaceAll(LoginScreen())
        }
    }

    fun keepWaiting() = heartbeat.dismissUnreachable()

    /** A small notice while reading a downloaded book, so leaving the book doesn't come as a surprise. */
    fun notifyWhileReading(message: String) {
        notifications.add(snd.komelia.AppNotification.Normal(message))
    }

    /** Brings the "Can't reach the server" dialog back (Go offline / Keep waiting). */
    fun showOfflineOffer() = heartbeat.reofferUnreachable()
}
