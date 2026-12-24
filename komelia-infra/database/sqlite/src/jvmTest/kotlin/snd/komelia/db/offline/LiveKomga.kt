// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import snd.komelia.api.RemoteActuatorApi
import snd.komelia.api.RemoteAnnouncementsApi
import snd.komelia.api.RemoteApi
import snd.komelia.api.RemoteBookApi
import snd.komelia.api.RemoteCollectionsApi
import snd.komelia.api.RemoteFileSystemApi
import snd.komelia.api.RemoteLibraryApi
import snd.komelia.api.RemoteReadListApi
import snd.komelia.api.RemoteReferentialApi
import snd.komelia.api.RemoteSeriesApi
import snd.komelia.api.RemoteSettingsApi
import snd.komelia.api.RemoteTaskApi
import snd.komelia.api.RemoteUserApi
import snd.komga.client.library.KomgaLibraryCreateRequest
import snd.komga.client.library.KomgaLibraryId
import java.io.File
import java.util.Base64
import java.util.UUID

/**
 * A real Komga as the app talks to it, for tests that need its own answers. It has to be a throwaway one, never
 * anyone's: libraries are made on it, changed and deleted. Given as KOMGA_LIVE_HOST, KOMGA_LIVE_USER and
 * KOMGA_LIVE_PASSWORD, with KOMGA_LIVE_BOOKS a folder here that the server sees as KOMGA_LIVE_BOOKS_THERE.
 */
internal class LiveKomga private constructor(
    host: String,
    user: String,
    password: String,
    private val books: File,
    private val booksThere: String,
) : AutoCloseable {
    val env = OfflineTestEnvironment(
        address = host.trimEnd('/'),
        authorization = "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray()),
    )

    /** The online API as the app builds it (AppModule.createRemoteApi). */
    val api: RemoteApi = env.clients.let { clients ->
        val repos = env.repositories
        RemoteApi(
            actuatorApi = RemoteActuatorApi(clients.actuatorClient()),
            announcementsApi = RemoteAnnouncementsApi(clients.announcementClient()),
            bookApi = RemoteBookApi(clients.bookClient(), repos.bookRepository),
            collectionsApi = RemoteCollectionsApi(clients.collectionClient(), flowOf(null)),
            fileSystemApi = RemoteFileSystemApi(clients.fileSystemClient()),
            libraryApi = RemoteLibraryApi(clients.libraryClient()),
            readListApi = RemoteReadListApi(clients.readListClient(), repos.bookRepository),
            referentialApi = RemoteReferentialApi(clients.referentialClient()),
            seriesApi = RemoteSeriesApi(clients.seriesClient(), flowOf(null), clients.ktor()),
            settingsApi = RemoteSettingsApi(clients.settingsClient()),
            tasksApi = RemoteTaskApi(clients.taskClient()),
            userApi = RemoteUserApi(clients.userClient()),
            komgaClientFactory = clients,
            offlineEvents = MutableSharedFlow(),
            serverEvents = env.offline.komgaServerEvents,
            serverUrl = { env.serverUrl.value },
        )
    }

    private val folder = books.resolve("test-" + UUID.randomUUID())
    private val libraries = mutableListOf<KomgaLibraryId>()

    /** A new library of the books [fill] writes; it goes again with [close]. */
    suspend fun library(name: String, fill: (File) -> Unit): KomgaLibraryId {
        fill(folder.resolve(name).apply { mkdirs() })
        val library = api.libraryApi.addOne(
            KomgaLibraryCreateRequest(name = "$name ${folder.name}", root = "$booksThere/${folder.name}/$name")
        )
        libraries += library.id
        return library.id
    }

    suspend fun signIn() {
        val user = api.userApi.getMe()
        env.onlineUser.value = user
        env.offline.komgaCopySync?.syncIfNeeded(user)
        env.repositories.offlineSettingsRepository.putUserId(user.id)
    }

    suspend fun eventually(what: String, condition: suspend () -> Boolean) =
        env.eventually(what, condition = condition)

    override fun close() {
        runBlocking { for (library in libraries) runCatching { api.libraryApi.deleteOne(library) } }
        folder.deleteRecursively()
        env.close()
    }

    companion object {
        /** The one the tests were given, or null: they ask nothing then. */
        fun given(): LiveKomga? {
            val names = listOf("HOST", "USER", "PASSWORD", "BOOKS", "BOOKS_THERE")
            val given = names.associateWith { System.getenv("KOMGA_LIVE_$it").orEmpty() }
            if (given.values.any(String::isBlank)) return null
            return LiveKomga(
                host = given.getValue("HOST"), user = given.getValue("USER"), password = given.getValue("PASSWORD"),
                books = File(given.getValue("BOOKS")), booksThere = given.getValue("BOOKS_THERE"),
            )
        }
    }
}
