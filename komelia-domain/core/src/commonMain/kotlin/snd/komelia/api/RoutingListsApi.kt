// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komga.client.book.KomgaBookId
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionCreateRequest
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionQuery
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.Page
import snd.komga.client.common.Pageable
import snd.komga.client.common.PatchValue
import snd.komga.client.common.Sort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListCreateRequest
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListQuery
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.api.RoutingListsApi")

/**
 * A server that takes longer is left out of a list of every server's, rather than making the others wait. Only servers
 * that answer are asked (the ones down are left out before), so this only waits for a slow one: 8 s left a big library
 * out at a 1.5 s round trip (6 Dec), so as long as a connection waits for an answer (a stalled one still ends).
 */
private val EACH_SERVER_ANSWERS_WITHIN = 30.seconds
private const val DEFAULT_PAGE = 20

/** One server in a list of every server's. */
internal class ListServer(val url: String, val api: KomgaApi, val libraryIds: List<KomgaLibraryId>?)

/**
 * Every server's [load]ed one after the other, the server shown first, cut into [pageRequest]'s page. With one server
 * the request goes there as it is. A server that fails is left out while another answers.
 */
private suspend fun <T> listOfAll(
    servers: List<ListServer>,
    pageRequest: KomgaPageRequest?,
    load: suspend (ListServer, KomgaPageRequest?) -> Page<T>,
): Page<T> {
    if (servers.size == 1) return load(servers.single(), pageRequest)
    val everything = KomgaPageRequest(unpaged = true, sort = pageRequest?.sort ?: KomgaSort.Unsorted)
    val answers = coroutineScope {
        servers.map { server ->
            async {
                try {
                    Result.success(withTimeout(EACH_SERVER_ANSWERS_WITHIN) { load(server, everything) }.content)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.info { "${server.url} left out of a list: ${e::class.simpleName}" }
                    Result.failure(e)
                }
            }
        }.awaitAll()
    }
    if (answers.isNotEmpty() && answers.all { it.isFailure }) throw checkNotNull(answers.first().exceptionOrNull())
    return pageOf(answers.flatMap { it.getOrDefault(emptyList()) }, pageRequest)
}

private fun <T> pageOf(all: List<T>, request: KomgaPageRequest?): Page<T> {
    val unpaged = request?.unpaged == true
    val size = if (unpaged) all.size else request?.size ?: DEFAULT_PAGE
    val index = if (unpaged) 0 else request?.pageIndex ?: 0
    val content = if (unpaged) all else all.drop(index * size).take(size)
    val pages = if (size == 0) 0 else (all.size + size - 1) / size
    return Page(
        content = content,
        pageable = Pageable(
            sort = Sort(sorted = false, unsorted = true, empty = true),
            pageNumber = index,
            pageSize = size,
            offset = index * size,
            paged = !unpaged,
            unpaged = unpaged,
        ),
        totalElements = all.size,
        totalPages = pages,
        last = index >= pages - 1,
        number = index,
        sort = Sort(sorted = false, unsorted = true, empty = true),
        first = index == 0,
        numberOfElements = content.size,
        size = size,
        empty = content.isEmpty(),
    )
}

/** The ids a change names; none when it leaves them as they are. */
private fun <T> idsIn(change: PatchValue<List<T>>): List<T> = (change as? PatchValue.Some)?.value.orEmpty()

private fun isNotFound(e: Exception) =
    e is ClientRequestException && e.response.status == HttpStatusCode.NotFound

/** Collections of every server, each one's changes on its own (several servers, step 7). */
internal class RoutingCollectionsApi(
    private val current: KomgaApi,
    private val router: Router,
) : KomgaCollectionsApi by current.collectionsApi {
    private suspend fun of(id: KomgaCollectionId): KomgaCollectionsApi =
        (router.serverOfCollection(id) ?: current).collectionsApi

    override suspend fun getAll(
        search: String?,
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomgaCollection> = listOfAll(router.listServers(current, libraryIds), pageRequest) { server, page ->
        server.api.collectionsApi.getAll(search, server.libraryIds, page)
            .also { router.owners?.sawCollections(it.content.map { one -> one.id }, server.url) }
    }

    override suspend fun getAllFor(
        seriesId: KomgaSeriesId,
        search: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomgaCollection> = (router.otherOf(seriesId) ?: current).collectionsApi.getAll(search, null, pageRequest)

    override suspend fun getOne(id: KomgaCollectionId): KomgaCollection {
        val known = router.owners?.collections?.value?.containsKey(id) ?: true
        if (known) return of(id).getOne(id)
        return router.findOn(current) { server -> server.api.collectionsApi.getOne(id) }
            .also { (server, _) -> router.owners?.sawCollections(listOf(id), server.url) }.second
    }

    override suspend fun addOne(request: KomgaCollectionCreateRequest): KomgaCollection {
        val (url, api) = router.oneServerOfSeries(request.seriesIds, current)
        return api.collectionsApi.addOne(request).also { router.owners?.sawCollections(listOf(it.id), url) }
    }

    override suspend fun updateOne(id: KomgaCollectionId, request: KomgaCollectionUpdateRequest) {
        val server = router.serverOfCollection(id) ?: current
        router.refuseOthersSeries(idsIn(request.seriesIds), server, current)
        server.collectionsApi.updateOne(id, request)
    }

    override suspend fun deleteOne(id: KomgaCollectionId) = of(id).deleteOne(id)
    override suspend fun getSeriesForCollection(
        id: KomgaCollectionId,
        query: KomgaCollectionQuery?,
        pageRequest: KomgaPageRequest?,
    ) = of(id).getSeriesForCollection(id, query, pageRequest)

    override suspend fun getDefaultThumbnail(collectionId: KomgaCollectionId) =
        of(collectionId).getDefaultThumbnail(collectionId)

    override suspend fun getThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId) =
        of(collectionId).getThumbnail(collectionId, thumbnailId)

    override suspend fun getThumbnails(collectionId: KomgaCollectionId) = of(collectionId).getThumbnails(collectionId)
    override suspend fun uploadThumbnail(
        collectionId: KomgaCollectionId,
        file: ByteArray,
        filename: String,
        selected: Boolean,
    ) = of(collectionId).uploadThumbnail(collectionId, file, filename, selected)

    override suspend fun selectThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId) =
        of(collectionId).selectThumbnail(collectionId, thumbnailId)

    override suspend fun deleteThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId) =
        of(collectionId).deleteThumbnail(collectionId, thumbnailId)
}

/** Read lists of every server, as [RoutingCollectionsApi]. */
internal class RoutingReadListApi(
    private val current: KomgaApi,
    private val router: Router,
) : KomgaReadListApi by current.readListApi {
    private suspend fun of(id: KomgaReadListId): KomgaReadListApi =
        (router.serverOfReadList(id) ?: current).readListApi

    override suspend fun getAll(
        search: String?,
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomgaReadList> = listOfAll(router.listServers(current, libraryIds), pageRequest) { server, page ->
        server.api.readListApi.getAll(search, server.libraryIds, page)
            .also { router.owners?.sawReadLists(it.content.map { one -> one.id }, server.url) }
    }

    override suspend fun getAllFor(
        bookId: KomgaBookId,
        search: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomgaReadList> = (router.otherOf(bookId) ?: current).readListApi.getAll(search, null, pageRequest)

    override suspend fun getOne(id: KomgaReadListId): KomgaReadList {
        val known = router.owners?.readLists?.value?.containsKey(id) ?: true
        if (known) return of(id).getOne(id)
        return router.findOn(current) { server -> server.api.readListApi.getOne(id) }
            .also { (server, _) -> router.owners?.sawReadLists(listOf(id), server.url) }.second
    }

    override suspend fun addOne(request: KomgaReadListCreateRequest): KomgaReadList {
        val (url, api) = router.oneServerOfBooks(request.bookIds, current)
        return api.readListApi.addOne(request).also { router.owners?.sawReadLists(listOf(it.id), url) }
    }

    override suspend fun updateOne(id: KomgaReadListId, request: KomgaReadListUpdateRequest) {
        val server = router.serverOfReadList(id) ?: current
        router.refuseOthersBooks(idsIn(request.bookIds), server, current)
        server.readListApi.updateOne(id, request)
    }

    override suspend fun deleteOne(id: KomgaReadListId) = of(id).deleteOne(id)
    override suspend fun getBooksForReadList(
        id: KomgaReadListId,
        query: KomgaReadListQuery?,
        pageRequest: KomgaPageRequest?,
    ) = of(id).getBooksForReadList(id, query, pageRequest)

    override suspend fun getDefaultThumbnail(readListId: KomgaReadListId) =
        of(readListId).getDefaultThumbnail(readListId)

    override suspend fun getThumbnail(readListId: KomgaReadListId, thumbnailId: KomgaThumbnailId) =
        of(readListId).getThumbnail(readListId, thumbnailId)

    override suspend fun getThumbnails(readListId: KomgaReadListId) = of(readListId).getThumbnails(readListId)
    override suspend fun uploadThumbnail(
        readListId: KomgaReadListId,
        file: ByteArray,
        filename: String,
        selected: Boolean,
    ) = of(readListId).uploadThumbnail(readListId, file, filename, selected)

    override suspend fun selectThumbnail(readListId: KomgaReadListId, thumbnailId: KomgaThumbnailId) =
        of(readListId).selectThumbnail(readListId, thumbnailId)

    override suspend fun deleteThumbnail(readListId: KomgaReadListId, thumbnailId: KomgaThumbnailId) =
        of(readListId).deleteThumbnail(readListId, thumbnailId)

    override suspend fun getBookSiblingNext(readListId: KomgaReadListId, bookId: KomgaBookId) =
        of(readListId).getBookSiblingNext(readListId, bookId)

    override suspend fun getBookSiblingPrevious(readListId: KomgaReadListId, bookId: KomgaBookId) =
        of(readListId).getBookSiblingPrevious(readListId, bookId)
}

/** The first server [look] finds it on: the one shown, then the others; what the first one said when none does. */
internal suspend fun <T> Router.findOn(
    current: KomgaApi,
    look: suspend (ListServer) -> T,
): Pair<ListServer, T> {
    var first: Exception? = null
    for (server in listServers(current, null)) {
        try {
            return server to look(server)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (first == null || !isNotFound(e) && isNotFound(first)) first = e
        }
    }
    throw checkNotNull(first) { "no server to look on" }
}
