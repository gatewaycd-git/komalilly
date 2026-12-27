// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.db.TransactionTemplate
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.http.ApiKeyStore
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
import snd.komelia.ui.login.LoginPage
import snd.komelia.ui.login.LoginViewModel
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.suspending
import snd.komelia.remembered.RememberedStart
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import java.net.ConnectException
import kotlin.test.AfterTest
import kotlin.time.Instant

/** A sign-in form on servers that are only imitated, for the tests of it. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class LoginViewModelHarness {
    // each server, by address: who it signs in as, or null when it doesn't answer
    protected val answers = mutableMapOf<String, KomgaUser?>()
    protected val passwordsTried = mutableListOf<String>()
    protected val cookies = mutableMapOf<String, String>()
    protected val switchedTo = mutableListOf<String>()

    protected val settings = Store<CommonSettingsRepository>(
        mapOf("ServerUrl" to "http://localhost:25600", "CurrentUser" to "admin@example.org")
    )
    protected var wentOffline = false
    protected val offlineSettings = Store<OfflineSettingsRepository>(
        initial = mapOf("UserId" to KomgaUserId("none"), "AutoOfflineOnStartup" to true),
        answers = mapOf("goOfflineForNow" to { _ -> wentOffline = true; Unit }),
    )
    protected val servers = Servers()
    protected var offlineUsers = listOf<OfflineUser>()
    protected val notifications = AppNotifications()
    protected val url get() = settings.value<String>("ServerUrl")

    // fork: what the app opens with before the server answers, in a file of its own
    protected val rememberedFolder = java.nio.file.Files.createTempDirectory("remembered").toFile()
    protected val remembered = RememberedStart(
        kotlinx.io.files.Path(rememberedFolder.resolve("start.json").path),
        kotlin.coroutines.EmptyCoroutineContext,
    )
    protected lateinit var auth: KomgaAuthenticationState

    protected fun user(id: String, email: String = "$id@example.org"): KomgaUser = Json.decodeFromString(
        """{"id":"$id","email":"$email","roles":["USER"],"sharedAllLibraries":true,"sharedLibrariesIds":[],
        "labelsAllow":[],"labelsExclude":[],"ageRestriction":null}"""
    )

    // fork: the server answers only once this is done (a slow server); null answers at once
    protected var holdAnswers: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    // the servers that refuse the kept sign-in (it has run out)
    protected val refusing = mutableSetOf<String>()

    // fork (19 Dec): API keys Komga takes, and whose they are; what the keyring keeps; the app's sessions
    protected val validKeys = mutableMapOf<String, KomgaUser>()
    protected val keptKeys = mutableMapOf<String, String>()
    protected lateinit var sessions: ServerSessions

    // fork (27 Dec): a sign-in service in front of every server: the headers it lets through; and the
    // secrets kept
    protected var token: Map<String, String>? = null
    protected var gate: String? = null
    protected var hasBrowser = false
    protected val keptSecrets = mutableMapOf<String, String>()


    protected fun answer(): KomgaUser {
        if (gate != null && sessions.session(url).front?.cookies?.get("gate") != gate) throw signInPage
        // a key sent is all Komga goes by: its user, or refused
        val key = if (::sessions.isInitialized) sessions.session(url).apiKey else null
        if (key != null) return validKeys[key] ?: throw refused
        if (url in refusing) throw refused
        return answers[url] ?: throw ConnectException("no answer from $url")
    }

    protected val userApi = fake<KomgaUserApi> { method, args ->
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

    protected val libraryApi = fake<KomgaLibraryApi> { method, args ->
        when (method.name) {
            "getLibraries" -> suspending(args) { listOf(TestData.library("l1")) }
            else -> error("unexpected ${method.name}")
        }
    }

    protected val secrets = fake<SecretsRepository> { method, args ->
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

    protected val usersRepo = fake<OfflineUserRepository> { method, args ->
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
    protected var askedApi: Flow<KomgaUserApi> = MutableStateFlow(userApi)

    protected fun TestScope.login(heartbeat: ServerHeartbeat? = null): LoginViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val serverUrl = MutableStateFlow(url)
        val store = ApiKeyStore(serverUrl, ServerSessions(secrets).also { sessions = it }) { answer() }
        return fresh {
            LoginViewModel(
                settingsRepository = settings.repo,
                secretsRepository = secrets,
                apiKeyStore = store,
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
                page = LoginPage(store) { hasBrowser },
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
    protected suspend fun usedLast(address: String, email: String, named: String? = "Cornflower"): OfflineMediaServer {
        settings.repo.putServerUrl(address)
        settings.repo.putCurrentUser(email)
        cookies[address] = "SESSION=1"
        return servers.add(OfflineMediaServer(url = address, name = named, username = email, signedIn = true))
    }

    /** Waits until the sign-in has an outcome: on-screen texts are read on another thread. */
    protected suspend fun LoginViewModel.settled(): LoadState<Unit> =
        state.first { it !is LoadState.Loading && it !is LoadState.Uninitialized }

    /** What the form says went wrong, as soon as it says it: the text is read on another thread too. */
    protected suspend fun LoginViewModel.message(): String? = userLoginError.first { it != null }
}

internal val refused: Throwable get() = refusedSignIn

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
class Servers : OfflineMediaServerRepository {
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
