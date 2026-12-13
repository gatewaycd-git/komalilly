// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.CancellationException
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaBookThumbnail
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import snd.komga.client.book.WPPublication
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.KomgaLibraryUpdateRequest
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.KomgaSearchOperator
import snd.komga.client.search.SeriesConditionBuilder
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.series.KomgaSeriesThumbnail

/** Tells which libraries, series and books are local (folders on this device). */
interface LocalLibraryLookup {
    suspend fun localLibraryIds(): Set<KomgaLibraryId>
    suspend fun libraryOfSeries(seriesId: KomgaSeriesId): KomgaLibraryId?
    suspend fun libraryOfBook(bookId: KomgaBookId): KomgaLibraryId?

    /**
     * Whether lists across libraries ("All libraries") may be read from the device: the Komga copy is kept and made.
     * Asked only when there are local libraries and a device API was given.
     */
    suspend fun allLibrariesFromDevice(): Boolean = false

    /** The libraries the server shown had when it last gave its list: what's listed while it doesn't answer. */
    suspend fun knownLibraries(): List<KomgaLibrary> = emptyList()
}

/**
 * The other Komga servers signed in to (several servers, step 3): the API of the one a library, series or book belongs
 * to, or null when that's the server shown (or nothing is known about the item).
 */
interface OtherServers {
    /** Whether there are any; nothing is looked up otherwise. */
    val active: Boolean
    suspend fun ofLibrary(id: KomgaLibraryId): KomgaApi?
    suspend fun ofSeries(id: KomgaSeriesId): KomgaApi?
    suspend fun ofBook(id: KomgaBookId): KomgaApi?

    /** Their libraries as far as this device knows them: never waits for a server. */
    suspend fun libraries(): List<KomgaLibrary> = emptyList()

    /** The addresses of the one shown and of the servers a library, series or book is on (null: the one shown). */
    val shownUrl: String get() = ""
    suspend fun urlOfLibrary(id: KomgaLibraryId): String? = null
    suspend fun urlOfSeries(id: KomgaSeriesId): String? = null
    suspend fun urlOfBook(id: KomgaBookId): String? = null

    /** Those that answer now, by address, in the order their lists come in. */
    suspend fun answering(): Map<String, KomgaApi> = emptyMap()

    /** The one at [url], whether it answers or not; null for the one shown. */
    suspend fun byUrl(url: String): KomgaApi? = null

    /** Which server collections and read lists are on (several servers, step 7). */
    val lists: ListOwners? get() = null
}

/** Books opened from another app ("Open with"): where they are read, or null for every other book and series. */
interface OpenedBooks {
    suspend fun ofBook(id: KomgaBookId): KomgaBookApi?
    suspend fun ofSeries(id: KomgaSeriesId): KomgaSeriesApi?
}

/**
 * Sends everything about local libraries to [local] (the offline data read as this device's user), and everything
 * else to [current] (the server, or the downloads while offline), so local libraries work the same signed in,
 * offline, or with no server at all. The library list holds both. A list that names only local libraries (or their
 * series) is read locally. One that mixes both, or names none ("All libraries"), is read from [device] (the Komga copy
 * and local libraries together, online only) when there are local libraries and the copy is kept; otherwise, and
 * for anything naming Komga libraries, series, collections or read lists only, it goes to [current]. What belongs to
 * one of [others] goes to that server, and so does a list that names only its libraries or series. Books [opened] from
 * another app are in no list at all.
 */
class LocalRoutingApi(
    private val current: KomgaApi,
    private val local: KomgaApi,
    private val lookup: LocalLibraryLookup,
    private val device: KomgaApi? = null,
    private val others: OtherServers? = null,
    private val opened: OpenedBooks? = null,
) : KomgaApi by current {
    private val router = Router(lookup, device != null, others)
    override val bookApi: KomgaBookApi =
        RoutingBookApi(current.bookApi, local.bookApi, device?.bookApi, router, opened)
    override val seriesApi: KomgaSeriesApi =
        RoutingSeriesApi(current.seriesApi, local.seriesApi, device?.seriesApi, router, opened)
    override val libraryApi: KomgaLibraryApi = RoutingLibraryApi(current.libraryApi, local.libraryApi, router)
    override val collectionsApi: KomgaCollectionsApi = RoutingCollectionsApi(current, router)
    override val readListApi: KomgaReadListApi = RoutingReadListApi(current, router)
    override val referentialApi: KomgaReferentialApi =
        RoutingReferentialApi(current.referentialApi, local.referentialApi, device?.referentialApi, router)
}

/** Where a list is read: the server (or the downloads offline), local libraries only, or the device's mix. */
internal sealed interface Source {
    data object Current : Source
    data object Local : Source
    data object Device : Source

    /** One of the other servers. */
    class Other(val api: KomgaApi) : Source
}

internal class Router(
    private val lookup: LocalLibraryLookup,
    private val hasDevice: Boolean = false,
    others: OtherServers? = null,
) {
    private val allOthers = others
    private val others get() = allOthers?.takeIf { it.active }

    suspend fun knownLibraries(): List<KomgaLibrary> = lookup.knownLibraries()
    suspend fun othersLibraries(): List<KomgaLibrary> = others?.libraries().orEmpty()
    suspend fun otherOf(id: KomgaLibraryId): KomgaApi? = others?.ofLibrary(id)
    suspend fun otherOf(id: KomgaSeriesId): KomgaApi? = others?.ofSeries(id)
    suspend fun otherOf(id: KomgaBookId): KomgaApi? = others?.ofBook(id)

    val owners: ListOwners? get() = allOthers?.lists

    suspend fun serverOfCollection(id: KomgaCollectionId): KomgaApi? =
        owners?.collections?.value?.get(id)?.let { others?.byUrl(it) }

    suspend fun serverOfReadList(id: KomgaReadListId): KomgaApi? =
        owners?.readLists?.value?.get(id)?.let { others?.byUrl(it) }

    /** The servers a list of collections or read lists comes from: all that answer, or those [libraryIds] are on. */
    suspend fun listServers(current: KomgaApi, libraryIds: List<KomgaLibraryId>?): List<ListServer> {
        val others = others ?: return listOf(ListServer(shownUrl, current, libraryIds))
        val answering = others.answering()
        if (libraryIds.isNullOrEmpty()) {
            return listOf(ListServer(others.shownUrl, current, libraryIds)) +
                answering.map { (url, api) -> ListServer(url, api, libraryIds) }
        }
        val local = lookup.localLibraryIds()
        val byServer = libraryIds.filterNot { it in local }.groupBy { others.urlOfLibrary(it) ?: others.shownUrl }
        val shown = byServer[others.shownUrl]?.let { ListServer(others.shownUrl, current, it) }
        // only local libraries: none of theirs; the one shown says so as it always did
        if (byServer.isEmpty()) return listOf(ListServer(others.shownUrl, current, libraryIds))
        return listOfNotNull(shown) + answering.mapNotNull { (url, api) ->
            byServer[url]?.let { ListServer(url, api, it) }
        }
    }

    private val shownUrl: String get() = allOthers?.shownUrl.orEmpty()

    /** The server all of these series are on; a collection can't hold several servers'. */
    suspend fun oneServerOfSeries(ids: List<KomgaSeriesId>, current: KomgaApi): Pair<String, KomgaApi> {
        val others = others ?: return shownUrl to current
        val urls = ids.map { others.urlOfSeries(it) ?: others.shownUrl }.distinct()
        if (urls.size > 1) throw SeveralServersInOneListException(COLLECTION_HOLDS_ONE_SERVERS)
        val url = urls.singleOrNull() ?: others.shownUrl
        return url to (others.byUrl(url) ?: current)
    }

    suspend fun oneServerOfBooks(ids: List<KomgaBookId>, current: KomgaApi): Pair<String, KomgaApi> {
        val others = others ?: return shownUrl to current
        val urls = ids.map { others.urlOfBook(it) ?: others.shownUrl }.distinct()
        if (urls.size > 1) throw SeveralServersInOneListException(READ_LIST_HOLDS_ONE_SERVERS)
        val url = urls.singleOrNull() ?: others.shownUrl
        return url to (others.byUrl(url) ?: current)
    }

    /** Series of another server than the collection's [server] can't go into it. */
    suspend fun refuseOthersSeries(ids: List<KomgaSeriesId>, server: KomgaApi, current: KomgaApi) {
        if (ids.any { (otherOf(it) ?: current) !== server }) {
            throw SeveralServersInOneListException(COLLECTION_HOLDS_ONE_SERVERS)
        }
    }

    suspend fun refuseOthersBooks(ids: List<KomgaBookId>, server: KomgaApi, current: KomgaApi) {
        if (ids.any { (otherOf(it) ?: current) !== server }) {
            throw SeveralServersInOneListException(READ_LIST_HOLDS_ONE_SERVERS)
        }
    }

    suspend fun sawCollectionsOf(series: KomgaSeriesId, ids: List<KomgaCollectionId>) {
        if (ids.isNotEmpty()) owners?.sawCollections(ids, others?.urlOfSeries(series) ?: shownUrl)
    }

    suspend fun sawReadListsOf(book: KomgaBookId, ids: List<KomgaReadListId>) {
        if (ids.isNotEmpty()) owners?.sawReadLists(ids, others?.urlOfBook(book) ?: shownUrl)
    }

    private companion object {
        const val COLLECTION_HOLDS_ONE_SERVERS =
            "These are on different servers. A collection holds one server's series."
        const val READ_LIST_HOLDS_ONE_SERVERS =
            "These are on different servers. A read list holds one server's books."
    }

    suspend fun library(id: KomgaLibraryId) = id in lookup.localLibraryIds()

    // no local libraries (the usual case): no lookups at all, so Komga page requests cost nothing extra
    suspend fun series(id: KomgaSeriesId): Boolean {
        val local = lookup.localLibraryIds()
        return local.isNotEmpty() && lookup.libraryOfSeries(id)?.let { it in local } == true
    }

    suspend fun book(id: KomgaBookId): Boolean {
        val local = lookup.localLibraryIds()
        return local.isNotEmpty() && lookup.libraryOfBook(id)?.let { it in local } == true
    }

    /** Where a list with this (series or book) [condition] is read. */
    suspend fun sourceOf(condition: Any?): Source {
        val named = Named()
        condition?.let { collect(it, named) }
        return source(named)
    }

    /** Where a list over [libraryIds] (null or empty: all of them) is read. */
    suspend fun sourceOf(libraryIds: Collection<KomgaLibraryId>?): Source =
        source(Named().apply { libraryIds?.let { libraries += it } })

    /** Where what can be filtered by is asked: the tags, authors and so on of a library, series, collection or list. */
    suspend fun sourceOf(
        libraryIds: List<KomgaLibraryId> = emptyList(),
        seriesId: KomgaSeriesId? = null,
        collectionId: KomgaCollectionId? = null,
        readListId: KomgaReadListId? = null,
    ): Source = source(Named().apply {
        libraries += libraryIds
        seriesId?.let { series += it }
        collectionId?.let { collections += it }
        readListId?.let { readLists += it }
    })

    private suspend fun source(named: Named): Source {
        if (named.collections.isNotEmpty() || named.readLists.isNotEmpty()) return listsServer(named)
        otherServer(named)?.let { return Source.Other(it) }
        val local = lookup.localLibraryIds()
        if (local.isEmpty() && others == null) return Source.Current
        val libraries = named.libraries + named.series.mapNotNull { lookup.libraryOfSeries(it) }
        val unknownSeries = named.series.any { lookup.libraryOfSeries(it) == null }
        // local libraries, or another server's together with something else (its own alone went to it above)
        suspend fun isElsewhere(id: KomgaLibraryId) = id in local || others?.ofLibrary(id) != null
        return when {
            libraries.isNotEmpty() && !unknownSeries && libraries.all { it in local } -> Source.Local
            // "All libraries", or libraries of several places together
            hasDevice && (libraries.isEmpty() || libraries.any { isElsewhere(it) }) &&
                lookup.allLibrariesFromDevice() -> Source.Device

            else -> Source.Current
        }
    }

    /** A list of a collection's series or a read list's books: that server's. */
    private suspend fun listsServer(named: Named): Source {
        val server = named.collections.firstNotNullOfOrNull { serverOfCollection(it) }
            ?: named.readLists.firstNotNullOfOrNull { serverOfReadList(it) }
        return server?.let { Source.Other(it) } ?: Source.Current
    }

    /** The other server everything named belongs to, if it's one; mixed lists are not for a single server. */
    private suspend fun otherServer(named: Named): KomgaApi? {
        val others = others ?: return null
        val apis = named.libraries.map { others.ofLibrary(it) } + named.series.map { others.ofSeries(it) }
        val first = apis.firstOrNull()
        return first?.takeIf { api -> apis.all { it === api } }
    }

    /** What a condition names: libraries, series, and what only Komga has. */
    private class Named {
        val libraries = mutableSetOf<KomgaLibraryId>()
        val series = mutableSetOf<KomgaSeriesId>()
        val collections = mutableSetOf<KomgaCollectionId>()
        val readLists = mutableSetOf<KomgaReadListId>()
    }

    private fun collect(condition: Any, named: Named) {
        children(condition)?.let { conditions -> return conditions.forEach { collect(it, named) } }
        when (condition) {
            is KomgaSearchCondition.LibraryId -> valueOf(condition.operator)?.let { named.libraries += it }
            is KomgaSearchCondition.SeriesId -> valueOf(condition.operator)?.let { named.series += it }
            // collections and read lists live on Komga only: also "not in" one is asked there
            is KomgaSearchCondition.CollectionId -> named.collections += idOf(condition.operator)
            is KomgaSearchCondition.ReadListId -> named.readLists += idOf(condition.operator)
            else -> Unit
        }
    }

    /** The conditions inside an all-of / any-of group, or null for a single condition. */
    private fun children(condition: Any): List<Any>? = when (condition) {
        is KomgaSearchCondition.AllOfSeries -> condition.conditions
        is KomgaSearchCondition.AnyOfSeries -> condition.conditions
        is KomgaSearchCondition.AllOfBook -> condition.conditions
        is KomgaSearchCondition.AnyOfBook -> condition.conditions
        else -> null
    }

    private fun <T> idOf(operator: KomgaSearchOperator.Equality<T>): T = when (operator) {
        is KomgaSearchOperator.Is -> operator.value
        is KomgaSearchOperator.IsNot -> operator.value
    }

    private fun <T> valueOf(operator: KomgaSearchOperator.Equality<T>): T? = when (operator) {
        is KomgaSearchOperator.Is -> operator.value
        // "not in library X" doesn't pin a list to one source
        else -> null
    }
}

private class RoutingBookApi(
    private val current: KomgaBookApi,
    private val local: KomgaBookApi,
    private val device: KomgaBookApi?,
    private val router: Router,
    private val opened: OpenedBooks?,
) : KomgaBookApi by current {
    private suspend fun of(bookId: KomgaBookId): KomgaBookApi =
        opened?.ofBook(bookId)
            ?: if (router.book(bookId)) local else router.otherOf(bookId)?.bookApi ?: current

    private fun api(source: Source) = when (source) {
        Source.Local -> local
        Source.Device -> device ?: current
        Source.Current -> current
        is Source.Other -> source.api.bookApi
    }

    override suspend fun getOne(bookId: KomgaBookId): KomeliaBook = of(bookId).getOne(bookId)
    override suspend fun getBookList(
        conditionBuilder: BookConditionBuilder,
        fullTextSearch: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaBook> = getBookList(KomgaBookSearch(conditionBuilder.toBookCondition(), fullTextSearch), pageRequest)

    override suspend fun getBookList(
        search: KomgaBookSearch,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaBook> =
        api(router.sourceOf(search.condition)).getBookList(search, pageRequest)

    /**
     * Asked for to leave them out of series' counts. Series of this device count only the files that are there, and
     * the server isn't asked about them: a book on the device has to open without it.
     */
    override suspend fun getDeletedBooks(seriesIds: List<KomgaSeriesId>): List<KomeliaBook> {
        val others = seriesIds.filterNot { opened?.ofSeries(it) != null || router.series(it) }
        return if (others.isEmpty()) emptyList() else current.getDeletedBooks(others)
    }

    // Browse > Books ("books that can be read here"): mixed like the other lists
    override suspend fun getDownloadedBookList(search: KomgaBookSearch, pageRequest: KomgaPageRequest?) =
        api(router.sourceOf(search.condition)).getDownloadedBookList(search, pageRequest)

    override suspend fun getBooksOnDeck(libraryIds: List<KomgaLibraryId>?, pageRequest: KomgaPageRequest?) =
        api(router.sourceOf(libraryIds)).getBooksOnDeck(libraryIds, pageRequest)

    override suspend fun getBookSiblingPrevious(bookId: KomgaBookId) = of(bookId).getBookSiblingPrevious(bookId)
    override suspend fun getBookSiblingNext(bookId: KomgaBookId) = of(bookId).getBookSiblingNext(bookId)
    override suspend fun updateMetadata(bookId: KomgaBookId, request: KomgaBookMetadataUpdateRequest) =
        of(bookId).updateMetadata(bookId, request)

    override suspend fun getBookPages(bookId: KomgaBookId): List<KomgaBookPage> = of(bookId).getBookPages(bookId)
    override suspend fun analyze(bookId: KomgaBookId) = of(bookId).analyze(bookId)
    override suspend fun refreshMetadata(bookId: KomgaBookId) = of(bookId).refreshMetadata(bookId)
    override suspend fun markReadProgress(bookId: KomgaBookId, request: KomgaBookReadProgressUpdateRequest) =
        of(bookId).markReadProgress(bookId, request)

    override suspend fun deleteReadProgress(bookId: KomgaBookId) = of(bookId).deleteReadProgress(bookId)
    override suspend fun deleteBook(bookId: KomgaBookId) = of(bookId).deleteBook(bookId)
    override suspend fun getDefaultThumbnail(bookId: KomgaBookId): ByteArray? = of(bookId).getDefaultThumbnail(bookId)
    override suspend fun getThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId): ByteArray =
        of(bookId).getThumbnail(bookId, thumbnailId)

    override suspend fun getThumbnails(bookId: KomgaBookId): List<KomgaBookThumbnail> =
        of(bookId).getThumbnails(bookId)
    override suspend fun uploadThumbnail(bookId: KomgaBookId, file: ByteArray, filename: String, selected: Boolean) =
        of(bookId).uploadThumbnail(bookId, file, filename, selected)

    override suspend fun selectBookThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId) =
        of(bookId).selectBookThumbnail(bookId, thumbnailId)

    override suspend fun deleteBookThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId) =
        of(bookId).deleteBookThumbnail(bookId, thumbnailId)

    override suspend fun getAllReadListsByBook(bookId: KomgaBookId) =
        if (router.book(bookId)) emptyList()
        else of(bookId).getAllReadListsByBook(bookId)
            .also { lists -> router.sawReadListsOf(bookId, lists.map { it.id }) }

    override suspend fun getPage(bookId: KomgaBookId, page: Int): ByteArray = of(bookId).getPage(bookId, page)
    override suspend fun getPageThumbnail(bookId: KomgaBookId, page: Int): ByteArray =
        of(bookId).getPageThumbnail(bookId, page)

    override suspend fun getReadiumProgression(bookId: KomgaBookId): R2Progression? =
        of(bookId).getReadiumProgression(bookId)

    override suspend fun updateReadiumProgression(bookId: KomgaBookId, progression: R2Progression) =
        of(bookId).updateReadiumProgression(bookId, progression)

    override suspend fun getReadiumPositions(bookId: KomgaBookId): R2Positions = of(bookId).getReadiumPositions(bookId)
    override suspend fun getWebPubManifest(bookId: KomgaBookId): WPPublication = of(bookId).getWebPubManifest(bookId)
    override suspend fun getBookEpubResource(bookId: KomgaBookId, resourceName: String): ByteArray =
        of(bookId).getBookEpubResource(bookId, resourceName)

    override suspend fun isContentLocal(bookId: KomgaBookId): Boolean = of(bookId).isContentLocal(bookId)
}

private class RoutingSeriesApi(
    private val current: KomgaSeriesApi,
    private val local: KomgaSeriesApi,
    private val device: KomgaSeriesApi?,
    private val router: Router,
    private val opened: OpenedBooks?,
) : KomgaSeriesApi by current {
    private suspend fun of(seriesId: KomgaSeriesId): KomgaSeriesApi =
        opened?.ofSeries(seriesId)
            ?: if (router.series(seriesId)) local else router.otherOf(seriesId)?.seriesApi ?: current

    private suspend fun of(libraryIds: List<KomgaLibraryId>?) = api(router.sourceOf(libraryIds))
    private fun api(source: Source) = when (source) {
        Source.Local -> local
        Source.Device -> device ?: current
        Source.Current -> current
        is Source.Other -> source.api.seriesApi
    }

    override suspend fun getOneSeries(seriesId: KomgaSeriesId): KomeliaSeries = of(seriesId).getOneSeries(seriesId)
    override suspend fun getSeriesList(
        conditionBuilder: SeriesConditionBuilder,
        fulltextSearch: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaSeries> =
        getSeriesList(KomgaSeriesSearch(conditionBuilder.toSeriesCondition(), fulltextSearch), pageRequest)

    override suspend fun getSeriesList(
        search: KomgaSeriesSearch,
        pageRequest: KomgaPageRequest?,
    ): Page<KomeliaSeries> =
        api(router.sourceOf(search.condition)).getSeriesList(search, pageRequest)

    override suspend fun getFirstCharacterCounts(search: KomgaSeriesSearch): Map<String, Int>? =
        api(router.sourceOf(search.condition)).getFirstCharacterCounts(search)

    override suspend fun getNewSeries(
        libraryIds: List<KomgaLibraryId>?,
        oneshot: Boolean?,
        deleted: Boolean?,
        pageRequest: KomgaPageRequest?,
    ) = of(libraryIds).getNewSeries(libraryIds, oneshot, deleted, pageRequest)

    override suspend fun getUpdatedSeries(
        libraryIds: List<KomgaLibraryId>?,
        oneshot: Boolean?,
        deleted: Boolean?,
        pageRequest: KomgaPageRequest?,
    ) = of(libraryIds).getUpdatedSeries(libraryIds, oneshot, deleted, pageRequest)

    override suspend fun analyze(seriesId: KomgaSeriesId) = of(seriesId).analyze(seriesId)
    override suspend fun refreshMetadata(seriesId: KomgaSeriesId) = of(seriesId).refreshMetadata(seriesId)
    override suspend fun markAsRead(seriesId: KomgaSeriesId) = of(seriesId).markAsRead(seriesId)
    override suspend fun markAsUnread(seriesId: KomgaSeriesId) = of(seriesId).markAsUnread(seriesId)
    override suspend fun delete(seriesId: KomgaSeriesId) = of(seriesId).delete(seriesId)
    override suspend fun update(seriesId: KomgaSeriesId, request: KomgaSeriesMetadataUpdateRequest) =
        of(seriesId).update(seriesId, request)

    override suspend fun getDefaultThumbnail(seriesId: KomgaSeriesId): ByteArray? =
        of(seriesId).getDefaultThumbnail(seriesId)

    override suspend fun getThumbnail(seriesId: KomgaSeriesId, thumbnailId: KomgaThumbnailId): ByteArray =
        of(seriesId).getThumbnail(seriesId, thumbnailId)

    override suspend fun getThumbnails(seriesId: KomgaSeriesId): List<KomgaSeriesThumbnail> =
        of(seriesId).getThumbnails(seriesId)

    override suspend fun uploadThumbnail(
        seriesId: KomgaSeriesId,
        file: ByteArray,
        filename: String,
        selected: Boolean,
    ) =
        of(seriesId).uploadThumbnail(seriesId, file, filename, selected)

    override suspend fun selectThumbnail(seriesId: KomgaSeriesId, thumbnailId: KomgaThumbnailId) =
        of(seriesId).selectThumbnail(seriesId, thumbnailId)

    override suspend fun deleteThumbnail(seriesId: KomgaSeriesId, thumbnailId: KomgaThumbnailId) =
        of(seriesId).deleteThumbnail(seriesId, thumbnailId)

    override suspend fun getAllCollectionsBySeries(seriesId: KomgaSeriesId) =
        if (router.series(seriesId)) emptyList()
        else of(seriesId).getAllCollectionsBySeries(seriesId)
            .also { lists -> router.sawCollectionsOf(seriesId, lists.map { it.id }) }
}

private class RoutingLibraryApi(
    private val current: KomgaLibraryApi,
    private val local: KomgaLibraryApi,
    private val router: Router,
) : KomgaLibraryApi by current {
    private suspend fun of(libraryId: KomgaLibraryId): KomgaLibraryApi =
        if (router.library(libraryId)) local else router.otherOf(libraryId)?.libraryApi ?: current

    /**
     * Komga's (or the downloads') libraries, the other servers', then this device's; never the same library twice.
     */
    override suspend fun getLibraries(): List<KomgaLibrary> {
        val locals = local.getLibraries()
        val localIds = locals.map { it.id }.toSet()
        // a server that can't be reached hides neither this device's libraries nor its own (its downloads are in them)
        val shown = try {
            current.getLibraries()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            router.knownLibraries().ifEmpty { if (locals.isEmpty()) throw e else emptyList() }
        }
        return ((shown + router.othersLibraries()).filterNot { it.id in localIds } + locals).distinctBy { it.id }
    }

    override suspend fun getLibrary(libraryId: KomgaLibraryId): KomgaLibrary = of(libraryId).getLibrary(libraryId)
    override suspend fun patchOne(libraryId: KomgaLibraryId, request: KomgaLibraryUpdateRequest) =
        of(libraryId).patchOne(libraryId, request)

    override suspend fun deleteOne(libraryId: KomgaLibraryId) = of(libraryId).deleteOne(libraryId)
    override suspend fun scan(libraryId: KomgaLibraryId, deep: Boolean) = of(libraryId).scan(libraryId, deep)
    override suspend fun analyze(libraryId: KomgaLibraryId) = of(libraryId).analyze(libraryId)
    override suspend fun refreshMetadata(libraryId: KomgaLibraryId) = of(libraryId).refreshMetadata(libraryId)
    override suspend fun emptyTrash(libraryId: KomgaLibraryId) = of(libraryId).emptyTrash(libraryId)
}

private class RoutingReferentialApi(
    private val current: KomgaReferentialApi,
    private val local: KomgaReferentialApi,
    private val device: KomgaReferentialApi?,
    private val router: Router,
) : KomgaReferentialApi by current {
    private suspend fun of(libraryIds: List<KomgaLibraryId>) = of(router.sourceOf(libraryIds))

    private fun of(source: Source) = when (source) {
        Source.Local -> local
        Source.Device -> device ?: current
        Source.Current -> current
        is Source.Other -> source.api.referentialApi
    }

    override suspend fun getAuthors(
        search: String?,
        role: String?,
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        pageRequest: KomgaPageRequest?,
    ) = of(router.sourceOf(libraryIds, seriesId, collectionId, readListId))
        .getAuthors(search, role, libraryIds, collectionId, seriesId, readListId, pageRequest)

    override suspend fun getBookTags(
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        libraryIds: List<KomgaLibraryId>,
    ) = of(router.sourceOf(libraryIds, seriesId, readListId = readListId)).getBookTags(seriesId, readListId, libraryIds)

    override suspend fun getSeriesTags(
        libraryId: KomgaLibraryId?,
        collectionId: KomgaCollectionId?,
    ) = of(router.sourceOf(listOfNotNull(libraryId), collectionId = collectionId))
        .getSeriesTags(libraryId, collectionId)

    override suspend fun getSharingLabels(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) = of(libraryIds).getSharingLabels(libraryIds, collectionId)

    override suspend fun getGenres(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) =
        of(libraryIds).getGenres(libraryIds, collectionId)

    override suspend fun getTags(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) =
        of(libraryIds).getTags(libraryIds, collectionId)

    override suspend fun getLanguages(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) =
        of(libraryIds).getLanguages(libraryIds, collectionId)

    override suspend fun getPublishers(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) =
        of(libraryIds).getPublishers(libraryIds, collectionId)

    override suspend fun getAgeRatings(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) =
        of(libraryIds).getAgeRatings(libraryIds, collectionId)

    override suspend fun getSeriesReleaseDates(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
    ) = of(libraryIds).getSeriesReleaseDates(libraryIds, collectionId)
}
