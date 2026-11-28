// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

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
import snd.komga.client.collection.KomgaCollectionId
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
}

/**
 * Sends everything about local libraries to [local] (the offline data read as this device's user), and everything
 * else to [current] (the server, or the downloads while offline), so local libraries work the same signed in,
 * offline, or with no server at all. The library list holds both. A list that names only local libraries (or their
 * series) is read locally. One that mixes both, or names none ("All libraries"), is read from [device] (the Komga copy
 * and local libraries together, online only) when there are local libraries and the copy is kept; otherwise, and
 * for anything naming Komga libraries, series, collections or read lists only, it goes to [current]. What belongs to
 * one of [others] goes to that server, and so does a list that names only its libraries or series.
 */
class LocalRoutingApi(
    private val current: KomgaApi,
    private val local: KomgaApi,
    private val lookup: LocalLibraryLookup,
    private val device: KomgaApi? = null,
    private val others: OtherServers? = null,
) : KomgaApi by current {
    private val router = Router(lookup, device != null, others)
    override val bookApi: KomgaBookApi = RoutingBookApi(current.bookApi, local.bookApi, device?.bookApi, router)
    override val seriesApi: KomgaSeriesApi =
        RoutingSeriesApi(current.seriesApi, local.seriesApi, device?.seriesApi, router)
    override val libraryApi: KomgaLibraryApi = RoutingLibraryApi(current.libraryApi, local.libraryApi, router)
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

    suspend fun othersLibraries(): List<KomgaLibrary> = others?.libraries().orEmpty()
    suspend fun otherOf(id: KomgaLibraryId): KomgaApi? = others?.ofLibrary(id)
    suspend fun otherOf(id: KomgaSeriesId): KomgaApi? = others?.ofSeries(id)
    suspend fun otherOf(id: KomgaBookId): KomgaApi? = others?.ofBook(id)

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

    private suspend fun source(named: Named): Source {
        if (named.komgaOnly) return Source.Current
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
            hasDevice && (libraries.isEmpty() || libraries.any { isElsewhere(it) }) && lookup.allLibrariesFromDevice() ->
                Source.Device

            else -> Source.Current
        }
    }

    /** The other server everything named belongs to, if it's one; mixed lists are not for a single server. */
    private suspend fun otherServer(named: Named): KomgaApi? {
        val others = others ?: return null
        val apis = named.libraries.map { others.ofLibrary(it) } + named.series.map { others.ofSeries(it) }
        val first = apis.firstOrNull()
        return first?.takeIf { api -> apis.all { it === api } }
    }

    /** What a condition names: libraries, series, and whether it needs something only Komga has. */
    private class Named {
        val libraries = mutableSetOf<KomgaLibraryId>()
        val series = mutableSetOf<KomgaSeriesId>()
        var komgaOnly = false
    }

    private fun collect(condition: Any, named: Named) {
        children(condition)?.let { conditions -> return conditions.forEach { collect(it, named) } }
        when (condition) {
            is KomgaSearchCondition.LibraryId -> valueOf(condition.operator)?.let { named.libraries += it }
            is KomgaSearchCondition.SeriesId -> valueOf(condition.operator)?.let { named.series += it }
            // collections and read lists live on Komga only
            is KomgaSearchCondition.CollectionId, is KomgaSearchCondition.ReadListId -> named.komgaOnly = true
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
) : KomgaBookApi by current {
    private suspend fun of(bookId: KomgaBookId): KomgaBookApi =
        if (router.book(bookId)) local else router.otherOf(bookId)?.bookApi ?: current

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
        // collections and read lists of other servers come with step 7: a tap would look for them on the one shown
        if (router.book(bookId) || router.otherOf(bookId) != null) emptyList()
        else current.getAllReadListsByBook(bookId)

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
) : KomgaSeriesApi by current {
    private suspend fun of(seriesId: KomgaSeriesId): KomgaSeriesApi =
        if (router.series(seriesId)) local else router.otherOf(seriesId)?.seriesApi ?: current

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
        if (router.series(seriesId) || router.otherOf(seriesId) != null) emptyList()
        else current.getAllCollectionsBySeries(seriesId)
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
        // a server that can't be reached doesn't hide this device's libraries
        val shown = runCatching { current.getLibraries() }
            .getOrElse { if (locals.isEmpty()) throw it else emptyList() }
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
    private suspend fun of(libraryIds: List<KomgaLibraryId>) = when (val source = router.sourceOf(libraryIds)) {
        Source.Local -> local
        Source.Device -> device ?: current
        Source.Current -> current
        is Source.Other -> source.api.referentialApi
    }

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
