// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.cancel
import snd.komelia.offline.server.ConnectionTimings
import snd.komelia.offline.server.ServerSignIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import snd.komelia.offline.sync.ServerClockWatch
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.db.ExposedTransactionTemplate
import snd.komelia.db.KomeliaDatabase
import snd.komelia.db.OfflineSettings
import snd.komelia.db.SettingsStateWrapper
import snd.komelia.db.offline.dto.ExposedOfflineBookDtoRepository
import snd.komelia.db.offline.dto.ExposedOfflineReferentialRepository
import snd.komelia.db.offline.dto.ExposedSeriesDtoRepository
import snd.komelia.db.repository.OfflineSettingsRepositoryWrapper
import snd.komelia.offline.DesktopOfflineModule
import snd.komelia.offline.OfflineDependencies
import snd.komelia.offline.OfflineRepositories
import snd.komelia.offline.local.LocalCoverMaker
import snd.komelia.offline.opened.OpenedFiles
import org.jetbrains.exposed.v1.jdbc.Database
import snd.komga.client.KomgaClientFactory
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import snd.komga.client.user.KomgaUser
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The app's offline side put together the way the desktop app does it, for tests: a real SQLite database in a
 * temporary folder (created by the real migrations), a downloads folder, and the real Komga client talking to a
 * [FakeKomga]. Close it after each test.
 *
 * To test an app restart, pass the [folder] and [komga] of an earlier environment (closed with keepFiles = true):
 * the new one opens the same database and downloads, as the app does when it starts again.
 */
class OfflineTestEnvironment(
    folder: File? = null,
    val komga: FakeKomga = FakeKomga(),
    timings: ConnectionTimings = ConnectionTimings(),
    /** fork (19 Dec): a real server's address in place of [komga]'s (LiveKomgaTest), with [authorization] sent. */
    address: String? = null,
    authorization: String? = null,
    /** The app's own timeouts (30 s without an answer, see the app modules); none unless given. */
    socketTimeoutMillis: Long? = null,
    /** What makes local books' covers: the app's own needs its image decoder; none unless given. */
    coverMaker: LocalCoverMaker? = null,
) : AutoCloseable {
    val folder: File = folder ?: createTempDirectory("komalilly-offline-test").toFile()
    private val temp: File = this.folder
    val downloads: File = temp.resolve("downloads").apply { mkdirs() }

    val onlineUser = MutableStateFlow<KomgaUser?>(null)
    val isOffline = MutableStateFlow(false)
    val serverUrl = MutableStateFlow(address ?: komga.url)

    private val database = KomeliaDatabase(temp.resolve("db").apply { mkdirs() }.path)
    private val httpClient = HttpClient(OkHttp) {
        expectSuccess = true
        install(ServerClockWatch)    // as the app: into ServerClocks.shared, which the sync reads
        if (authorization != null) defaultRequest { headers.append(HttpHeaders.Authorization, authorization) }
        if (socketTimeoutMillis != null) {
            install(HttpTimeout) {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                connectTimeoutMillis = socketTimeoutMillis
                this.socketTimeoutMillis = socketTimeoutMillis
            }
        }
    }
    val clients: KomgaClientFactory = KomgaClientFactory.Builder()
        .ktor(httpClient)
        .baseUrl { serverUrl.value }
        .build()

    val repositories = repositories(database.offline, database.offlineReadOnly)

    private fun repositories(database: Database, readOnly: Database) = OfflineRepositories(
        mediaServerRepository = ExposedOfflineMediaServerRepository(database),
        mediaRepository = ExposedMediaRepository(database),
        bookRepository = ExposedOfflineBookRepository(database),
        bookMetadataRepository = ExposedOfflineBookMetadataRepository(database),
        bookMetadataAggregationRepository = ExposedOfflineBookMetadataAggregationRepository(database),
        libraryRepository = ExposedOfflineLibraryRepository(database),
        readProgressRepository = ExposedOfflineReadProgressRepository(database),
        seriesMetadataRepository = ExposedOfflineSeriesMetadataRepository(database),
        seriesRepository = ExposedOfflineSeriesRepository(database),
        thumbnailBookRepository = ExposedOfflineThumbnailBookRepository(database),
        thumbnailSeriesRepository = ExposedOfflineThumbnailSeriesRepository(database),
        userRepository = ExposedOfflineUserRepository(database),
        tasksRepository = ExposedOfflineTasksRepository(database),
        logJournalRepository = ExposedLogJournalRepository(database),
        offlineSettingsRepository = ExposedOfflineSettingsRepository(database).let { repo ->
            OfflineSettingsRepositoryWrapper(
                SettingsStateWrapper(
                    settings = runBlocking { repo.get() }
                        ?: OfflineSettings(downloadDirectory = PlatformFile(downloads)),
                    saveSettings = repo::save
                )
            )
        },
        transactionTemplate = ExposedTransactionTemplate(database),
        localLibraryRepository = ExposedLocalLibraryRepository(database),
        komgaCopyStateRepository = ExposedKomgaCopyStateRepository(database),
        itemOwnerRepository = ExposedItemOwnerRepository(readOnly),
        bookDtoRepository = ExposedOfflineBookDtoRepository(readOnly),
        seriesDtoRepository = ExposedSeriesDtoRepository(readOnly),
        referentialRepository = ExposedOfflineReferentialRepository(readOnly),
    )

    val signIn = MutableStateFlow<ServerSignIn?>(null)

    /** The app is on screen. */
    val visible = MutableStateFlow(true)

    /** Clients of one server each, as the app makes them for its connections. */
    private fun clientsOf(url: String): KomgaClientFactory = KomgaClientFactory.Builder()
        .ktor(httpClient)
        .baseUrl { url }
        .build()

    val offline: OfflineDependencies = DesktopOfflineModule(
        repositories = repositories,
        signIn = signIn,
        onlineServerUrl = serverUrl,
        isOffline = isOffline,
        komgaClientFactory = clients,
        clientsOf = ::clientsOf,
        connectionTimings = timings,
    ).also {
        it.isVisible = visible
        it.watchesFolders = false
        it.localCoverMaker = coverMaker
    }.initDependencies()

    /** Books opened from other apps, as the Android app has them: in a database of their own. */
    val openedFiles: OpenedFiles by lazy {
        DesktopOfflineModule(
            repositories = repositories(database.openedFiles, database.openedFiles),
            signIn = MutableStateFlow(null),
            onlineServerUrl = serverUrl,
            isOffline = isOffline,
            komgaClientFactory = clients,
            clientsOf = ::clientsOf,
        ).initOpenedFiles()
    }

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    init {
        // the app signs in on the server shown: the user with that server's address
        onlineUser.onEach { user -> signIn.value = user?.let { ServerSignIn(serverUrl.value, it) } }.launchIn(scope)
    }

    /** Every file under the downloads folder, as paths relative to it with forward slashes. */
    fun downloadedFiles(): List<String> = downloads.walkTopDown().filter { it.isFile }
        .map { it.relativeTo(downloads).invariantSeparatorsPath }.sorted().toList()

    /** Background work (file clean-up, sync) runs on its own threads: waits until [condition] holds. */
    suspend fun eventually(what: String, timeout: Duration = 30.seconds, condition: suspend () -> Boolean) {
        try {
            withTimeout(timeout) { while (!condition()) delay(25.milliseconds) }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("Still not true after $timeout: $what", e)
        }
    }

    override fun close() = close(keepFiles = false)

    /** With [keepFiles], the database, downloads and fake server stay for the next environment on [folder]. */
    fun close(keepFiles: Boolean) {
        scope.cancel()
        offline.serverConnections?.close()
        httpClient.close()
        if (keepFiles) return
        komga.close()
        // the database pool stays open until the test JVM exits, so this can leave files behind on Windows
        temp.deleteRecursively()
        temp.deleteOnExit()
    }
}
