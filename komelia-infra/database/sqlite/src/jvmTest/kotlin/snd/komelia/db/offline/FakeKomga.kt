// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A small Komga server for tests: real HTTP on a local port, answering the calls a download and a sync make
 * with JSON shaped like Komga's. Tests add libraries, series and books, and can make it misbehave.
 */
class FakeKomga(
    /** The id of the account signed in here (Komga's are random: another server's is another one). */
    @Volatile var userId: String = USER_ID,
) : AutoCloseable {
    /** What a server in trouble does with every request (several servers: the other one must not notice). */
    enum class Trouble {
        /** Takes the request and never answers. */
        HANGS,

        /** Announces a whole answer and hangs up half-way. */
        HANGS_UP,

        /** Answers with something that isn't what was asked for, as a Wi-Fi sign-in page does. */
        NONSENSE,
    }

    @Volatile
    var trouble: Trouble? = null

    /** How long every answer takes. */
    @Volatile
    var answersAfterMillis: Long = 0

    /** Whether the sign-in is still accepted; 401 for everything otherwise. */
    @Volatile
    var signInAccepted = true

    class Library(val id: String, val name: String)
    class Series(val id: String, val libraryId: String, val name: String) {
        /** When Komga last changed the series (a rescan, a book added), as an ISO date. */
        @Volatile var lastModified: String = DATE
    }
    class Book(
        val id: String,
        val seriesId: String,
        val number: Int,
        val fileName: String,
        val pages: List<String>,
        @Volatile var file: ByteArray,
        @Volatile var title: String,
        /** Komga keeps a book whose file is gone, marked deleted ("Unavailable"), until the trash is emptied. */
        @Volatile var deleted: Boolean = false,
        /** The user's reading progress: the page reached, or null when unread. */
        @Volatile var pageRead: Int? = null,
        /** When Komga last changed the book itself (metadata edits don't count, as in Komga). */
        @Volatile var lastModified: String = DATE,
        /** When the reading progress last changed. */
        @Volatile var progressModified: String = DATE,
        /** When it was begun. */
        @Volatile var progressCreated: String = DATE,
        @Volatile var isEpub: Boolean = false,
    )

    val libraries = ConcurrentHashMap<String, Library>()
    val series = ConcurrentHashMap<String, Series>()
    val books = ConcurrentHashMap<String, Book>()

    /**
     * The cover named each time a book's or series' covers are asked for, by its id: the first, the second, and so on;
     * the last one from then on. None when it isn't here.
     */
    val coversNamed = ConcurrentHashMap<String, List<String>>()
    private val coversAsked = ConcurrentHashMap<String, Int>()

    /** The covers that can be loaded; one that is named and not here is gone again. */
    val covers = ConcurrentHashMap<String, ByteArray>()

    private fun coversJson(owner: String, ownerField: String): String {
        val named = coversNamed[owner] ?: return "[]"
        val cover = named[(coversAsked.merge(owner, 1, Int::plus)!! - 1).coerceAtMost(named.lastIndex)]
        return """[{"id":"$cover","$ownerField":"$owner","type":"SIDECAR","selected":true,""" +
            """"mediaType":"image/jpeg","fileSize":3,"width":1,"height":1}]"""
    }

    /** A book's or series' covers, or one of them. */
    private fun HttpExchange.answerCovers(isBook: Boolean, owner: String, tail: String) {
        if (tail == "thumbnails") respond(200, coversJson(owner, if (isBook) "bookId" else "seriesId"))
        else covers[tail.substringAfter('/')]?.let { respondFile(it) } ?: respond(404, """{"message":"Not Found"}""")
    }

    /** Every request received, as "METHOD /path". */
    val requests = CopyOnWriteArrayList<String>()

    /** Every request with its query string, as "METHOD /path?query" (no "?" when there is none). */
    val requestsWithQuery = CopyOnWriteArrayList<String>()

    /**
     * Whether this server has the /api/v2 lookups (Komga 1.26.0+) and the /api/v1 ones (gone in Komga 2.0).
     * Both on is a 1.26-1.30 server.
     */
    @Volatile
    var hasNewLookups = true

    @Volatile
    var hasOldLookups = true

    @Volatile
    var hasLetterCounts = true
    val letterSearches = CopyOnWriteArrayList<String>()

    /** Reading progress the app sent, as "bookId JSON-body", in order. */
    val progressUpdates = CopyOnWriteArrayList<String>()

    /** Requests no route answered: a test relying on one of these is talking to a server that isn't there. */
    val unhandled = CopyOnWriteArrayList<String>()

    /** The libraries the signed-in user may see; null for all of them (an admin's default). */
    @Volatile
    var userLibraries: List<String>? = null

    private fun userJson() =
        userLibraries?.let { user(userId, all = false, ids = it) } ?: user(userId, all = true, ids = emptyList())

    /** Return a status code to fail the request for that path, or null to answer normally. */
    @Volatile
    var failWith: (path: String) -> Int? = { null }

    /** Called before a page of a paged list is answered (e.g. to change the list while it is being read). */
    @Volatile
    var beforeListPage: (path: String, page: Int) -> Unit = { _, _ -> }

    /** Books whose answers hold something no client understands, as a newer Komga's could. */
    @Volatile
    var garbledBooks: Set<String> = emptySet()

    /** When set, book files end after this many bytes although the full length was announced. */
    @Volatile
    var cutFilesAfter: Int? = null

    /** Open live-event connections (Komga's /sse/v1/events), each with its queue of events to send. */
    private val eventStreams = CopyOnWriteArrayList<LinkedBlockingQueue<String>>()

    @Volatile
    private var closed = false

    /** How many clients are listening to live events. */
    val eventListeners: Int get() = eventStreams.size

    /** Sends a live event to every listening client, as Komga does (e.g. "BookAdded" with its JSON). */
    fun pushEvent(name: String, json: String) = eventStreams.forEach { it.put("event:$name\ndata:$json\n\n") }

    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var server = listen(port = 0)
    private val port = server.address.port
    val url: String = "http://127.0.0.1:$port"

    private fun listen(port: Int): HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0).apply {
        createContext("/") { exchange -> exchange.use { handle(it) } }
        // a live-event connection stays open: other requests are answered on other threads
        executor = this@FakeKomga.executor
        start()
    }

    /** Switched off: nothing listens at its address any more. */
    fun switchOff() {
        dropEventStreams()
        server.stop(0)
    }

    /** Back at the same address, with everything it had. */
    fun switchOn() {
        server = listen(port)
    }

    /** The live-event connections break, with the server itself fine. */
    fun dropEventStreams() = eventStreams.forEach { it.put(HANG_UP) }

    fun library(id: String, name: String) = Library(id, name).also { libraries[id] = it }
    fun series(id: String, library: Library, name: String) = Series(id, library.id, name).also { series[id] = it }

    /** Adds a comic with [pageCount] pages; its file is a real zip of small page files. */
    fun book(id: String, series: Series, number: Int, pageCount: Int = 3): Book {
        val pages = (1..pageCount).map { "%03d.jpg".format(it) }
        return Book(
            id = id,
            seriesId = series.id,
            number = number,
            fileName = "Volume %02d.cbz".format(number),
            pages = pages,
            file = cbz(pages.associateWith { "$id $it".encodeToByteArray() }),
            title = "Volume $number",
        ).also { books[id] = it }
    }

    override fun close() {
        closed = true
        server.stop(0)
        executor.shutdownNow()
    }

    private fun HttpExchange.answerLetterCounts() {
        if (!hasLetterCounts) return notHandled()
        letterSearches += requestBody.readBytes().decodeToString()
        val groups = series.values.groupingBy { it.name.take(1).lowercase() }.eachCount()
        val counts = groups.map { (group, count) -> """{"group":"$group","count":$count}""" }
        respond(200, counts.joinToString(",", "[", "]"))
    }

    // a routing table: one line per address the app asks for, best read top to bottom in one place
    @Suppress("CyclomaticComplexMethod")
    private fun handle(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val method = exchange.requestMethod
        requests += "$method $path"
        requestsWithQuery += "$method $path" + (exchange.requestURI.rawQuery?.let { "?$it" } ?: "")
        if (answersAfterMillis > 0) Thread.sleep(answersAfterMillis)
        if (!signInAccepted) return exchange.respond(401, """{"message":"Unauthorized"}""")
        trouble?.let { return exchange.beInTrouble(it) }
        failWith(path)?.let { return exchange.respond(it, """{"message":"fake failure"}""") }

        val segments = path.trim('/').split('/')
        val id = segments.getOrNull(3)
        val tail = segments.drop(4).joinToString("/")
        when {
            path == "/api/v2/users/me" -> exchange.respond(200, userJson())
            path == "/sse/v1/events" -> exchange.streamEvents()
            path in NEW_LOOKUPS ->
                if (hasNewLookups) exchange.respond(200, pageJson(NEW_LOOKUPS.getValue(path)))
                else exchange.notHandled()

            path in OLD_LOOKUPS ->
                if (hasOldLookups) exchange.respond(200, "[${OLD_LOOKUPS.getValue(path).joinToString(",")}]")
                else exchange.notHandled()

            path == "/api/v1/libraries" -> {
                val all = libraries.values.sortedBy { it.id }
                exchange.respond(200, all.joinToString(",", "[", "]") { libraryJson(it) })
            }

            path == "/api/v1/series/list/alphabetical-groups" -> exchange.answerLetterCounts()

            // the whole library, a page at a time (the Komga copy's first sync)
            method == "POST" && path == "/api/v1/series/list" ->
                exchange.respondPaged { sortedSeries(exchange.sort).map(::seriesJson) }

            segments.take(3) == listOf("api", "v1", "libraries") && id != null && tail.isEmpty() ->
                exchange.respondOrNotFound(libraries[id]?.let(::libraryJson))

            "collections" in path || "readlists" in path -> exchange.answerLists(segments, id, tail)

            "thumbnails" in segments && id != null -> exchange.answerCovers(isBook = segments[2] == "books", id, tail)

            segments.take(3) == listOf("api", "v1", "series") && id != null -> when (tail) {
                "" -> exchange.respondOrNotFound(series[id]?.let(::seriesJson))
                else -> exchange.notHandled()
            }

            method == "POST" && path == "/api/v1/books/list" -> {
                val body = exchange.requestBody.readBytes().decodeToString()
                val wanted = books.values.filter { "\"${it.seriesId}\"" in body }.sortedBy { it.number }
                // no series named: every book, a page at a time
                if (wanted.isEmpty() && "seriesId" !in body) {
                    exchange.respondPaged { sortedBooks(exchange.sort).map(::bookJson) }
                } else {
                    exchange.respond(200, pageJson(wanted.map(::bookJson)))
                }
            }

            segments.take(3) == listOf("api", "v1", "books") && id != null -> {
                val book = books[id] ?: return exchange.respond(404, """{"message":"Not Found"}""")
                when (tail) {
                    "" -> exchange.respond(200, bookJson(book))
                    "pages" -> exchange.respond(200, pagesJson(book))
                    "pages/1" -> exchange.respondFile("${book.id} page 1".encodeToByteArray())
                    "file" -> exchange.respondFile(book.file)
                    "read-progress" if method == "PATCH" -> exchange.updateProgress(book)
                    else -> exchange.notHandled()
                }
            }

            else -> exchange.notHandled()
        }
    }

    /** A collection (of series) or a read list (of books). */
    class ItemList(val id: String, val name: String, @Volatile var items: List<String>)

    val collections = java.util.concurrent.ConcurrentHashMap<String, ItemList>()
    val readLists = java.util.concurrent.ConcurrentHashMap<String, ItemList>()

    fun collection(id: String, name: String, vararg series: Series) =
        ItemList(id, name, series.map { it.id }).also { collections[id] = it }

    fun readList(id: String, name: String, vararg books: Book) =
        ItemList(id, name, books.map { it.id }).also { readLists[id] = it }

    /** /collections, /readlists, one of them, or a series' collections. */
    private fun HttpExchange.answerLists(segments: List<String>, id: String?, tail: String) {
        val isReadList = "readlists" in segments
        val lists = if (isReadList) readLists else collections
        when {
            segments[2] == "series" && tail == "collections" -> {
                val holding = collections.values.filter { id in it.items }
                respond(200, holding.joinToString(",", "[", "]") { listJson(it, isReadList = false) })
            }

            segments[2] !in listOf("collections", "readlists") -> notHandled()
            id == null && requestMethod == "POST" -> respond(200, listJson(newList(lists), isReadList))
            id == null -> respond(200, pageJson(lists.values.sortedBy { it.name }.map { listJson(it, isReadList) }))
            requestMethod == "PATCH" -> {
                lists.getValue(id).items = idsIn(requestBody.readBytes().decodeToString())
                sendResponseHeaders(204, -1)
                close()
            }

            else -> respondOrNotFound(lists[id]?.let { listJson(it, isReadList) })
        }
    }

    private fun HttpExchange.newList(lists: MutableMap<String, ItemList>): ItemList {
        val body = requestBody.readBytes().decodeToString()
        val name = Regex(""""name"\s*:\s*"([^"]*)"""").find(body)!!.groupValues[1]
        return ItemList("$userId-$name", name, idsIn(body)).also { lists[it.id] = it }
    }

    private fun idsIn(body: String) = ID.findAll(body.substringAfter("[")).map { it.groupValues[1] }.toList()

    private fun listJson(list: ItemList, isReadList: Boolean): String {
        val items = list.items.joinToString(",", "[", "]") { "\"$it\"" }
        val kind = if (isReadList) """"summary":"","bookIds":$items""" else """"seriesIds":$items"""
        return """{"id":"${list.id}","name":"${list.name}","ordered":false,$kind,"createdDate":"$DATE",
            "lastModifiedDate":"$DATE","filtered":false}"""
    }

    private fun HttpExchange.respondPaged(list: () -> List<String>) {
        val query = requestURI.rawQuery.orEmpty().split('&')
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        val size = query["size"]?.toIntOrNull() ?: 20
        val page = query["page"]?.toIntOrNull() ?: 0
        beforeListPage(requestURI.path, page)
        val all = list()
        val content = all.drop(page * size).take(size)
        val pages = (all.size + size - 1) / size
        respond(
            200,
            """
            {"content":[${content.joinToString(",")}],
            "pageable":{"sort":{"sorted":false,"unsorted":true,"empty":true},"offset":${page * size},
            "pageNumber":$page,"pageSize":$size,"paged":true,"unpaged":false},
            "sort":{"sorted":false,"unsorted":true,"empty":true},"totalElements":${all.size},"totalPages":$pages,
            "last":${page >= pages - 1},"number":$page,"first":${page == 0},"numberOfElements":${content.size},
            "size":$size,"empty":${content.isEmpty()}}
            """.trimIndent(),
        )
    }

    private fun sortedSeries(sort: String): List<Series> {
        val all = series.values.sortedBy { it.id }
        return if ("lastModified" in sort) all.sortedByDescending { it.lastModified } else all
    }

    private fun sortedBooks(sort: String): List<Book> {
        val all = books.values.sortedBy { it.id }
        return when {
            // never-read books last, as Komga's descending sort puts them
            "readProgress.lastModified" in sort ->
                all.sortedByDescending { book -> book.pageRead?.let { book.progressModified } ?: "" }

            "lastModified" in sort -> all.sortedByDescending { it.lastModified }
            else -> all
        }
    }

    /** The request's sort, e.g. "lastModified,desc" (empty when unsorted). */
    private val HttpExchange.sort: String
        get() = requestURI.rawQuery.orEmpty().split('&').filter { it.startsWith("sort=") }
            .joinToString(";") { java.net.URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8) }

    private fun HttpExchange.beInTrouble(trouble: Trouble) {
        when (trouble) {
            Trouble.HANGS -> while (!closed && this@FakeKomga.trouble == Trouble.HANGS) Thread.sleep(20)
            Trouble.NONSENSE -> {
                responseHeaders.add("Content-Type", "text/html")
                val page = "<html>Sign in to the Wi-Fi</html>".encodeToByteArray()
                sendResponseHeaders(200, page.size.toLong())
                responseBody.write(page)
            }

            Trouble.HANGS_UP -> runCatching {
                responseHeaders.add("Content-Type", "application/json")
                sendResponseHeaders(200, 10_000)
                responseBody.write("{\"id\":".encodeToByteArray())
                responseBody.flush()
            }
        }
    }

    private fun HttpExchange.streamEvents() {
        responseHeaders.add("Content-Type", "text/event-stream")
        sendResponseHeaders(200, 0)
        val queue = LinkedBlockingQueue<String>()
        eventStreams += queue
        try {
            // something at once, so the client's session opens
            responseBody.write(":connected\n\n".encodeToByteArray())
            responseBody.flush()
            // a stream of a server instance switched off ends too: one that opened just as it was switched off
            // never got the hang-up, and its client is gone, so it would wait (and count as listening) for good
            while (!closed && httpContext.server === server) {
                val event = queue.poll(100, TimeUnit.MILLISECONDS) ?: continue
                if (event == HANG_UP) break
                responseBody.write(event.encodeToByteArray())
                responseBody.flush()
            }
        } catch (_: java.io.IOException) {
            // the client went away
        } finally {
            eventStreams -= queue
        }
    }

    /** Komga's PATCH read-progress: {"page":N} or {"completed":true}; answers 204, or 400 to a page too far. */
    private fun HttpExchange.updateProgress(book: Book) {
        val body = requestBody.readBytes().decodeToString()
        progressUpdates += "${book.id} $body"
        val page = Regex(""""page":(\d+)""").find(body)?.groupValues?.get(1)?.toInt()
        if (page != null && page !in 1..book.pages.size) return respond(400, """{"message":"Page argument ($page)"}""")
        book.pageRead = if ("\"completed\":true" in body) book.pages.size else page ?: book.pageRead
        book.progressModified = java.time.Instant.now().toString()
        sendResponseHeaders(204, -1)
    }

    private fun HttpExchange.notHandled() {
        unhandled += "$requestMethod ${requestURI.path}"
        respond(404, """{"message":"Not Found"}""")
    }

    private fun HttpExchange.respondOrNotFound(json: String?) =
        if (json == null) respond(404, """{"message":"Not Found"}""") else respond(200, json)

    private fun HttpExchange.respond(status: Int, json: String) {
        val bytes = json.encodeToByteArray()
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.write(bytes)
    }

    private fun HttpExchange.respondFile(bytes: ByteArray) {
        responseHeaders.add("Content-Type", "application/zip")
        sendResponseHeaders(200, bytes.size.toLong())
        val cut = cutFilesAfter
        if (cut == null) {
            responseBody.write(bytes)
        } else {
            // the connection drops part-way: the announced length is never reached
            runCatching {
                responseBody.write(bytes, 0, cut.coerceAtMost(bytes.size - 1))
                responseBody.flush()
            }
        }
    }

    private fun libraryJson(library: Library) = """
        {"id":"${library.id}","name":"${library.name}","root":"/comics",
        "importComicInfoBook":true,"importComicInfoSeries":true,"importComicInfoCollection":true,
        "importComicInfoReadList":true,"importComicInfoSeriesAppendVolume":true,"importEpubBook":true,
        "importEpubSeries":true,"importMylarSeries":true,"importLocalArtwork":true,"importBarcodeIsbn":false,
        "scanForceModifiedTime":false,"scanInterval":"DAILY","scanOnStartup":false,"scanCbx":true,"scanPdf":true,
        "scanEpub":true,"scanDirectoryExclusions":[],"repairExtensions":false,"convertToCbz":false,
        "emptyTrashAfterScan":false,"seriesCover":"FIRST","hashFiles":true,"hashPages":false,"hashKoreader":false,
        "analyzeDimensions":true,"oneshotsDirectory":null,"unavailable":false}
    """.trimIndent()

    private fun seriesJson(series: Series): String {
        val count = books.values.count { it.seriesId == series.id }
        return """
            {"id":"${series.id}","libraryId":"${series.libraryId}","name":"${series.name}",
            "url":"/comics/${series.name}","created":"$DATE","lastModified":"${series.lastModified}","fileLastModified":"$DATE",
            "booksCount":$count,"booksReadCount":0,"booksUnreadCount":$count,"booksInProgressCount":0,
            "metadata":{"status":"ONGOING","statusLock":false,"title":"${series.name}","titleLock":false,
            "titleSort":"${series.name}","titleSortLock":false,"summary":"","summaryLock":false,
            "readingDirection":"LEFT_TO_RIGHT","readingDirectionLock":false,"publisher":"","publisherLock":false,
            "ageRating":null,"ageRatingLock":false,"language":"en","languageLock":false,"genres":[],
            "genresLock":false,"tags":[],"tagsLock":false,"totalBookCount":null,"totalBookCountLock":false,
            "sharingLabels":[],"sharingLabelsLock":false,"links":[],"linksLock":false,"alternateTitles":[],
            "alternateTitlesLock":false,"created":"$DATE","lastModified":"$DATE"},
            "booksMetadata":{"authors":[],"tags":[],"releaseDate":null,"summary":"","summaryNumber":"",
            "created":"$DATE","lastModified":"$DATE"},
            "deleted":false,"oneshot":false}
        """.trimIndent()
    }

    private fun progressJson(page: Int, completed: Boolean, modified: String, created: String = DATE) = """
        {"page":$page,"completed":$completed,"readDate":"$modified","created":"$created","lastModified":"$modified",
        "deviceId":"","deviceName":""}
    """.trimIndent()

    private fun bookJson(book: Book): String {
        val progress = book.pageRead?.let { page ->
            progressJson(page, page >= book.pages.size, book.progressModified, book.progressCreated)
        }
        val profile = if (book.isEpub) "EPUB" else "DIVINA"
        val series = series.getValue(book.seriesId)
        val number = if (book.id in garbledBooks) "\"first\"" else book.number.toString()
        return """
            {"id":"${book.id}","seriesId":"${series.id}","seriesTitle":"${series.name}",
            "libraryId":"${series.libraryId}","name":"${book.title}",
            "url":"/comics/${series.name}/${book.fileName}","number":$number,
            "created":"$DATE","lastModified":"${book.lastModified}","fileLastModified":"$DATE",
            "sizeBytes":${book.file.size},"size":"1 KiB",
            "media":{"status":"READY","mediaType":"application/zip","pagesCount":${book.pages.size},"comment":"",
            "epubDivinaCompatible":false,"epubIsKepub":false,"mediaProfile":"$profile"},
            "metadata":{"title":"${book.title}","titleLock":false,"summary":"","summaryLock":false,
            "number":"${book.number}","numberLock":false,"numberSort":${book.number}.0,"numberSortLock":false,
            "releaseDate":null,"releaseDateLock":false,"authors":[],"authorsLock":false,"tags":[],"tagsLock":false,
            "isbn":"","isbnLock":false,"links":[],"linksLock":false,"created":"$DATE","lastModified":"$DATE"},
            "readProgress":${progress ?: "null"},"deleted":${book.deleted},"fileHash":"","oneshot":false}
        """.trimIndent()
    }

    private fun pagesJson(book: Book) = book.pages.mapIndexed { index, name ->
        """{"number":${index + 1},"fileName":"$name","mediaType":"image/jpeg","width":100,"height":150,""" +
                """"sizeBytes":10,"size":"10 B"}"""
    }.joinToString(",", "[", "]")

    private fun pageJson(content: List<String>) = """
        {"content":[${content.joinToString(",")}],
        "pageable":{"sort":{"sorted":false,"unsorted":true,"empty":true},"offset":0,"pageNumber":0,
        "pageSize":${content.size.coerceAtLeast(1)},"paged":false,"unpaged":true},
        "totalElements":${content.size},"totalPages":1,"last":true,"number":0,
        "sort":{"sorted":false,"unsorted":true,"empty":true},"first":true,
        "numberOfElements":${content.size},"size":${content.size},"empty":${content.isEmpty()}}
    """.trimIndent()

    companion object {
        private val ID = Regex(""""([^"]+)"""")
        /** The v2 lookups and what each answers (already JSON values). Age ratings are numbers in v2. */
        val NEW_LOOKUPS = mapOf(
            "/api/v2/genres" to listOf("\"Crime\"", "\"Horror\""),
            "/api/v2/tags" to listOf("\"noir\"", "\"southern\""),
            "/api/v2/publishers" to listOf("\"Image\""),
            "/api/v2/languages" to listOf("\"en\""),
            "/api/v2/age-ratings" to listOf("13", "18"),
            "/api/v2/sharing-labels" to listOf("\"kids\""),
            "/api/v2/series/release-years" to listOf("\"2014\"", "\"2022\""),
            "/api/v2/authors" to listOf("""{"name":"Jason Aaron","role":"writer"}"""),
            "/api/v2/authors/names" to listOf("\"Jason Aaron\""),
            "/api/v2/authors/roles" to listOf("\"writer\""),
        )

        /** The v1 lookups Komga 2.0 removes; same data, as plain arrays of text. */
        val OLD_LOOKUPS = mapOf(
            "/api/v1/genres" to listOf("\"Crime\"", "\"Horror\""),
            "/api/v1/tags" to listOf("\"noir\"", "\"southern\""),
            "/api/v1/tags/book" to listOf("\"noir\"", "\"southern\""),
            "/api/v1/tags/series" to listOf("\"noir\"", "\"southern\""),
            "/api/v1/publishers" to listOf("\"Image\""),
            "/api/v1/languages" to listOf("\"en\""),
            "/api/v1/age-ratings" to listOf("\"13\"", "\"18\""),
            "/api/v1/sharing-labels" to listOf("\"kids\""),
            "/api/v1/series/release-dates" to listOf("\"2014\"", "\"2022\""),
            "/api/v1/authors/names" to listOf("\"Jason Aaron\""),
            "/api/v1/authors/roles" to listOf("\"writer\""),
        )

        const val USER_ID = "user1"
        const val DATE = "2026-01-01T00:00:00Z"
        private const val HANG_UP = "hang up"
        private fun user(id: String, all: Boolean, ids: List<String>) = """{"id":"$id","email":"$id@example.com",
            "roles":["USER"],"sharedAllLibraries":$all,"sharedLibrariesIds":[${ids.joinToString { "\"$it\"" }}],
            "labelsAllow":[],"labelsExclude":[],"ageRestriction":null}"""

        fun cbz(entries: Map<String, ByteArray>): ByteArray {
            val bytes = ByteArrayOutputStream()
            ZipOutputStream(bytes).use { zip ->
                for ((name, content) in entries) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content)
                    zip.closeEntry()
                }
            }
            return bytes.toByteArray()
        }
    }
}
