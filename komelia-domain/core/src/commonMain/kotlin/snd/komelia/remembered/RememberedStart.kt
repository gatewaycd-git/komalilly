// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.remembered

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.user.KomgaUser

private val logger = KotlinLogging.logger("snd.komelia.remembered.RememberedStart")

/** How many Homes (one per choice of libraries) are kept for each server; the ones opened last stay. */
private const val HOMES_KEPT = 4

/** One shelf of Home as it was shown: its filter and the books or the series on it. */
@Serializable
data class RememberedShelf(
    val filter: HomeScreenFilter,
    val books: List<KomeliaBook>? = null,
    val series: List<KomeliaSeries>? = null,
)

private val filterJson = Json { encodeDefaults = true }

/**
 * Whether this shelf was kept for [filter]: compared as written, since a row's search conditions don't compare equal
 * once read back from the file.
 */
fun RememberedShelf.isFor(filter: HomeScreenFilter): Boolean =
    this.filter == filter ||
        runCatching {
            filterJson.encodeToString(HomeScreenFilter.serializer(), this.filter) ==
                filterJson.encodeToString(HomeScreenFilter.serializer(), filter)
        }.getOrDefault(false)

/** Home's Continue reading card: the book and the next ones of its series. */
@Serializable
data class RememberedHero(val book: KomeliaBook, val upNext: List<KomeliaBook>)

/** Home as it was shown last, for one choice of libraries. */
@Serializable
data class RememberedHome(
    val shelves: List<RememberedShelf>,
    val hero: RememberedHero? = null,
    val heroLocal: RememberedHero? = null,
)

/** What the app knew of one server when it last answered: the account, its libraries and Home. */
@Serializable
data class RememberedServer(
    val user: KomgaUser,
    val libraries: List<KomgaLibrary>,
    /** by [Home's choice of libraries][snd.komelia.ui.library.LibraryChoice], the one opened last first */
    val homes: Map<String, RememberedHome> = emptyMap(),
)

@Serializable
private data class RememberedFile(
    val version: Int = FILE_VERSION,
    val servers: Map<String, RememberedServer> = emptyMap(),
)

private const val FILE_VERSION = 1

/**
 * fork: what the app opens with before the server answers. Each sign-in that goes through keeps the account and the
 * libraries; Home keeps the rows it showed. On the next start the app opens at once with these (the covers are in the
 * image cache), asks the server in the background and brings everything up to date in place. Kept in one small file
 * in the app's own folder; a file that can't be read counts as nothing remembered (the app then waits for the server
 * as before), and it is written again with the next answer.
 *
 * [file] null (the web app): nothing is kept.
 */
class RememberedStart(
    private val file: Path?,
    /** where the file is read and written: off the main thread (tests run it in place) */
    private val fileContext: CoroutineContext = Dispatchers.Default,
) {
    private val mutex = Mutex()
    @Volatile
    private var loaded: RememberedFile? = null
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    /**
     * [value] as the file holds it. A series' reading direction may be empty, but the client writes an empty one as
     * null and reads only text back (blank text is empty): it is written as blank text.
     */
    private fun <T> encode(serializer: KSerializer<T>, value: T): String =
        blankEmptyReadingDirections(json.encodeToJsonElement(serializer, value)).toString()

    private fun blankEmptyReadingDirections(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { (key, inside) ->
            val emptyDirection = key == "readingDirection" && inside is JsonNull
            if (emptyDirection) JsonPrimitive("") else blankEmptyReadingDirections(inside)
        })
        is JsonArray -> JsonArray(element.map { blankEmptyReadingDirections(it) })
        else -> element
    }

    /** What's known of the server at [url], or null. */
    suspend fun server(url: String): RememberedServer? = read { it.servers[url] }

    /** Home for [url]'s [libraries] choice, as it was shown last. */
    suspend fun home(url: String, libraries: String): RememberedHome? = read { it.servers[url]?.homes?.get(libraries) }

    /**
     * Home for [url]'s [libraries] choice if the file has been read already (the sign-in reads it first), without
     * waiting: so Home's first frame can show it.
     */
    fun homeAlreadyRead(url: String, libraries: String): RememberedHome? =
        loaded?.servers?.get(url)?.homes?.get(libraries)

    /** A sign-in went through: keeps the account and the libraries (Home stays as it was). */
    suspend fun rememberSignIn(url: String, user: KomgaUser, libraries: List<KomgaLibrary>) = change { known ->
        val before = known.servers[url]
        // another account at this address: what the other one's Home showed is not this one's
        val homes = if (before?.user?.id == user.id) before.homes else emptyMap()
        known.copy(servers = known.servers + (url to RememberedServer(user, libraries, homes)))
    }

    /** Home loaded: keeps what it shows, for [url]'s [libraries] choice. Nothing without a sign-in kept for [url]. */
    suspend fun rememberHome(url: String, libraries: String, home: RememberedHome) = change { known ->
        val server = known.servers[url] ?: return@change known
        val homes = mapOf(libraries to home) + server.homes.filterKeys { it != libraries }.entries.take(HOMES_KEPT - 1)
            .associate { it.key to it.value }
        known.copy(servers = known.servers + (url to server.copy(homes = homes)))
    }

    /** Signed out of [url] (or it was removed): nothing of it is kept. */
    suspend fun forget(url: String) = change { known ->
        if (url !in known.servers) known else known.copy(servers = known.servers - url)
    }

    private suspend fun <T> read(pick: (RememberedFile) -> T): T? {
        if (file == null) return null
        return mutex.withLock { pick(loadLocked()) }
    }

    private suspend fun change(update: (RememberedFile) -> RememberedFile) {
        if (file == null) return
        mutex.withLock {
            val before = loadLocked()
            val after = update(before)
            if (after == before) return@withLock
            // checked item by item, off the main thread like the writing
            val writable = withContext(fileContext) { writable(after) }
            loaded = writable
            writeLocked(writable)
        }
    }

    /**
     * What can be written of [content]: an item the file can't hold, or that wouldn't read back from it (a value
     * missing that should be there, as a library from an older install can have), is left out, so it doesn't take the
     * rest with it. Each one left out is logged with what it holds.
     */
    private fun writable(content: RememberedFile): RememberedFile {
        fun <T> List<T>.keepWritable(serializer: KSerializer<T>, what: String): List<T> = filter { item ->
            val ok = runCatching { json.decodeFromString(serializer, encode(serializer, item)) }
                .onFailure { logger.warn(it) { "A $what can't be kept to open with, left out: $item" } }
                .isSuccess
            ok
        }
        fun RememberedHero.writable() = takeIf { hero ->
            listOf(hero).keepWritable(RememberedHero.serializer(), "Continue reading card").isNotEmpty()
        }
        return content.copy(
            servers = content.servers.mapValues { (_, server) ->
                server.copy(
                    libraries = server.libraries.keepWritable(KomgaLibrary.serializer(), "library"),
                    homes = server.homes.mapValues { (_, home) ->
                        home.copy(
                            shelves = home.shelves.map { shelf ->
                                shelf.copy(
                                    books = shelf.books?.keepWritable(KomeliaBook.serializer(), "book"),
                                    series = shelf.series?.keepWritable(KomeliaSeries.serializer(), "series"),
                                )
                            }.keepWritable(RememberedShelf.serializer(), "shelf"),
                            hero = home.hero?.writable(),
                            heroLocal = home.heroLocal?.writable(),
                        )
                    },
                )
            }.filterValues { server ->
                listOf(server.user).keepWritable(KomgaUser.serializer(), "account").isNotEmpty()
            },
        )
    }

    private suspend fun loadLocked(): RememberedFile {
        loaded?.let { return it }
        val read = withContext(fileContext) { readFile() }
        loaded = read
        return read
    }

    private fun readFile(): RememberedFile {
        val path = file ?: return RememberedFile()
        return try {
            if (!SystemFileSystem.exists(path)) return RememberedFile()
            val text = SystemFileSystem.source(path).buffered().use { it.readString() }
            val decoded = json.decodeFromString<RememberedFile>(text)
            // a file from a later version of the app (after going back to an older one): not read, nothing breaks
            if (decoded.version != FILE_VERSION) RememberedFile() else decoded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "What the app opens with couldn't be read; it waits for the server this time" }
            RememberedFile()
        }
    }

    /** Written beside the file and then moved over it, so a write cut short never leaves half a file. */
    private suspend fun writeLocked(content: RememberedFile) = withContext(fileContext) {
        val path = file ?: return@withContext
        val temporary = Path(path.toString() + ".new")
        try {
            path.parent?.let { if (!SystemFileSystem.exists(it)) SystemFileSystem.createDirectories(it) }
            val text = encode(RememberedFile.serializer(), content)
            SystemFileSystem.sink(temporary).buffered().use { it.writeString(text) }
            SystemFileSystem.atomicMove(temporary, path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "What the app opens with couldn't be kept; the next start waits for the server" }
            runCatching { SystemFileSystem.delete(temporary, mustExist = false) }
        }
    }
}
