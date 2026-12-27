// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_startup_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_already_added
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_plain_http_off
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_server_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_not_kept
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_ran_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_api_key_missing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_api_key_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_page
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import snd.komelia.offline.api.OfflineUserApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.db.TransactionTemplate
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.http.ApiKeyStore
import snd.komelia.http.HeaderEntry
import snd.komelia.http.ServerSessions
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.actions.MediaServerSaveAction
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.SecretsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.login.LoginViewModel
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.suspending
import snd.komelia.remembered.RememberedStart
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import java.net.ConnectException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The sign-in pages: signing in by itself at start, by hand, plain http, naming a new server, opening offline or on
 * another server when the one used last doesn't answer, and one server reached by two addresses.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    // each server, by address: who it signs in as, or null when it doesn't answer
    private val answers = mutableMapOf<String, KomgaUser?>()
    private val passwordsTried = mutableListOf<String>()
    private val cookies = mutableMapOf<String, String>()
    private val switchedTo = mutableListOf<String>()

    private val settings = Store<CommonSettingsRepository>(
        mapOf("ServerUrl" to "http://localhost:25600", "CurrentUser" to "admin@example.org")
    )
    private var wentOffline = false
    private val offlineSettings = Store<OfflineSettingsRepository>(
        initial = mapOf("UserId" to KomgaUserId("none"), "AutoOfflineOnStartup" to true),
        answers = mapOf("goOfflineForNow" to { _ -> wentOffline = true; Unit }),
    )
    private val servers = Servers()
    private var offlineUsers = listOf<OfflineUser>()
    private val notifications = AppNotifications()
    private val url get() = settings.value<String>("ServerUrl")

    // fork: what the app opens with before the server answers, in a file of its own
    private val rememberedFolder = java.nio.file.Files.createTempDirectory("remembered").toFile()
    private val remembered = RememberedStart(
        kotlinx.io.files.Path(rememberedFolder.resolve("start.json").path),
        kotlin.coroutines.EmptyCoroutineContext,
    )
    private lateinit var auth: KomgaAuthenticationState

    private fun user(id: String, email: String = "$id@example.org"): KomgaUser = Json.decodeFromString(
        """{"id":"$id","email":"$email","roles":["USER"],"sharedAllLibraries":true,"sharedLibrariesIds":[],
        "labelsAllow":[],"labelsExclude":[],"ageRestriction":null}"""
    )

    // fork: the server answers only once this is done (a slow server); null answers at once
    private var holdAnswers: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    // the servers that refuse the kept sign-in (it has run out)
    private val refusing = mutableSetOf<String>()

    // fork (19 Dec): API keys Komga takes, and whose they are; what the keyring keeps; the app's sessions
    private val validKeys = mutableMapOf<String, KomgaUser>()
    private val keptKeys = mutableMapOf<String, String>()
    private lateinit var sessions: ServerSessions

    // fork (27 Dec): a sign-in service in front of every server: the headers it lets through; and the
    // secrets kept
    private var token: Map<String, String>? = null
    private val keptSecrets = mutableMapOf<String, String>()


    private fun answer(): KomgaUser {
        // a key sent is all Komga goes by: its user, or refused
        val key = if (::sessions.isInitialized) sessions.session(url).apiKey else null
        if (key != null) return validKeys[key] ?: throw refused
        if (url in refusing) throw refused
        return answers[url] ?: throw ConnectException("no answer from $url")
    }

    private val userApi = fake<KomgaUserApi> { method, args ->
        when (method.name) {
            "getMe" -> suspending(args) {
                if (args.size > 1) passwordsTried += args[1] as String
                holdAnswers?.await()
                if (token != null && sessions.session(url).front?.headers != token) throw signInPage
                answer()
            }

            else -> error("unexpected ${method.name}")
        }
    }

    private val libraryApi = fake<KomgaLibraryApi> { method, args ->
        when (method.name) {
            "getLibraries" -> suspending(args) { listOf(TestData.library("l1")) }
            else -> error("unexpected ${method.name}")
        }
    }

    private val secrets = fake<SecretsRepository> { method, args ->
        when (method.name) {
            "getKeepsSignIns" -> true
            "getCookie" -> suspending(args) { cookies[args[0] as String] }
            "deleteCookie" -> suspending(args) { cookies.remove(args[0] as String); Unit }
            "getApiKey" -> suspending(args) { keptKeys[args[0] as String] }
            "setApiKey" -> suspending(args) { keptKeys[args[0] as String] = args[1] as String; Unit }
            "deleteApiKey" -> suspending(args) { keptKeys.remove(args[0] as String); Unit }
            "getSecret" -> suspending(args) { keptSecrets[args[0] as String] }
            "setSecret" -> suspending(args) { keptSecrets[args[0] as String] = args[1] as String; Unit }
            "deleteSecret" -> suspending(args) { keptSecrets.remove(args[0] as String); Unit }
            else -> error("unexpected ${method.name}")
        }
    }

    private val usersRepo = fake<OfflineUserRepository> { method, args ->
        when (method.name.substringBefore('-')) {
            "findAll" -> suspending(args) { offlineUsers }
            "find" -> suspending(args) {
                val id = args[0].let { if (it is KomgaUserId) it.value else it.toString() }
                offlineUsers.firstOrNull { it.id.value == id }
            }
            else -> error("unexpected ${method.name}")
        }
    }

    // fork (22 Dec): what the app asks: the server, or this device while offline (which takes any password)
    private var askedApi: Flow<KomgaUserApi> = MutableStateFlow(userApi)

    private fun TestScope.login(heartbeat: ServerHeartbeat? = null): LoginViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val serverUrl = MutableStateFlow(url)
        return fresh {
            LoginViewModel(
                settingsRepository = settings.repo,
                secretsRepository = secrets,
                apiKeyStore = ApiKeyStore(serverUrl, ServerSessions(secrets).also { sessions = it }),
                komgaUserApi = askedApi,
                komgaLibraryApi = MutableStateFlow(libraryApi),
                komgaAuthState = KomgaAuthenticationState(
                    MutableStateFlow(userApi), MutableStateFlow(libraryApi), MutableStateFlow(null), serverUrl
                ).also { auth = it },
                notifications = notifications,
                platform = PlatformType.MOBILE,
                offlineUserRepository = usersRepo,
                offlineServerRepository = servers,
                offlineSettingsRepository = offlineSettings.repo,
                offlineLibraries = { emptyList() },
                serverHeartbeat = heartbeat,
                savedServers = SavedServers(
                    servers, MediaServerSaveAction(servers, TransactionTemplate.NONE), this@login.backgroundScope
                ),
                switchServer = { address, username ->
                    switchedTo += address
                    settings.repo.putServerUrl(address)
                    username?.let { settings.repo.putCurrentUser(it) }
                },
                rememberedStart = remembered,
            )
        }
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
        rememberedFolder.deleteRecursively()
    }

    /** The app used [address] last, signed in as [email], with its sign-in kept. */
    private suspend fun usedLast(address: String, email: String, named: String? = "Cornflower"): OfflineMediaServer {
        settings.repo.putServerUrl(address)
        settings.repo.putCurrentUser(email)
        cookies[address] = "SESSION=1"
        return servers.add(OfflineMediaServer(url = address, name = named, username = email, signedIn = true))
    }

    /** Waits until the sign-in has an outcome: on-screen texts are read on another thread. */
    private suspend fun LoginViewModel.settled(): LoadState<Unit> =
        state.first { it !is LoadState.Loading && it !is LoadState.Uninitialized }

    /** What the form says went wrong, as soon as it says it: the text is read on another thread too. */
    private suspend fun LoginViewModel.message(): String? = userLoginError.first { it != null }

    // --- At start

    @Test
    fun `a fresh install starts on an empty form, not upstream's sample address`() = runTest {
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Error>(login.state.value)
        assertEquals("", login.url.value)
        assertEquals("", login.user.value)
        assertTrue(passwordsTried.isEmpty())
    }

    @Test
    fun `a kept sign-in signs in by itself`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        answers["https://komga.home"] = user("ann", "ann@example.org")
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Success<Unit>>(login.state.value)
        assertNull(login.namingServer.value, "a server with a name isn't named again")
    }

    @Test
    fun `the server used last not answering opens on another one that does`() = runTest {
        usedLast("https://far.example", "ann@example.org")
        usedLast("https://komga.home", "ann@example.org")
        answers["https://far.example"] = user("ann2", "ann@example.org")
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Success<Unit>>(login.state.value)
        assertEquals(listOf("https://far.example"), switchedTo)
    }

    @Test
    fun `no server answering, with downloads here, opens offline and says so`() = runTest {
        val home = usedLast("https://komga.home", "ann@example.org")
        offlineUsers = listOf(offlineUser("ann", home.id))
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Success<Unit>>(login.settled())
        assertTrue(wentOffline)
        // kept as its plain value: a value class arrives unwrapped
        assertEquals("ann", offlineSettings.value<Any>("UserId"))
        val notices = notifications.getNotifications().first()
        assertEquals(
            listOf(getString(Res.string.heartbeat_startup_offline)),
            notices.map { (it as AppNotification.Normal).message },
        )
    }

    // fork: with the app's heartbeat, the main screen says it in the bud's words; no plain notice with an X
    @Test
    fun `no server answering, with downloads here, leaves the saying to the main screen`() = runTest {
        val home = usedLast("https://komga.home", "ann@example.org")
        offlineUsers = listOf(offlineUser("ann", home.id))
        val heartbeat = ServerHeartbeat(
            ping = {},
            isLoggedIn = flowOf(false),
            isOffline = flowOf(true),
            unreachableTimeoutSeconds = flowOf(15),
            scope = backgroundScope,
        )
        val login = login(heartbeat)

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Success<Unit>>(login.settled())
        assertTrue(wentOffline)
        assertTrue(heartbeat.announcesStartupOffline.value)
        assertTrue(heartbeat.returnsOnlineByItself.value)
        assertEquals(emptyList(), notifications.getNotifications().first())
    }

    @Test
    fun `no server answering, with going offline by itself off, says the server can't be reached`() = runTest {
        offlineSettings.repo.putAutoOfflineOnStartup(false)
        val home = usedLast("https://komga.home", "ann@example.org")
        offlineUsers = listOf(offlineUser("ann", home.id))
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Error>(login.settled())
        assertTrue(login.autoLoginUnreachable.value)
        val why = login.autoLoginError.first { it != null }
        assertEquals(getString(Res.string.login_server_unreachable, "https://komga.home"), why)
        assertFalse(wentOffline)
    }

    // --- At start, with what was kept from the last time

    @Test
    fun `kept from the last time, the app opens at once without waiting for the server`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        remembered.rememberSignIn("https://komga.home", user("ann"), listOf(TestData.library("l1")))
        // the server doesn't answer (yet)
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Success<Unit>>(login.state.value)
        assertEquals("ann", auth.authenticatedUser.value?.id?.value)
        assertTrue(auth.unconfirmed.value, "the server is asked afterwards")
        assertFalse(wentOffline, "not offline: the server check decides that")
        assertFalse(login.startupWait.value)
    }

    @Test
    fun `a sign-in that goes through is kept for the next start`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        answers["https://komga.home"] = user("ann", "ann@example.org")
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Success<Unit>>(login.state.value)
        assertFalse(auth.unconfirmed.value)
        assertEquals("ann", remembered.server("https://komga.home")?.user?.id?.value)
        assertEquals(listOf("l1"), remembered.server("https://komga.home")?.libraries?.map { it.id.value })
    }

    @Test
    fun `nothing kept, the waiting screen shows while the server is asked`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        answers["https://komga.home"] = user("ann", "ann@example.org")
        holdAnswers = gate
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Loading>(login.state.value)
        assertTrue(login.startupWait.value, "the bud, not the spinner")
        gate.complete(Unit)
        assertIs<LoadState.Success<Unit>>(login.settled())
        assertFalse(login.startupWait.value)
    }

    @Test
    fun `Try again while waiting starts the wait over and asks again`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        holdAnswers = kotlinx.coroutines.CompletableDeferred()
        val login = login()
        login.initialize(hasLanPermission = true)

        holdAnswers = null
        answers["https://komga.home"] = user("ann", "ann@example.org")
        login.restartAutoLogin()

        assertEquals(1, login.waitAttempt.value)
        assertIs<LoadState.Success<Unit>>(login.settled())
    }

    @Test
    fun `offline, what was kept isn't used (the downloads open as before)`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        remembered.rememberSignIn("https://komga.home", user("ann"), listOf(TestData.library("l1")))
        offlineSettings.repo.putOfflineMode(true)
        val login = login()

        login.initialize(hasLanPermission = true)

        assertFalse(auth.unconfirmed.value)
    }

    // --- By hand

    @Test
    fun `an http address with insecure connections off is refused before anything is sent`() = runTest {
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = "http://nas.local:25600"
        login.user.value = "ann@example.org"
        login.password.value = "secret"

        login.loginWithCredentials()

        assertEquals(getString(Res.string.login_plain_http_off), login.message())
        assertTrue(passwordsTried.isEmpty())
    }

    @Test
    fun `changing a field takes away the last attempt's error`() = runTest {
        val login = login()
        login.initialize(hasLanPermission = true)
        // what the last attempt said
        login.userLoginError.value = "Invalid credentials"

        login.password.value = "secret2"
        login.fieldChanged()

        assertNull(login.userLoginError.value, "not up through the next attempt")
    }

    @Test
    fun `an http address with insecure connections on is tried, and kept allowed for that server`() = runTest {
        answers["http://nas.local:25600"] = user("ann", "ann@example.org")
        val login = login()
        login.initialize(hasLanPermission = true)
        login.setAllowPlainHttp(true)
        login.url.value = "http://nas.local:25600"
        login.user.value = "ann@example.org"
        login.password.value = "secret"

        login.loginWithCredentials()

        assertEquals(listOf("secret"), passwordsTried)
        assertNull(login.userLoginError.value)
        assertEquals(true, servers.findByUrl("http://nas.local:25600")?.plainHttpAllowed)
    }

    @Test
    fun `the form says that it is signing in until there is an answer, a bad one too`() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = "https://nobody.there"
        login.user.value = "ann@example.org"
        login.password.value = "secret"
        holdAnswers = gate

        login.loginWithCredentials()
        assertTrue(login.isSigningIn.value)

        gate.complete(Unit)
        assertTrue(login.userLoginUnreachable.value)
        assertFalse(login.isSigningIn.value)
    }

    @Test
    fun `signing in to a new server asks for its name first, then opens`() = runTest {
        answers["https://komga.home"] = user("ann", "ann@example.org")
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = "https://komga.home"
        login.user.value = "ann@example.org"
        login.password.value = "secret"

        login.loginWithCredentials()
        val naming = login.namingServer.value
        assertEquals("https://komga.home", naming?.url)
        assertFalse(login.state.value is LoadState.Success)

        login.finishNaming("Magnolia", 0xFF8E5BA8)
        advanceUntilIdle()

        assertIs<LoadState.Success<Unit>>(login.state.value)
        assertEquals("Magnolia", servers.findByUrl("https://komga.home")?.name)
    }

    @Test
    fun `a server signed in to already, by another address, is refused and the new sign-in dropped`() = runTest {
        val home = usedLast("https://komga.home", "ann@example.org")
        servers.owners[KomgaUserId("ann")] = home.id
        answers["https://komga.example.net"] = user("ann", "ann@example.org")
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true)
        login.url.value = "https://komga.example.net"
        login.user.value = "bob@example.org"
        login.password.value = "secret"

        login.loginWithCredentials()

        assertEquals(
            getString(Res.string.login_already_added, "Cornflower", "https://komga.home"),
            login.message(),
        )
        assertIs<LoadState.Error>(login.settled())
        assertNull(servers.findByUrl("https://komga.example.net"), "no second server for the same one")
    }

    @Test
    fun `Back while adding a server returns to the one before`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        answers["https://komga.home"] = user("ann", "ann@example.org")
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true)
        assertEquals("", login.url.value)

        login.cancelAdding()

        assertEquals(listOf("https://komga.home"), switchedTo)
        assertIs<LoadState.Success<Unit>>(login.state.value)
    }

    @Test
    fun `a sign-in that ran out opens the form filled in and says so, not the welcome page`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        refusing += "https://komga.home"
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Error>(login.settled())
        assertEquals(getString(Res.string.login_sign_in_ran_out, "Cornflower"), login.message())
        assertNull(login.autoLoginError.value, "the form, not the could-not-sign-in page")
        assertEquals("https://komga.home", login.url.value)
        assertEquals("ann@example.org", login.user.value)
    }

    @Test
    fun `a sign-in that was not to be kept is asked for again, saying why`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        cookies.clear()
        refusing += "https://komga.home"
        val login = login()

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Error>(login.settled())
        assertEquals(getString(Res.string.login_not_kept, "Cornflower"), login.message())
        assertFalse(login.keepSignedIn.value, "nothing is agreed to in advance")
    }

    @Test
    fun `Back while adding a server, to one whose sign-in ran out, shows the form saying so`() = runTest {
        usedLast("https://komga.home", "ann@example.org")
        refusing += "https://komga.home"
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true)

        login.cancelAdding()

        assertIs<LoadState.Error>(login.settled())
        assertEquals(getString(Res.string.login_sign_in_ran_out, "Cornflower"), login.message())
        assertEquals("https://komga.home", login.url.value)
    }

    @Test
    fun `Back while adding a server, from reading offline, returns to reading offline`() = runTest {
        val home = usedLast("https://komga.home", "ann@example.org")
        refusing += "https://komga.home"
        // (the account offline is the store's starting one: a value class put in it comes back unwrapped)
        offlineUsers = listOf(offlineUser("none", home.id))
        offlineSettings.repo.putOfflineMode(true)
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true)

        login.cancelAdding()

        assertIs<LoadState.Success<Unit>>(login.settled())
        assertTrue(switchedTo.isEmpty(), "no server tried")
        assertEquals(true, offlineSettings.repo.getOfflineMode().first())
    }

    private fun askThisDeviceWhileOffline() {
        val device: KomgaUserApi = OfflineUserApi(MutableStateFlow(KomgaUserId("none")), usersRepo)
        askedApi = offlineSettings.repo.getOfflineMode().map { offline -> if (offline) device else userApi }
    }

    @Test
    fun `signing in while offline asks the server, not this device`() = runTest {
        val home = usedLast("https://komga.home", "ann@example.org")
        offlineUsers = listOf(offlineUser("none", home.id))
        offlineSettings.repo.putOfflineMode(true)
        askThisDeviceWhileOffline()
        answers["https://komga.home"] = user("ann")
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true, signInTo = home)
        login.password.value = "secret"

        login.loginWithCredentials()

        assertIs<LoadState.Success<Unit>>(login.settled())
        assertEquals(listOf("secret"), passwordsTried)
        assertEquals("ann", auth.authenticatedUser.value?.id?.value, "who the server says it is")
        assertEquals(false, offlineSettings.repo.getOfflineMode().first(), "online with it")
    }

    @Test
    fun `a sign-in refused while offline leaves the app offline as it was, and Back returns there`() = runTest {
        val home = usedLast("https://komga.home", "ann@example.org")
        offlineUsers = listOf(offlineUser("none", home.id))
        offlineSettings.repo.putOfflineMode(true)
        askThisDeviceWhileOffline()
        refusing += "https://other"
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true)
        login.url.value = "https://other"
        login.user.value = "bob@example.org"
        login.password.value = "wrong"

        login.loginWithCredentials()

        login.userLoginError.first { it != null }
        login.isSigningIn.first { !it }
        assertIs<LoadState.Error>(login.settled())
        assertEquals(true, offlineSettings.repo.getOfflineMode().first())
        login.cancelAdding()
        assertIs<LoadState.Success<Unit>>(login.settled())
        assertEquals("https://komga.home", url, "not the address that was tried")
    }

    private fun offlineUser(id: String, server: OfflineMediaServerId) = OfflineUser(
        id = KomgaUserId(id), serverId = server, email = "$id@example.org", roles = emptySet(),
        sharedAllLibraries = true, sharedLibrariesIds = emptySet(), labelsAllow = emptySet(),
        labelsExclude = emptySet(), ageRestriction = null,
    )

    // --- fork (19 Dec): signing in with an API key

    /** A fresh form for [address], set to sign in with a key, kept for the next start. */
    private suspend fun TestScope.keyForm(address: String): LoginViewModel {
        settings.repo.putServerUrl(address)
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = address
        login.keepSignedIn.value = true
        login.setUseApiKey(true)
        return login
    }

    // --- Behind a sign-in service (27 Dec)

    private fun TestScope.formBehindAService(): LoginViewModel {
        answers["https://komga.home"] = user("ann", "ann@example.org")
        token = mapOf("X-Id" to "id", "X-Secret" to "secret")
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = "https://komga.home"
        login.user.value = "ann@example.org"
        login.password.value = "password"
        login.keepSignedIn.value = true
        return login
    }

    private val rightToken = listOf(HeaderEntry("X-Id: ", "id"), HeaderEntry("X-Secret", " secret "), HeaderEntry())

    @Test
    fun `the token's headers open the server, and are kept with the sign-in`() = runTest {
        val login = formBehindAService()
        login.loginWithCredentials()
        assertEquals(getString(Res.string.login_sign_in_page, "https://komga.home"), login.message())

        login.headers.entries.value = rightToken
        login.loginWithCredentials()
        login.isSigningIn.first { !it }

        assertNull(login.userLoginError.value)
        assertEquals(token, ServerSessions(secrets).load("https://komga.home").front?.headers, "at the next start too")
    }

    @Test
    fun `a token the service doesn't take is said to be that, and isn't kept`() = runTest {
        val login = formBehindAService()
        login.headers.entries.value = listOf(HeaderEntry("X-Id", "id"), HeaderEntry("X-Secret", "mistyped"))
        login.loginWithCredentials()

        assertEquals(getString(Res.string.login_headers_refused, "https://komga.home"), login.message())
        assertNull(sessions.session("https://komga.home").front)
        assertEquals(emptyMap(), keptSecrets)
        assertEquals(2, login.headers.entries.value.size, "still there to correct")
    }

    @Test
    fun `the token known for a server is filled in, and never goes to another address`() = runTest {
        token = mapOf("X-Id" to "id")
        keptSecrets["front:https://komga.home"] = """{"headers":{"X-Id":"id"}}"""
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true, OfflineMediaServer(url = "https://komga.home"))
        assertEquals(listOf(HeaderEntry("X-Id", "id")), login.headers.entries.first { it.isNotEmpty() })

        login.addressChanged("https://other.home")
        assertEquals(emptyList(), login.headers.entries.value)
        login.addressChanged("https://komga.home/")
        assertEquals(listOf(HeaderEntry("X-Id", "id")), login.headers.entries.value, "a typo corrected brings it back")
    }

    @Test
    fun `an API key alone signs in, as the user Komga says it is`() = runTest {
        answers["https://komga.home"] = user("ann", "ann@example.org")
        validKeys["key-ann"] = user("ann", "ann@example.org")
        servers.add(OfflineMediaServer(url = "https://komga.home", name = "Cornflower"))
        val login = keyForm("https://komga.home")

        login.apiKey.value = "  key-ann\n"
        login.loginWithApiKey()

        assertIs<LoadState.Success<Unit>>(login.settled())
        assertEquals(emptyList(), passwordsTried, "no username or password was sent")
        assertEquals("key-ann", sessions.session("https://komga.home").apiKey, "the key as pasted, without the spaces")
        assertEquals("key-ann", keptKeys["https://komga.home"], "kept for the next start")
        assertEquals("ann@example.org", settings.value<String>("CurrentUser"))
    }

    @Test
    fun `a key Komga refuses says so in plain words, and is not kept`() = runTest {
        answers["https://komga.home"] = user("ann")
        val login = keyForm("https://komga.home")

        login.apiKey.value = "deleted-key"
        login.loginWithApiKey()

        assertIs<LoadState.Error>(login.settled())
        assertEquals(getString(Res.string.login_api_key_refused), login.message())
        assertNull(keptKeys["https://komga.home"], "not tried again at the next start")
        assertNull(sessions.session("https://komga.home").apiKey)
    }

    @Test
    fun `an empty key is asked for, and nothing is sent`() = runTest {
        answers["https://komga.home"] = user("ann")
        val login = keyForm("https://komga.home")

        login.apiKey.value = "   "
        login.loginWithApiKey()

        assertEquals(getString(Res.string.login_api_key_missing), login.message())
        assertNull(sessions.session("https://komga.home").apiKey)
        assertNull(keptKeys["https://komga.home"])
    }

    @Test
    fun `a password sign-in after a key drops the key, so it is the user typed in`() = runTest {
        answers["https://komga.home"] = user("bob", "bob@example.org")
        validKeys["key-ann"] = user("ann", "ann@example.org")
        settings.repo.putServerUrl("https://komga.home")
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = "https://komga.home"
        // a key left from an earlier sign-in, kept
        login.keepSignedIn.value = true
        sessions.session("https://komga.home").keep(true)
        sessions.session("https://komga.home").setApiKey("key-ann")

        login.user.value = "bob@example.org"
        login.password.value = "secret"
        login.loginWithCredentials()

        assertNull(login.userLoginError.value)
        assertEquals(listOf("secret"), passwordsTried)
        assertNull(sessions.session("https://komga.home").apiKey)
        assertNull(keptKeys["https://komga.home"])
        assertEquals("bob@example.org", settings.value<String>("CurrentUser"))
    }

    @Test
    fun `a server whose key ran out opens the form on the key, saying so`() = runTest {
        settings.repo.putServerUrl("https://komga.home")
        settings.repo.putCurrentUser("ann@example.org")
        servers.add(
            OfflineMediaServer(
                url = "https://komga.home", name = "Cornflower", username = "ann@example.org", signedIn = true
            )
        )
        keptKeys["https://komga.home"] = "revoked-key"
        answers["https://komga.home"] = user("ann", "ann@example.org")
        val login = login()
        // as the app does at start: each server's kept key is read before its first request
        sessions.load("https://komga.home")

        login.initialize(hasLanPermission = true)

        assertIs<LoadState.Error>(login.settled())
        assertTrue(login.useApiKey.value, "the key field, not username and password")
        assertEquals(getString(Res.string.login_sign_in_ran_out, "Cornflower"), login.message())
    }

    @Test
    fun `switching between key and password takes away the last attempt's message`() = runTest {
        val login = keyForm("https://komga.home")
        login.loginWithApiKey()
        assertEquals(getString(Res.string.login_api_key_missing), login.message())

        login.setUseApiKey(false)

        assertFalse(login.useApiKey.value)
        assertNull(login.userLoginError.value)
    }

}

private val refused: Throwable get() = refusedSignIn

/** What a real client throws for a server that answers 401: a kept sign-in that has run out. */
internal val refusedSignIn: Throwable by lazy { refusedWith(type = null) }

/** What a sign-in service in front answers: its page; and Authelia to a password meant for Komga. */
internal val signInPage: Throwable by lazy { refusedWith("text/html; charset=utf-8") }
internal val passwordTakenInFront: Throwable by lazy { refusedWith("text/plain; charset=utf-8") }

internal fun refusedWith(type: String?, status: Int = 401, location: String? = null): Throwable {
    val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
        type?.let { exchange.responseHeaders.add("Content-Type", it) }
        location?.let { exchange.responseHeaders.add("Location", it) }
        exchange.sendResponseHeaders(status, -1)
        exchange.close()
    }
    server.start()
    return try {
        kotlinx.coroutines.runBlocking {
            val client = HttpClient { expectSuccess = true; followRedirects = false }
            runCatching { client.get("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()!!
        }
    } finally {
        server.stop(0)
    }
}

/** The servers known on this device, in memory. [owners]: whose account is on which server. */
internal class Servers : OfflineMediaServerRepository {
    private val items = linkedMapOf<OfflineMediaServerId, OfflineMediaServer>()
    val owners = mutableMapOf<KomgaUserId, OfflineMediaServerId>()

    fun add(server: OfflineMediaServer) = server.also { items[it.id] = it }

    private fun change(id: OfflineMediaServerId, how: (OfflineMediaServer) -> OfflineMediaServer) {
        items[id]?.let { items[id] = how(it) }
    }

    override suspend fun save(server: OfflineMediaServer) {
        items[server.id] = server
    }

    override suspend fun setLook(id: OfflineMediaServerId, name: String?, colour: Long?) =
        change(id) { it.copy(name = name, colour = colour) }

    override suspend fun setSignIn(
        id: OfflineMediaServerId,
        username: String?,
        signedIn: Boolean,
        lastUsedDate: Instant?,
    ) =
        change(id) { it.copy(username = username, signedIn = signedIn, lastUsedDate = lastUsedDate) }

    override suspend fun setDataSyncDate(id: OfflineMediaServerId, date: Instant) =
        change(id) { it.copy(dataSyncDate = date) }
    override suspend fun setReadProgressSyncDate(id: OfflineMediaServerId, date: Instant) = Unit
    override suspend fun setPlainHttpAllowed(id: OfflineMediaServerId, allowed: Boolean) =
        change(id) { it.copy(plainHttpAllowed = allowed) }

    override suspend fun get(id: OfflineMediaServerId) = items.getValue(id)
    override suspend fun find(id: OfflineMediaServerId) = items[id]
    override suspend fun findAll() = items.values.toList()
    override suspend fun findByUrl(url: String) = items.values.firstOrNull { it.url == url }
    override suspend fun findByUserId(userId: KomgaUserId) = owners[userId]?.let { items[it] }
    override suspend fun delete(id: OfflineMediaServerId) {
        items.remove(id)
    }
}
