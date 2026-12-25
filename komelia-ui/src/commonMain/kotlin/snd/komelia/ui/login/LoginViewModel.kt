// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import snd.komelia.offline.api.OfflineUserApi
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import snd.komelia.ui.error.certificateWordsText
import snd.komelia.http.isCertificateFailure
import snd.komelia.http.CertificateChecks
import snd.komelia.heartbeat.isSignInRefused
import snd.komelia.offline.isSignInPageInFront
import snd.komelia.ui.error.plainErrorText
import snd.komelia.offline.local.LocalDevice
import cafe.adriel.voyager.core.model.StateScreenModel
import snd.komelia.offline.local.LocalLibraries
import cafe.adriel.voyager.core.model.screenModelScope
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_startup_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_cancel_error
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_invalid_credentials
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_api_key_missing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_api_key_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_server_not_secure
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_server_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_unexpected_response
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_plain_http_off
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_still_on_device
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode.Companion.NotFound
import io.ktor.http.HttpStatusCode.Companion.Unauthorized
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import snd.komga.client.user.KomgaUser
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_already_added
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_not_kept
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_ran_out
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.heartbeat.isPlainHttpOnlyServer
import snd.komelia.heartbeat.isServerUnreachable
import snd.komelia.http.ApiKeyStore
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.http.PlainHttpNotAllowedException
import snd.komelia.http.needsPlainHttp
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.offline.user.model.accountOf
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.SecretsRepository
import snd.komelia.remembered.RememberedStart
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.common.looks.TakenLook
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.user.KomgaUserId

private val logger = KotlinLogging.logger("snd.komelia.ui.login.LoginViewModel")

class LoginViewModel(
    private val settingsRepository: CommonSettingsRepository,
    private val secretsRepository: SecretsRepository,
    private val apiKeyStore: ApiKeyStore,
    private val komgaUserApi: Flow<KomgaUserApi>,
    private val komgaLibraryApi: Flow<KomgaLibraryApi>,
    private val komgaAuthState: KomgaAuthenticationState,
    private val notifications: AppNotifications,
    private val platform: PlatformType,

    private val offlineUserRepository: OfflineUserRepository?,
    private val offlineServerRepository: OfflineMediaServerRepository?,
    private val offlineSettingsRepository: OfflineSettingsRepository?,
    private val offlineLibraries: (suspend () -> List<KomgaLibrary>)?,
    private val serverHeartbeat: ServerHeartbeat?,
    /** fork: for adding a local library from the welcome and sign-in screens */
    val localLibraries: LocalLibraries? = null,
    /** fork (several servers, step 1): records each sign-in, so the server can be switched back to without one */
    private val savedServers: SavedServers? = null,
    private val switchServer: (suspend (url: String, username: String?) -> Unit)? = null,
    /** fork (several servers, step 8): whether the server at this address refuses its kept sign-in */
    private val refusesSignIn: (url: String) -> Boolean = { false },
    /** fork: the account and libraries kept from the last time, to open with before the server answers */
    private val rememberedStart: RememberedStart? = null,
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {

    /**
     * fork (several servers, step 1): signed in by hand to a server that has no name yet: the naming step shows
     * before the app opens.
     */
    val namingServer = MutableStateFlow<OfflineMediaServer?>(null)

    /** fork: the sign-in made by itself at start-up, while it runs; Try again on the waiting screen ends it first. */
    private var autoLoginJob: Job? = null

    /** fork: Try again on the waiting screen: [waitAttempt] grows, so the wait starts over from "Hold on…". */
    val waitAttempt = MutableStateFlow(0)

    /**
     * fork: the start-up sign-in is running: the waiting screen shows (the bud), not the spinner a sign-in from the
     * form shows.
     */
    val startupWait = MutableStateFlow(true)

    /**
     * fork (several servers, step 1): adding another server from Settings: the address and account of the one used
     * before (Back returns to it), else null.
     */
    val addingFrom = MutableStateFlow<Pair<String, String>?>(null)

    /** fork (several servers, step 1): the other servers a sign-in is kept for (the sign-in pages offer them). */
    val signedInElsewhere = MutableStateFlow<List<OfflineMediaServer>>(emptyList())

    /** fork: false: there is nowhere to keep sign-ins; the form says so. */
    val keepsSignIns: Boolean get() = secretsRepository.keepsSignIns

    /** fork: agreed to on the form: the sign-in is kept for the next start. Never without being asked for. */
    val keepSignedIn = MutableStateFlow(false)

    /** fork (several servers, step 6): the server signed in to as someone else, while it's asked whether to switch. */
    val switchingAccount = MutableStateFlow<OfflineMediaServer?>(null)

    /** The names and colours other servers have, not offered again. */
    val takenServerLooks = MutableStateFlow<List<TakenLook>>(emptyList())

    var url = MutableStateFlow("")
    var user = MutableStateFlow("")
    var password = MutableStateFlow("")
    var apiKey = MutableStateFlow("")

    /**
     * fork (19 Dec): the form asks for an API key instead of a username and password. It opens that way for a server
     * that was signed in to with a key (one that ran out, say).
     */
    val useApiKey = MutableStateFlow(false)
    var userLoginError = MutableStateFlow<String?>(null)
    var autoLoginError = MutableStateFlow<String?>(null)
    val offlineIsAvailable = MutableStateFlow(false)
    private val offlineUser = MutableStateFlow<OfflineUser?>(null)
    /** fork: the one account with data on this device, if there is just one (then no account picker). */
    private val onlyOfflineAccount = MutableStateFlow<OfflineUser?>(null)

    /** fork: this device has local libraries: the sign-in pages offer to open them, no server needed. */
    val hasLocalLibraries = MutableStateFlow(false)

    /** The startup login failed because the server didn't answer (not e.g. a wrong password). */
    val autoLoginUnreachable = MutableStateFlow(false)

    /** The same of the last sign-in by hand. */
    val userLoginUnreachable = MutableStateFlow(false)

    /** fork: the form was sent and there is no answer yet (a server that can't be reached takes its time). */
    val isSigningIn = MutableStateFlow(false)
    val canGoOfflineAsCurrentUser = offlineUser.map { it != null }

    private val hasLanPermission = MutableStateFlow(false)

    /** The "Allow insecure connections" switch (plain http://) under the address (off by default). */
    // fork: changed on screen at once and saved after. Read back from the saved setting, flipping it on changed the
    // address to http:// a moment before the switch counted as on, and "Insecure connections are off" flashed
    // under the address (the form grew and shrank)
    val allowPlainHttp = MutableStateFlow(false)

    init {
        settingsRepository.getAllowPlainHttp().onEach { allowPlainHttp.value = it }.launchIn(screenModelScope)
    }

    fun setAllowPlainHttp(allow: Boolean) {
        allowPlainHttp.value = allow
        screenModelScope.launch {
            settingsRepository.putAllowPlainHttp(allow)
            if (allow && userLoginError.value == getString(Res.string.login_plain_http_off)) userLoginError.value = null
        }
    }

    /** An http:// address while plain HTTP is off: say so instead of trying. */
    private suspend fun refusePlainHttp(): Boolean {
        if (!needsPlainHttp(url.value)) return false
        val known = savedServers?.findByUrl(url.value)?.plainHttpAllowed
        if (known == true) return false
        if (allowPlainHttp.value) {
            // fork (several servers, step 6): this server's own choice; a new one gets it once signed in
            savedServers?.setPlainHttpAllowed(url.value, true)
            return false
        }
        userLoginError.value = getString(Res.string.login_plain_http_off)
        mutableState.value = LoadState.Error(PlainHttpNotAllowedException(url.value))
        return true
    }

    fun initialize(hasLanPermission: Boolean, addingServer: Boolean = false, signInTo: OfflineMediaServer? = null) {
        this.hasLanPermission.value = hasLanPermission

        if (state.value !is Uninitialized) return
        // adding one more, or signing in to one again: every server is shown all along, and Back returns to them
        if (!addingServer) loadSignedInElsewhere()
        if (addingServer) {
            startupWait.value = false
            startAddingServer(signInTo)
            // fork: also here: Back from this form can end on the welcome page, which offers them
            screenModelScope.launch { loadDeviceOptions() }
            return
        }

        screenModelScope.launch {
            url.value = settingsRepository.getServerUrl().first()
            user.value = settingsRepository.getCurrentUser().first()
            val lastSignIn = user.value
            // fork: signed out (no cookie), the address and username stay filled in, so signing back in takes only
            // the password; they were cleared, and after Sign out both had to be typed again
            val cookie = secretsRepository.getCookie(url.value)

            // fork: on a fresh install the stored address and username are upstream's samples
            // ("http://localhost:25600", "admin@example.org"), shown as if typed; start with empty fields instead
            // (the address field shows "localhost:25600" as a hint). Anything really used stays filled in.
            if (cookie == null && url.value == SAMPLE_SERVER_URL && user.value == SAMPLE_USERNAME) {
                url.value = ""
                user.value = ""
            }

            val offlineUsers = loadDeviceOptions()
            val offlineServer = offlineServerRepository?.findByUrl(url.value)
            // fork: the account last used offline, or the one last signed in, not just the first stored
            val lastOffline = offlineSettingsRepository?.getUserId()?.first()
            offlineUser.value = offlineServer?.let { offlineUsers.accountOf(it.id, lastOffline, lastSignIn) }
            val isOffline = offlineSettingsRepository?.getOfflineMode()?.first() ?: false
            signInByItselfOrAsk(isOffline, cookie)
        }
    }

    /**
     * fork: what this device has to read without a server: accounts with downloads ("Use offline") and local
     * libraries. Returns every offline user.
     */
    private suspend fun loadDeviceOptions(): List<OfflineUser> {
        val offlineUsers = offlineUserRepository?.findAll() ?: emptyList()
        // (the root user and the local-libraries owner aren't accounts to pick; counting the owner offered
        // "Use offline" on a fresh install, leading to an account picker with nothing in it)
        val accounts = offlineUsers.filter { it.id != OfflineUser.ROOT && it.id != LocalDevice.USER_ID }
        offlineIsAvailable.value = accounts.isNotEmpty()
        onlyOfflineAccount.value = accounts.singleOrNull()
        hasLocalLibraries.value = try {
            localLibraries?.overview()?.isNotEmpty() == true
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logger.warn(e) { "Couldn't list the local libraries" }
            false
        }
        return offlineUsers
    }

    /** fork (several servers, step 1): the other servers still signed in, for "Continue with …" on these pages. */
    private fun loadSignedInElsewhere() = screenModelScope.launch {
        runCatching {
            // the one this form is for isn't "still signed in"; another that refuses its sign-in isn't either
            val formIsFor = settingsRepository.getServerUrl().first()
            val kept = savedServers?.let { it.refresh(); it.all.value }.orEmpty()
            signedInElsewhere.value = kept.filter {
                it.signedIn && it.url != formIsFor && !refusesSignIn(it.url) && hasSignIn(it.url)
            }.sortedBy { (it.name ?: it.url).lowercase() }
        }
    }

    /** fork (several servers, step 1): "Another Komga server": an empty form; Back returns to the server before. */
    private fun startAddingServer(signInTo: OfflineMediaServer?) = screenModelScope.launch {
        val previousUrl = settingsRepository.getServerUrl().first()
        // fork: the app was offline (downloads, or this device's local libraries): Back returns there
        addingFromOffline = try {
            offlineSettingsRepository?.takeIf { it.getOfflineMode().first() }?.getUserId()?.first()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // adding goes on; Back then returns to the server used before
            logger.warn(e) { "Couldn't read whether the app was offline" }
            null
        }
        addingFrom.value = previousUrl to settingsRepository.getCurrentUser().first()
        // fork (several servers, step 6): signing in again to a server whose sign-in ran out: its address filled in
        url.value = signInTo?.url.orEmpty()
        user.value = signInTo?.username.orEmpty()
        signInTo?.plainHttpAllowed?.let { allowPlainHttp.value = it }
        useApiKey.value = apiKeyStore.hasKey(url.value)
        mutableState.value = LoadState.Error(RuntimeException("Adding a server"))
    }

    /** At start: signs in by itself with the kept sign-in (or offline), else shows the sign-in pages. */
    private suspend fun signInByItselfOrAsk(isOffline: Boolean, cookie: String?) {
        val byItself = when (platform) {
            MOBILE, DESKTOP -> isOffline || hasKeptSignIn(cookie)
            WEB_KOMF -> apiKeyStore.apiKey != null
        }
        if (byItself) {
            if (!isOffline && openRemembered()) return
            mutableState.value = LoadState.Loading
            startAutoLogin()
        } else {
            // the form says so, rather than the welcome page, as if nothing had ever been set up
            if (wasNotToBeKept()) userLoginError.value = getString(Res.string.login_not_kept, serverName(url.value))
            startupWait.value = false
            mutableState.value = LoadState.Error(RuntimeException("Not logged in"))
        }
    }

    /** Signed in to the server used last, and never signed out of it, but the sign-in was not to be kept. */
    private suspend fun wasNotToBeKept(): Boolean = try {
        savedServers?.refresh()
        savedServers?.all?.value.orEmpty().any { it.signedIn && it.url == url.value }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        logger.warn(e) { "Couldn't read which servers were signed in to" }
        false
    }

    /**
     * fork: the server answered the last time: the app opens at once with the account and the libraries it gave then,
     * and asks it in the background (MainScreenViewModel). Not when its sign-in is known to be refused (the form says
     * so, as before). Returns whether it opened.
     */
    private suspend fun openRemembered(): Boolean {
        if (platform == WEB_KOMF || refusesSignIn(url.value)) return false
        val remembered = rememberedStart?.server(url.value) ?: return false
        komgaAuthState.setRememberedValues(remembered.user, remembered.libraries)
        mutableState.value = LoadState.Success(Unit)
        // only now: while the file was read the bud stayed (turned off first, a spinner flashed in between)
        startupWait.value = false
        return true
    }

    /** fork: a sign-in to sign in with by itself: the cookie, or (several servers, step 1) an API key kept here. */
    private fun hasKeptSignIn(cookie: String?) = cookie != null || apiKeyStore.apiKey != null

    /** A sign-in is kept for [url] (a cookie or an API key), not only marked so. */
    private suspend fun hasSignIn(url: String) =
        secretsRepository.getCookie(url) != null || secretsRepository.getApiKey(url) != null

    /** fork (several servers, step 1): "Continue with …" on the sign-in pages: its kept sign-in, no password. */
    fun switchTo(server: OfflineMediaServer) {
        screenModelScope.launch {
            addingFrom.value = null
            userLoginError.value = null
            autoLoginError.value = null
            url.value = server.url
            user.value = server.username ?: ""
            mutableState.value = LoadState.Loading
            offlineSettingsRepository?.putOfflineMode(false)
            switchServer?.invoke(server.url, server.username) ?: run {
                settingsRepository.putServerUrl(server.url)
                server.username?.let { settingsRepository.putCurrentUser(it) }
            }
            // the offline accounts and auto-offline belong to this server now
            val offlineUsers = offlineUserRepository?.findAll().orEmpty()
            offlineUser.value = offlineUsers.accountOf(server.id, null, server.username)
            tryAutologin()
        }
    }

    /** fork: adding a server while offline: the offline account used then, for Back. */
    private var addingFromOffline: KomgaUserId? = null

    /**
     * Back while adding a server: signs in to the one used before again, with its kept sign-in; or, when the app was
     * offline, goes back to that (fork: it tried the server, and a sign-in that had run out ended on the sign-in
     * pages).
     */
    fun cancelAdding() {
        val (previousUrl, previousUser) = addingFrom.value ?: return
        screenModelScope.launch {
            addingFrom.value = null
            userLoginError.value = null
            mutableState.value = LoadState.Loading
            if (backToOffline()) {
                // fork (22 Dec): the address typed was kept as the server used last, though nobody signed in there
                settingsRepository.putServerUrl(previousUrl)
                settingsRepository.putCurrentUser(previousUser)
                return@launch
            }
            url.value = previousUrl
            user.value = previousUser
            mutableState.value = LoadState.Loading
            switchServer?.invoke(previousUrl, previousUser) ?: run {
                settingsRepository.putServerUrl(previousUrl)
                settingsRepository.putCurrentUser(previousUser)
            }
            tryAutologin()
        }
    }

    /** Try again after the start-up sign-in failed: the waiting screen again, from the start. */
    fun retryAutoLogin() = restartAutoLogin()

    /** fork: Try again on the waiting screen: the sign-in still running is dropped and asked again from the start. */
    fun restartAutoLogin() {
        autoLoginJob?.cancel()
        waitAttempt.value += 1
        mutableState.value = LoadState.Loading
        startAutoLogin()
    }

    private fun startAutoLogin() {
        val attempt = waitAttempt.value
        startupWait.value = true
        autoLoginJob = screenModelScope.launch {
            try {
                tryAutologin()
            } finally {
                // an attempt dropped for a new one leaves the wait to that one
                if (waitAttempt.value == attempt) startupWait.value = false
            }
        }
    }

    fun cancel() {
        screenModelScope.coroutineContext.cancelChildren()
        screenModelScope.launch {
            val message = getString(Res.string.login_cancel_error)
            mutableState.value = LoadState.Error(RuntimeException(message))
            userLoginError.value = message
        }
    }

    /**
     * fork: a field of the form was changed: the last attempt's error is about what was typed before, so it goes
     * (it stayed up through the next attempt, after the mistake was already fixed).
     */
    fun fieldChanged() {
        userLoginError.value = null
        userLoginUnreachable.value = false
    }

    fun loginWithCredentials() {
        screenModelScope.launch {
            userLoginError.value = null
            if (refusePlainHttp() || asksToSwitchAccount()) return@launch
            signInWithCredentials()
        }
    }

    private suspend fun signInWithCredentials() {
        settingsRepository.putServerUrl(url.value)
        settingsRepository.putCurrentUser(user.value)
        apiKeyStore.keepSignIn(url.value, keepSignedIn.value)
        // fork (19 Dec): a key left from before would still be sent, and Komga would answer as the key's user
        apiKeyStore.clearApiKey(url.value)
        tryUserLogin(user.value, password.value)
    }

    /**
     * fork (several servers, step 6): adding a server that's signed in to already, as someone else: there is one
     * account per server, so it's asked whether to switch to the one typed. Takes the address as it's kept here.
     */
    private suspend fun asksToSwitchAccount(): Boolean {
        if (addingFrom.value == null) return false
        val known = savedServers?.all?.value.orEmpty().firstOrNull { it.signedIn && sameAddress(it.url, url.value) }
            ?: return false
        url.value = known.url
        if (known.username.equals(user.value.trim(), ignoreCase = true)) return false
        switchingAccount.value = known
        return true
    }

    /** The answer to "Switch to this account instead?". */
    fun switchAccount(confirmed: Boolean) {
        switchingAccount.value = null
        if (confirmed) screenModelScope.launch { signInWithCredentials() }
    }

    /** The naming step's choice: saved, then the app opens. */
    fun finishNaming(name: String, colour: Long) {
        val server = namingServer.value ?: return
        screenModelScope.launch {
            runCatching { savedServers?.setLook(server.id, name, colour) }
                .onFailure { logger.warn(it) { "Couldn't save the server's name" } }
            namingServer.value = null
            mutableState.value = LoadState.Success(Unit)
        }
    }

    fun loginWithApiKey() {
        screenModelScope.launch {
            userLoginError.value = null
            if (refusePlainHttp()) return@launch
            // fork (19 Dec): pasted keys come with spaces and line ends around them
            val key = apiKey.value.trim()
            if (key.isEmpty()) {
                userLoginError.value = getString(Res.string.login_api_key_missing)
                return@launch
            }
            settingsRepository.putServerUrl(url.value)
            apiKeyStore.keepSignIn(url.value, keepSignedIn.value)
            apiKeyStore.setApiKey(url.value, key)
            tryUserLogin(null, null)
            // fork (19 Dec): one Komga didn't take isn't kept, or tried again at the next start
            if (userLoginError.value != null) runCatching { apiKeyStore.clearApiKey(url.value) }
                .onFailure { logger.warn(it) { "Couldn't drop the refused API key" } }
        }
    }

    /** fork (19 Dec): the form's "Sign in with an API key instead" and back. */
    fun setUseApiKey(use: Boolean) {
        useApiKey.value = use
        userLoginError.value = null
    }

    fun offlineLogin() {
        offlineUser.value?.let { readOfflineAs(it) }
    }

    /**
     * fork: "Read downloads offline" / "Use offline": with one account stored, straight into its downloads; the
     * account picker ([openPicker]) only when there are several to choose from (it was always shown, with one
     * account an extra screen with one button on it).
     */
    fun readDownloads(openPicker: () -> Unit) {
        val only = onlyOfflineAccount.value
        if (only == null) openPicker() else readOfflineAs(only)
    }

    /** fork: Back while adding a server that was started offline: reading offline as before; false if it can't. */
    private suspend fun backToOffline(): Boolean {
        val id = addingFromOffline ?: return false
        return try {
            val user = offlineUserRepository?.find(id) ?: return false
            checkNotNull(offlineSettingsRepository).putOfflineMode(true)
            offlineSettingsRepository.putUserId(user.id)
            komgaAuthState.setStateValues(user.toKomgaUser(), checkNotNull(offlineLibraries).invoke())
            mutableState.value = LoadState.Success(Unit)
            true
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // the server used before is tried instead
            logger.warn(e) { "Couldn't go back to reading offline" }
            false
        }
    }

    private fun readOfflineAs(user: OfflineUser) {
        notifications.runCatchingToNotifications(screenModelScope) {
            checkNotNull(offlineSettingsRepository).putOfflineMode(true)
            offlineSettingsRepository.putUserId(user.id)
            komgaAuthState.setStateValues(user.toKomgaUser(), checkNotNull(offlineLibraries).invoke())
            mutableState.value = LoadState.Success(Unit)
        }
    }

    /** fork: opens the app on this device's libraries, with no server (the offline data's root user). */
    fun useThisDevice() {
        notifications.runCatchingToNotifications(screenModelScope) {
            val root = checkNotNull(offlineUserRepository).get(OfflineUser.ROOT)
            checkNotNull(offlineSettingsRepository).putUserId(root.id)
            offlineSettingsRepository.putOfflineMode(true)
            komgaAuthState.setStateValues(root.toKomgaUser(), checkNotNull(offlineLibraries).invoke())
            mutableState.value = LoadState.Success(Unit)
        }
    }

    private suspend fun tryAutologin() {
        try {
            tryLogin()
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            // a sign-in that ran out, too: the bar then asks to sign in to that one again
            val notThisServer = isServerUnreachable(e) || isSignInRefused(e)
            if (notThisServer && openOnAnotherServer()) return
            // fork (19 Dec): a refused certificate is no server out of reach: the start page says why, and offers the
            // downloads itself, rather than the app quietly going offline
            val certificate = isCertificateFailure(e)
            val outOfReach = isServerUnreachable(e) && !certificate
            // Android 17 keeps the app away from the home network: the page says so, rather than quietly being offline
            if (outOfReach && !isKeptFromServer() && tryAutoOffline()) return
            // fork: a sign-in that ran out: the form, filled in, says so (it was the first-run welcome page, as if
            // everything on the device was gone)
            if (isSignInRefused(e)) {
                autoLoginUnreachable.value = false
                autoLoginError.value = null
                useApiKey.value = apiKeyStore.hasKey(url.value)
                val why = if (hasSignIn(url.value)) Res.string.login_sign_in_ran_out else Res.string.login_not_kept
                userLoginError.value = getString(why, serverName(url.value))
                mutableState.value = LoadState.Error(e)
                return
            }
            autoLoginUnreachable.value = outOfReach
            // fork: the message first, then the error: the other way round the welcome page showed for a moment
            // (no message yet), and a test reading the outcome could catch it without one
            autoLoginError.value = startupErrorText(e, certificate)
            mutableState.value = LoadState.Error(e)
        }
    }

    /** What the start page says when the kept sign-in couldn't be used; null for a 401 (the form says that). */
    private suspend fun startupErrorText(e: Throwable, certificate: Boolean): String? =
        // fork (19 Dec): before the rest: it answers a 401, or a page that isn't Komga's
        if (isSignInPageInFront(e)) getString(Res.string.login_sign_in_page, url.value)
        else startupErrorWords(e, certificate)

    private suspend fun startupErrorWords(e: Throwable, certificate: Boolean): String? = when (e) {
        is PlainHttpNotAllowedException -> getString(Res.string.login_plain_http_off)
        is NoTransformationFoundException -> getString(Res.string.login_unexpected_response, url.value)
        is ClientRequestException -> {
            if (e.response.status == Unauthorized) null
            else plainErrorText(e)
        }

        else -> when {
            // fork (19 Dec, the user): why the secure connection failed, not "can't reach"
            certificate -> certificateWordsText(CertificateChecks.check(url.value))
            // fork: the address is https:// but the server only does http://
            isPlainHttpOnlyServer(e) -> getString(Res.string.login_server_not_secure)
            isServerUnreachable(e) -> getString(Res.string.login_server_unreachable, url.value)
            else -> plainErrorText(e)
        }
    }

    private fun isKeptFromServer() = !hasLanPermission.value && isOnHomeNetwork(url.value)

    /** fork: the server's name, as the app lists it; its address without the scheme when it has none. */
    private fun serverName(address: String): String =
        savedServers?.all?.value?.firstOrNull { it.url == address }?.name
            ?: address.substringAfter("://").trimEnd('/')

    /**
     * fork (several servers, step 5): the server used last doesn't answer, but another one signed in to does: the app
     * opens on that one (every server's libraries are in the lists anyway), and the first one's books grey out until
     * it's back. Returns whether one answered; the server used last is kept otherwise.
     */
    private suspend fun openOnAnotherServer(): Boolean {
        val switch = switchServer ?: return false
        val previousUrl = settingsRepository.getServerUrl().first()
        val previousUser = settingsRepository.getCurrentUser().first()
        val others = savedServers?.let { it.refresh(); it.all.value }.orEmpty()
            .filter { it.signedIn && it.url != previousUrl && hasSignIn(it.url) }
        for (server in others) {
            try {
                switch(server.url, server.username)
                withTimeout(OTHER_SERVER_ANSWERS_WITHIN) { tryLogin() }
                return true
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                logger.info { "${server.name ?: server.url} doesn't answer either: ${e::class.simpleName}" }
            }
        }
        if (others.isNotEmpty()) switch(previousUrl, previousUser)
        return false
    }

    /**
     * Server unreachable at startup: log in as this server's offline user, if one exists and the
     * "go offline automatically" setting is on. Returns whether offline mode was entered.
     */
    private suspend fun tryAutoOffline(): Boolean {
        val settings = offlineSettingsRepository ?: return false
        val offlineLibraries = offlineLibraries ?: return false
        val user = offlineUser.value ?: return false
        if (!settings.getAutoOfflineOnStartup().first()) return false

        return try {
            settings.goOfflineForNow()
            settings.putUserId(user.id)
            // fork: the main screen says it in the bud's words (the server's mark, "showing your downloads");
            // without a heartbeat there is no main screen to say it, so the plain notice
            val heartbeat = serverHeartbeat
            heartbeat?.announceStartupOffline()
            komgaAuthState.setStateValues(user.toKomgaUser(), offlineLibraries())
            if (heartbeat == null) {
                notifications.add(AppNotification.Normal(getString(Res.string.heartbeat_startup_offline)))
            }
            mutableState.value = LoadState.Success(Unit)
            true
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            logger.warn(e) { "Failed to switch to offline mode" }
            settings.putOfflineMode(false)
            false
        }
    }

    /**
     * fork (several servers, step 6): one server by two addresses (at home and from outside) is still one server:
     * Komga's account ids are random, so the same one under another address signed in to means the same server.
     */
    private suspend fun refuseSecondAddress(user: KomgaUser) {
        val address = settingsRepository.getServerUrl().first()
        val known = offlineServerRepository?.findByUserId(user.id) ?: return
        if (known.signedIn && !sameAddress(known.url, address)) {
            secretsRepository.deleteCookie(address)
            throw AlreadyAddedException(known)
        }
    }

    /**
     * fork (22 Dec): offline, the app asks this device instead of a server, which knows the account and takes any
     * password: signing in leaves offline mode first. Returns whether the app was offline.
     */
    private suspend fun leaveOfflineMode(): Boolean {
        val settings = offlineSettingsRepository ?: return false
        if (!settings.getOfflineMode().first()) return false
        settings.putOfflineMode(false)
        return true
    }

    /**
     * What to ask who is signing in. [byHand]: never this device: the server's API, once the app has left offline mode
     * (it follows a moment later).
     */
    private suspend fun userApiToAsk(byHand: Boolean): KomgaUserApi {
        if (!byHand) return komgaUserApi.first()
        return withTimeoutOrNull(API_FOLLOWS_WITHIN) { komgaUserApi.first { it !is OfflineUserApi } }
            ?: throw StillOnDeviceException()
    }

    private suspend fun ServerHeartbeat?.duringSignIn(signIn: suspend () -> Unit) {
        if (this == null) signIn() else duringSignIn(signIn)
    }

    private suspend fun tryUserLogin(username: String?, password: String?) {
        isSigningIn.value = true
        var wasOffline = false
        var signedIn = false
        try {
            wasOffline = leaveOfflineMode()
            serverHeartbeat.duringSignIn { tryLogin(username, password, byHand = true) }
            signedIn = true
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            // fork: the reason, for the logs (the message on screen is a summary)
            logger.warn(e) { "Sign-in failed" }
            mutableState.value = LoadState.Error(e)
            // fork (19 Dec): a refused certificate is no server out of reach (nothing about the home network helps)
            val certificate = isCertificateFailure(e)
            userLoginUnreachable.value = isServerUnreachable(e) && !certificate
            // fork (19 Dec): a sign-in page in front, before the rest: it answers a 401 (read as "wrong password"), or
            // a page that isn't Komga's
            userLoginError.value = if (isSignInPageInFront(e)) getString(Res.string.login_sign_in_page, url.value)
            else when (e) {
                is AlreadyAddedException ->
                    getString(Res.string.login_already_added, e.server.name ?: e.server.url, e.server.url)
                is StillOnDeviceException -> getString(Res.string.login_still_on_device)
                is PlainHttpNotAllowedException -> getString(Res.string.login_plain_http_off)
                is NoTransformationFoundException -> getString(Res.string.login_unexpected_response, url.value)
                is ClientRequestException -> when (e.response.status) {
                    Unauthorized -> getString(
                        // fork (19 Dec): no username was given: it was the key Komga refused
                        if (username == null) Res.string.login_api_key_refused else Res.string.login_invalid_credentials
                    )
                    // fork (12 Dec): something answers there, but not a Komga: the address is wrong
                    NotFound -> getString(Res.string.login_unexpected_response, url.value)
                    else -> plainErrorText(e)
                }

                else -> when {
                    // fork (19 Dec, the user): why, in a few words: "The server's certificate expired on …"
                    certificate -> certificateWordsText(CertificateChecks.check(url.value))
                    // fork: the address is https:// but the server only does http://
                    isPlainHttpOnlyServer(e) -> getString(Res.string.login_server_not_secure)
                    isServerUnreachable(e) -> getString(Res.string.login_server_unreachable, url.value)
                    else -> plainErrorText(e)
                }
            }
        } finally {
            // not signed in (or cancelled): offline as before, so Back and the next start still open the app
            if (wasOffline && !signedIn) withContext(NonCancellable) { offlineSettingsRepository?.putOfflineMode(true) }
            isSigningIn.value = false
        }
    }

    private suspend fun tryLogin(
        username: String? = null,
        password: String? = null,
        byHand: Boolean = false,
    ) {
        val userApi = userApiToAsk(byHand)
        val libraryApi = this.komgaLibraryApi.first()
        val user =
            if (username != null && password != null) userApi.getMe(username, password, true)
            else userApi.getMe()

        if (byHand) refuseSecondAddress(user)
        // fork (19 Dec): with a key, who it is comes from Komga's answer
        if (byHand && username == null) {
            settingsRepository.putCurrentUser(user.email)
            this.user.value = user.email
        }
        val libraries = libraryApi.getLibraries()
        // fork (19 Dec): it answers securely: a certificate problem found before is gone
        CertificateChecks.clear(url.value)
        komgaAuthState.setStateValues(user, libraries)
        // fork: what the next start opens with; not offline (that's the device's account, not the server's answer)
        if (offlineSettingsRepository?.getOfflineMode()?.first() != true) {
            rememberedStart?.rememberSignIn(settingsRepository.getServerUrl().first(), user, libraries)
        }
        // fork (several servers, step 1): the sign-in is kept for this server; a new one gets the naming step.
        // Recording it never stops the sign-in (the offline data can be missing on the web app). Opening offline
        // is reading downloads, not a sign-in
        val offline = offlineSettingsRepository?.getOfflineMode()?.first() == true
        val server = savedServers?.takeUnless { offline }?.let { saved ->
            runCatching {
                val address = settingsRepository.getServerUrl().first()
                saved.signedIn(address, user.email).also {
                    if (byHand && needsPlainHttp(address)) saved.setPlainHttpAllowed(address, true)
                }
            }
                .onFailure { logger.warn(it) { "Couldn't record the sign-in" } }
                .getOrNull()
        }
        if (byHand && server != null && server.name == null) {
            takenServerLooks.value = savedServers?.all?.value.orEmpty().filter { it.id != server.id }
                .map { TakenLook(it.name, it.colour, it.id.value) }
            namingServer.value = server
            return
        }
        mutableState.value = LoadState.Success(Unit)
    }
}

/** A server that's signed in to already, reached by another address. */
private class AlreadyAddedException(val server: OfflineMediaServer) : RuntimeException()

/** The app goes on reading from this device, although it left offline mode: the server can't be asked. */
private class StillOnDeviceException : IllegalStateException("Still reading from this device")

/** Whether two addresses are the same but for capitals and a slash at the end. */
internal fun sameAddress(one: String, other: String): Boolean =
    one.trim().trimEnd('/').equals(other.trim().trimEnd('/'), ignoreCase = true)

/** How long each other server gets to answer when the one used last doesn't (several servers, step 5). */
private val OTHER_SERVER_ANSWERS_WITHIN = 8.seconds

/** How long the app gets to ask the server instead of this device, after leaving offline mode. */
private val API_FOLLOWS_WITHIN = 10.seconds

/** The address and username a fresh install has stored (upstream's samples), never a real sign-in. */
private const val SAMPLE_SERVER_URL = "http://localhost:25600"
private const val SAMPLE_USERNAME = "admin@example.org"
