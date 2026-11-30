// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// Generated from the komga-api interfaces; regenerate when they change.
package snd.komelia.api

import kotlin.jvm.JvmName
import snd.komga.client.search.allOfSeries
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.KomgaSearchCondition
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.komga.api.KomgaActuatorApi
import snd.komelia.komga.api.KomgaAnnouncementsApi
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaFileSystemApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.KomgaSettingsApi
import snd.komelia.komga.api.KomgaTaskApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.announcements.KomgaJsonFeed
import snd.komga.client.announcements.KomgaJsonFeed.KomgaAnnouncementId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaBookThumbnail
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import snd.komga.client.book.WPPublication
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionCreateRequest
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionQuery
import snd.komga.client.collection.KomgaCollectionThumbnail
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.Page
import snd.komga.client.filesystem.DirectoryListing
import snd.komga.client.filesystem.DirectoryRequest
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryCreateRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.KomgaLibraryUpdateRequest
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListCreateRequest
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListQuery
import snd.komga.client.readlist.KomgaReadListThumbnail
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.SeriesConditionBuilder
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.series.KomgaSeriesThumbnail
import snd.komga.client.settings.KomgaSettings
import snd.komga.client.settings.KomgaSettingsUpdateRequest
import snd.komga.client.sse.KomgaSSESession
import snd.komga.client.user.KomgaAuthenticationActivity
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserCreateRequest
import snd.komga.client.user.KomgaUserId
import snd.komga.client.user.KomgaUserUpdateRequest

/**
 * A [KomgaApi] that forwards every call to whichever api [current] holds right now (the server, or the
 * downloaded data while offline or while the server is down). Screens keep their api references for their
 * whole life, so this lets a cached screen follow a data source switch: it only needs to reload.
 */
class SwitchingKomgaApi(
    private val current: StateFlow<KomgaApi>,
    /** Leave out books and series Komga marks deleted (files gone, kept until the trash is emptied). */
    private val hideDeleted: () -> Boolean = { false },
) : KomgaApi {
    override val actuatorApi: KomgaActuatorApi = SwitchingKomgaActuatorApi { current.value.actuatorApi }
    override val announcementsApi: KomgaAnnouncementsApi = SwitchingKomgaAnnouncementsApi {
        current.value.announcementsApi
    }
    override val bookApi: KomgaBookApi = SwitchingKomgaBookApi(hideDeleted) { current.value.bookApi }
    override val collectionsApi: KomgaCollectionsApi =
        SwitchingKomgaCollectionsApi(hideDeleted, { current.value.bookApi }) { current.value.collectionsApi }
    override val fileSystemApi: KomgaFileSystemApi = SwitchingKomgaFileSystemApi { current.value.fileSystemApi }
    override val libraryApi: KomgaLibraryApi = SwitchingKomgaLibraryApi { current.value.libraryApi }
    override val readListApi: KomgaReadListApi = SwitchingKomgaReadListApi(hideDeleted) { current.value.readListApi }
    override val referentialApi: KomgaReferentialApi = SwitchingKomgaReferentialApi { current.value.referentialApi }
    override val seriesApi: KomgaSeriesApi = SwitchingKomgaSeriesApi(hideDeleted, { current.value.bookApi }) {
        current.value.seriesApi
    }
    override val settingsApi: KomgaSettingsApi = SwitchingKomgaSettingsApi { current.value.settingsApi }
    override val tasksApi: KomgaTaskApi = SwitchingKomgaTaskApi { current.value.tasksApi }
    override val userApi: KomgaUserApi = SwitchingKomgaUserApi { current.value.userApi }

    override suspend fun createSSESession(): KomgaSSESession = current.value.createSSESession()
}

private class SwitchingKomgaActuatorApi(private val current: () -> KomgaActuatorApi) : KomgaActuatorApi {
    override suspend fun shutdown() =
        current().shutdown()
}

private class SwitchingKomgaAnnouncementsApi(private val current: () -> KomgaAnnouncementsApi) : KomgaAnnouncementsApi {
    override suspend fun getAnnouncements(): KomgaJsonFeed =
        current().getAnnouncements()

    override suspend fun markAnnouncementsRead(announcements: List<KomgaAnnouncementId>) =
        current().markAnnouncementsRead(announcements)
}

private val notDeletedBook = allOfBooks { isNotDeleted() }.toBookCondition()
private val notDeletedSeries = allOfSeries { isNotDeleted() }.toSeriesCondition()

private fun withoutDeleted(condition: KomgaSearchCondition.BookCondition?): KomgaSearchCondition.BookCondition =
    if (condition == null) notDeletedBook else KomgaSearchCondition.AllOfBook(listOf(condition, notDeletedBook))

private fun withoutDeleted(condition: KomgaSearchCondition.SeriesCondition?): KomgaSearchCondition.SeriesCondition =
    if (condition == null) notDeletedSeries else KomgaSearchCondition.AllOfSeries(listOf(condition, notDeletedSeries))

@JvmName("withoutDeletedBooks")
private fun Page<KomeliaBook>.withoutDeleted(hide: Boolean) =
    if (hide) copy(content = content.filterNot { it.deleted }) else this

@JvmName("withoutDeletedSeries")
private fun Page<KomeliaSeries>.withoutDeleted(hide: Boolean) =
    if (hide) copy(content = content.filterNot { it.deleted }) else this

private class SwitchingKomgaBookApi(
    private val hideDeleted: () -> Boolean,
    private val current: () -> KomgaBookApi,
) : KomgaBookApi {
    // fork: straight through; the default would ask this api's own book list, which leaves deleted books out
    override suspend fun getDeletedBooks(seriesIds: List<KomgaSeriesId>): List<KomeliaBook> =
        current().getDeletedBooks(seriesIds)

    override suspend fun getOne(bookId: KomgaBookId): KomeliaBook =
        current().getOne(bookId)

    override suspend fun getBookList(
        conditionBuilder: BookConditionBuilder,
        fullTextSearch: String?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> =
        if (hideDeleted()) current().getBookList(
            KomgaBookSearch(withoutDeleted(conditionBuilder.toBookCondition()), fullTextSearch),
            pageRequest
        )
        else current().getBookList(conditionBuilder, fullTextSearch, pageRequest)

    override suspend fun getBookList(search: KomgaBookSearch, pageRequest: KomgaPageRequest?): Page<KomeliaBook> =
        if (hideDeleted()) current().getBookList(
            KomgaBookSearch(withoutDeleted(search.condition), search.fullTextSearch),
            pageRequest
        )
        else current().getBookList(search, pageRequest)

    override suspend fun getLatestBooks(pageRequest: KomgaPageRequest?): Page<KomeliaBook> =
        current().getLatestBooks(pageRequest).withoutDeleted(hideDeleted())

    override suspend fun getBooksOnDeck(
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> =
        current().getBooksOnDeck(libraryIds, pageRequest).withoutDeleted(hideDeleted())

    override suspend fun getDuplicateBooks(pageRequest: KomgaPageRequest?): Page<KomeliaBook> =
        current().getDuplicateBooks(pageRequest)

    override suspend fun getBookSiblingPrevious(bookId: KomgaBookId): KomeliaBook? =
        current().getBookSiblingPrevious(bookId)

    override suspend fun getBookSiblingNext(bookId: KomgaBookId): KomeliaBook? =
        current().getBookSiblingNext(bookId)

    override suspend fun updateMetadata(bookId: KomgaBookId, request: KomgaBookMetadataUpdateRequest) =
        current().updateMetadata(bookId, request)

    override suspend fun getBookPages(bookId: KomgaBookId): List<KomgaBookPage> =
        current().getBookPages(bookId)

    override suspend fun analyze(bookId: KomgaBookId) =
        current().analyze(bookId)

    override suspend fun refreshMetadata(bookId: KomgaBookId) =
        current().refreshMetadata(bookId)

    override suspend fun markReadProgress(bookId: KomgaBookId, request: KomgaBookReadProgressUpdateRequest) =
        current().markReadProgress(bookId, request)

    override suspend fun deleteReadProgress(bookId: KomgaBookId) =
        current().deleteReadProgress(bookId)

    override suspend fun deleteBook(bookId: KomgaBookId) =
        current().deleteBook(bookId)

    override suspend fun regenerateThumbnails(forBiggerResultOnly: Boolean) =
        current().regenerateThumbnails(forBiggerResultOnly)

    override suspend fun getDefaultThumbnail(bookId: KomgaBookId): ByteArray? =
        current().getDefaultThumbnail(bookId)

    override suspend fun getThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId): ByteArray =
        current().getThumbnail(bookId, thumbnailId)

    override suspend fun getThumbnails(bookId: KomgaBookId): List<KomgaBookThumbnail> =
        current().getThumbnails(bookId)

    override suspend fun uploadThumbnail(
        bookId: KomgaBookId,
        file: ByteArray,
        filename: String,
        selected: Boolean
    ): KomgaBookThumbnail =
        current().uploadThumbnail(bookId, file, filename, selected)

    override suspend fun selectBookThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId) =
        current().selectBookThumbnail(bookId, thumbnailId)

    override suspend fun deleteBookThumbnail(bookId: KomgaBookId, thumbnailId: KomgaThumbnailId) =
        current().deleteBookThumbnail(bookId, thumbnailId)

    override suspend fun getAllReadListsByBook(bookId: KomgaBookId): List<KomgaReadList> =
        current().getAllReadListsByBook(bookId)

    override suspend fun getPage(bookId: KomgaBookId, page: Int): ByteArray =
        current().getPage(bookId, page)

    override suspend fun getPageThumbnail(bookId: KomgaBookId, page: Int): ByteArray =
        current().getPageThumbnail(bookId, page)

    override suspend fun getReadiumProgression(bookId: KomgaBookId): R2Progression? =
        current().getReadiumProgression(bookId)

    override suspend fun updateReadiumProgression(bookId: KomgaBookId, progression: R2Progression) =
        current().updateReadiumProgression(bookId, progression)

    override suspend fun getReadiumPositions(bookId: KomgaBookId): R2Positions =
        current().getReadiumPositions(bookId)

    override suspend fun getWebPubManifest(bookId: KomgaBookId): WPPublication =
        current().getWebPubManifest(bookId)

    override suspend fun getBookEpubResource(bookId: KomgaBookId, resourceName: String): ByteArray =
        current().getBookEpubResource(bookId, resourceName)

    override suspend fun isContentLocal(bookId: KomgaBookId): Boolean =
        current().isContentLocal(bookId)

    // Browse > Books goes through here: the same "show unavailable books" rule as the other lists
    override suspend fun getDownloadedBookList(
        search: KomgaBookSearch,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> =
        if (hideDeleted()) {
            val visible = KomgaBookSearch(withoutDeleted(search.condition), search.fullTextSearch)
            current().getDownloadedBookList(visible, pageRequest)
        } else current().getDownloadedBookList(search, pageRequest)
}

private class SwitchingKomgaCollectionsApi(
    private val hideDeleted: () -> Boolean,
    private val bookApi: () -> KomgaBookApi,
    private val current: () -> KomgaCollectionsApi,
) : KomgaCollectionsApi {
    override suspend fun getAll(
        search: String?,
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?
    ): Page<KomgaCollection> =
        current().getAll(search, libraryIds, pageRequest)

    override suspend fun getAllFor(
        seriesId: KomgaSeriesId,
        search: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomgaCollection> = current().getAllFor(seriesId, search, pageRequest)

    override suspend fun getOne(id: KomgaCollectionId): KomgaCollection =
        current().getOne(id)

    override suspend fun addOne(request: KomgaCollectionCreateRequest): KomgaCollection =
        current().addOne(request)

    override suspend fun updateOne(id: KomgaCollectionId, request: KomgaCollectionUpdateRequest) =
        current().updateOne(id, request)

    override suspend fun deleteOne(id: KomgaCollectionId) =
        current().deleteOne(id)

    override suspend fun getSeriesForCollection(
        id: KomgaCollectionId,
        query: KomgaCollectionQuery?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaSeries> =
        if (hideDeleted()) {
            val page = current().getSeriesForCollection(
                id,
                (query ?: KomgaCollectionQuery()).copy(deleted = false),
                pageRequest
            )
            // fork: counts without the hidden unavailable books, like the other series lists
            page.copy(content = withoutDeletedBookCounts(page.content, bookApi()))
        } else current().getSeriesForCollection(id, query, pageRequest)

    override suspend fun getDefaultThumbnail(collectionId: KomgaCollectionId): ByteArray? =
        current().getDefaultThumbnail(collectionId)

    override suspend fun getThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId): ByteArray =
        current().getThumbnail(collectionId, thumbnailId)

    override suspend fun getThumbnails(collectionId: KomgaCollectionId): List<KomgaCollectionThumbnail> =
        current().getThumbnails(collectionId)

    override suspend fun uploadThumbnail(
        collectionId: KomgaCollectionId,
        file: ByteArray,
        filename: String,
        selected: Boolean
    ): KomgaCollectionThumbnail =
        current().uploadThumbnail(collectionId, file, filename, selected)

    override suspend fun selectThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId) =
        current().selectThumbnail(collectionId, thumbnailId)

    override suspend fun deleteThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId) =
        current().deleteThumbnail(collectionId, thumbnailId)
}

private class SwitchingKomgaFileSystemApi(private val current: () -> KomgaFileSystemApi) : KomgaFileSystemApi {
    override suspend fun getDirectoryListing(request: DirectoryRequest): DirectoryListing =
        current().getDirectoryListing(request)
}

private class SwitchingKomgaLibraryApi(private val current: () -> KomgaLibraryApi) : KomgaLibraryApi {
    override suspend fun getLibraries(): List<KomgaLibrary> =
        current().getLibraries()

    override suspend fun getLibrary(libraryId: KomgaLibraryId): KomgaLibrary =
        current().getLibrary(libraryId)

    override suspend fun addOne(request: KomgaLibraryCreateRequest): KomgaLibrary =
        current().addOne(request)

    override suspend fun patchOne(libraryId: KomgaLibraryId, request: KomgaLibraryUpdateRequest) =
        current().patchOne(libraryId, request)

    override suspend fun deleteOne(libraryId: KomgaLibraryId) =
        current().deleteOne(libraryId)

    override suspend fun scan(libraryId: KomgaLibraryId, deep: Boolean) =
        current().scan(libraryId, deep)

    override suspend fun analyze(libraryId: KomgaLibraryId) =
        current().analyze(libraryId)

    override suspend fun refreshMetadata(libraryId: KomgaLibraryId) =
        current().refreshMetadata(libraryId)

    override suspend fun emptyTrash(libraryId: KomgaLibraryId) =
        current().emptyTrash(libraryId)
}

private class SwitchingKomgaReadListApi(
    private val hideDeleted: () -> Boolean,
    private val current: () -> KomgaReadListApi,
) : KomgaReadListApi {
    override suspend fun getAll(
        search: String?,
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?
    ): Page<KomgaReadList> =
        current().getAll(search, libraryIds, pageRequest)

    override suspend fun getAllFor(
        bookId: KomgaBookId,
        search: String?,
        pageRequest: KomgaPageRequest?,
    ): Page<KomgaReadList> = current().getAllFor(bookId, search, pageRequest)

    override suspend fun getOne(id: KomgaReadListId): KomgaReadList =
        current().getOne(id)

    override suspend fun addOne(request: KomgaReadListCreateRequest): KomgaReadList =
        current().addOne(request)

    override suspend fun updateOne(id: KomgaReadListId, request: KomgaReadListUpdateRequest) =
        current().updateOne(id, request)

    override suspend fun deleteOne(id: KomgaReadListId) =
        current().deleteOne(id)

    override suspend fun getBooksForReadList(
        id: KomgaReadListId,
        query: KomgaReadListQuery?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaBook> =
        current().getBooksForReadList(
            id,
            if (hideDeleted()) (query ?: KomgaReadListQuery()).copy(deleted = false) else query,
            pageRequest
        )

    override suspend fun getDefaultThumbnail(readListId: KomgaReadListId): ByteArray? =
        current().getDefaultThumbnail(readListId)

    override suspend fun getThumbnail(readListId: KomgaReadListId, thumbnailId: KomgaThumbnailId): ByteArray =
        current().getThumbnail(readListId, thumbnailId)

    override suspend fun getThumbnails(readListId: KomgaReadListId): List<KomgaReadListThumbnail> =
        current().getThumbnails(readListId)

    override suspend fun uploadThumbnail(
        readListId: KomgaReadListId,
        file: ByteArray,
        filename: String,
        selected: Boolean
    ): KomgaReadListThumbnail =
        current().uploadThumbnail(readListId, file, filename, selected)

    override suspend fun selectThumbnail(readListId: KomgaReadListId, thumbnailId: KomgaThumbnailId) =
        current().selectThumbnail(readListId, thumbnailId)

    override suspend fun deleteThumbnail(readListId: KomgaReadListId, thumbnailId: KomgaThumbnailId) =
        current().deleteThumbnail(readListId, thumbnailId)

    override suspend fun getBookSiblingNext(readListId: KomgaReadListId, bookId: KomgaBookId): KomeliaBook? =
        current().getBookSiblingNext(readListId, bookId)

    override suspend fun getBookSiblingPrevious(readListId: KomgaReadListId, bookId: KomgaBookId): KomeliaBook? =
        current().getBookSiblingPrevious(readListId, bookId)
}

private class SwitchingKomgaReferentialApi(private val current: () -> KomgaReferentialApi) : KomgaReferentialApi {
    override suspend fun getAuthors(
        search: String?,
        role: String?,
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        pageRequest: KomgaPageRequest?
    ): Page<KomgaAuthor> =
        current().getAuthors(search, role, libraryIds, collectionId, seriesId, readListId, pageRequest)

    override suspend fun getAuthorsNames(search: String?): List<String> =
        current().getAuthorsNames(search)

    override suspend fun getAuthorsRoles(): List<String> =
        current().getAuthorsRoles()

    override suspend fun getGenres(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?): List<String> =
        current().getGenres(libraryIds, collectionId)

    override suspend fun getSharingLabels(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> =
        current().getSharingLabels(libraryIds, collectionId)

    override suspend fun getTags(libraryIds: List<KomgaLibraryId>, collectionId: KomgaCollectionId?): List<String> =
        current().getTags(libraryIds, collectionId)

    override suspend fun getBookTags(
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        libraryIds: List<KomgaLibraryId>
    ) =
        current().getBookTags(seriesId, readListId, libraryIds)

    override suspend fun getSeriesTags(libraryId: KomgaLibraryId?, collectionId: KomgaCollectionId?): List<String> =
        current().getSeriesTags(libraryId, collectionId)

    override suspend fun getLanguages(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> =
        current().getLanguages(libraryIds, collectionId)

    override suspend fun getPublishers(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> =
        current().getPublishers(libraryIds, collectionId)

    override suspend fun getAgeRatings(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> =
        current().getAgeRatings(libraryIds, collectionId)

    override suspend fun getSeriesReleaseDates(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> =
        current().getSeriesReleaseDates(libraryIds, collectionId)
}

/**
 * [series] with their book counts minus the books Komga marks deleted ("Unavailable"), which the book lists leave
 * out while they are hidden: a series with one unavailable book said "5 books" and "4 of 5 downloaded" over a list
 * of 4. One search for the deleted books of all [series] at once; each one's read status takes it off the matching
 * read / in progress / unread count.
 */
internal suspend fun withoutDeletedBookCounts(series: List<KomeliaSeries>, bookApi: KomgaBookApi): List<KomeliaSeries> {
    if (series.isEmpty()) return series
    val deletedBooks = bookApi.getDeletedBooks(series.map { it.id })
    if (deletedBooks.isEmpty()) return series
    val bySeries = deletedBooks.groupBy { it.seriesId }
    return series.map { one ->
        val gone = bySeries[one.id] ?: return@map one
        val before = SeriesBookCounts(
            total = one.booksCount,
            read = one.booksReadCount,
            inProgress = one.booksInProgressCount,
            unread = one.booksUnreadCount,
        )
        val counts = before.without(gone.map { it.readProgress?.completed })
        one.copy(
            booksCount = counts.total,
            booksReadCount = counts.read,
            booksInProgressCount = counts.inProgress,
            booksUnreadCount = counts.unread,
        )
    }
}

internal data class SeriesBookCounts(val total: Int, val read: Int, val inProgress: Int, val unread: Int) {
    /** Without the books in [gone], each given as its read progress' completed flag (null: never opened). */
    fun without(gone: List<Boolean?>): SeriesBookCounts {
        val goneRead = gone.count { it == true }
        val goneInProgress = gone.count { it == false }
        val goneUnread = gone.count { it == null }
        return SeriesBookCounts(
            total = (total - gone.size).coerceAtLeast(0),
            read = (read - goneRead).coerceAtLeast(0),
            inProgress = (inProgress - goneInProgress).coerceAtLeast(0),
            unread = (unread - goneUnread).coerceAtLeast(0),
        )
    }
}

private class SwitchingKomgaSeriesApi(
    private val hideDeleted: () -> Boolean,
    private val bookApi: () -> KomgaBookApi,
    private val current: () -> KomgaSeriesApi,
) : KomgaSeriesApi {
    private suspend fun KomeliaSeries.counted(): KomeliaSeries =
        if (hideDeleted()) withoutDeletedBookCounts(listOf(this), bookApi()).single() else this

    private suspend fun Page<KomeliaSeries>.counted(): Page<KomeliaSeries> =
        if (hideDeleted()) copy(content = withoutDeletedBookCounts(content, bookApi())) else this

    override suspend fun getOneSeries(seriesId: KomgaSeriesId): KomeliaSeries =
        current().getOneSeries(seriesId).counted()

    override suspend fun getSeriesList(
        conditionBuilder: SeriesConditionBuilder,
        fulltextSearch: String?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaSeries> =
        if (hideDeleted()) current().getSeriesList(
            KomgaSeriesSearch(withoutDeleted(conditionBuilder.toSeriesCondition()), fulltextSearch),
            pageRequest
        ).counted()
        else current().getSeriesList(conditionBuilder, fulltextSearch, pageRequest)

    override suspend fun getSeriesList(search: KomgaSeriesSearch, pageRequest: KomgaPageRequest?): Page<KomeliaSeries> =
        if (hideDeleted()) current().getSeriesList(
            KomgaSeriesSearch(withoutDeleted(search.condition), search.fullTextSearch),
            pageRequest
        ).counted()
        else current().getSeriesList(search, pageRequest)

    override suspend fun getFirstCharacterCounts(search: KomgaSeriesSearch): Map<String, Int>? =
        current().getFirstCharacterCounts(
            if (hideDeleted()) KomgaSeriesSearch(withoutDeleted(search.condition), search.fullTextSearch) else search
        )

    override suspend fun getNewSeries(
        libraryIds: List<KomgaLibraryId>?,
        oneshot: Boolean?,
        deleted: Boolean?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaSeries> =
        current().getNewSeries(libraryIds, oneshot, if (hideDeleted()) false else deleted, pageRequest).counted()

    override suspend fun getUpdatedSeries(
        libraryIds: List<KomgaLibraryId>?,
        oneshot: Boolean?,
        deleted: Boolean?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaSeries> =
        current().getUpdatedSeries(libraryIds, oneshot, if (hideDeleted()) false else deleted, pageRequest).counted()

    override suspend fun analyze(seriesId: KomgaSeriesId) =
        current().analyze(seriesId)

    override suspend fun refreshMetadata(seriesId: KomgaSeriesId) =
        current().refreshMetadata(seriesId)

    override suspend fun markAsRead(seriesId: KomgaSeriesId) =
        current().markAsRead(seriesId)

    override suspend fun markAsUnread(seriesId: KomgaSeriesId) =
        current().markAsUnread(seriesId)

    override suspend fun delete(seriesId: KomgaSeriesId) =
        current().delete(seriesId)

    override suspend fun update(seriesId: KomgaSeriesId, request: KomgaSeriesMetadataUpdateRequest) =
        current().update(seriesId, request)

    override suspend fun getDefaultThumbnail(seriesId: KomgaSeriesId): ByteArray? =
        current().getDefaultThumbnail(seriesId)

    override suspend fun getThumbnail(seriesId: KomgaSeriesId, thumbnailId: KomgaThumbnailId): ByteArray =
        current().getThumbnail(seriesId, thumbnailId)

    override suspend fun getThumbnails(seriesId: KomgaSeriesId): List<KomgaSeriesThumbnail> =
        current().getThumbnails(seriesId)

    override suspend fun uploadThumbnail(
        seriesId: KomgaSeriesId,
        file: ByteArray,
        filename: String,
        selected: Boolean
    ): KomgaSeriesThumbnail =
        current().uploadThumbnail(seriesId, file, filename, selected)

    override suspend fun selectThumbnail(seriesId: KomgaSeriesId, thumbnailId: KomgaThumbnailId) =
        current().selectThumbnail(seriesId, thumbnailId)

    override suspend fun deleteThumbnail(seriesId: KomgaSeriesId, thumbnailId: KomgaThumbnailId) =
        current().deleteThumbnail(seriesId, thumbnailId)

    override suspend fun getAllCollectionsBySeries(seriesId: KomgaSeriesId): List<KomgaCollection> =
        current().getAllCollectionsBySeries(seriesId)
}

private class SwitchingKomgaSettingsApi(private val current: () -> KomgaSettingsApi) : KomgaSettingsApi {
    override suspend fun getSettings(): KomgaSettings =
        current().getSettings()

    override suspend fun updateSettings(request: KomgaSettingsUpdateRequest) =
        current().updateSettings(request)
}

private class SwitchingKomgaTaskApi(private val current: () -> KomgaTaskApi) : KomgaTaskApi {
    override suspend fun emptyTaskQueue(): Int =
        current().emptyTaskQueue()
}

private class SwitchingKomgaUserApi(private val current: () -> KomgaUserApi) : KomgaUserApi {
    override suspend fun logout() =
        current().logout()

    override suspend fun getMe(): KomgaUser =
        current().getMe()

    override suspend fun getMe(username: String, password: String, rememberMe: Boolean): KomgaUser =
        current().getMe(username, password, rememberMe)

    override suspend fun updateMyPassword(newPassword: String) =
        current().updateMyPassword(newPassword)

    override suspend fun getAllUsers(): List<KomgaUser> =
        current().getAllUsers()

    override suspend fun addUser(user: KomgaUserCreateRequest): KomgaUser =
        current().addUser(user)

    override suspend fun deleteUser(userId: KomgaUserId) =
        current().deleteUser(userId)

    override suspend fun updateUser(userId: KomgaUserId, request: KomgaUserUpdateRequest) =
        current().updateUser(userId, request)

    override suspend fun updatePassword(userId: KomgaUserId, password: String) =
        current().updatePassword(userId, password)

    override suspend fun getMeAuthenticationActivity(
        pageRequest: KomgaPageRequest?,
        unpaged: Boolean
    ): Page<KomgaAuthenticationActivity> =
        current().getMeAuthenticationActivity(pageRequest, unpaged)

    override suspend fun getAuthenticationActivity(
        pageRequest: KomgaPageRequest?,
        unpaged: Boolean
    ): Page<KomgaAuthenticationActivity> =
        current().getAuthenticationActivity(pageRequest, unpaged)

    override suspend fun getLatestAuthenticationActivityForUser(userId: KomgaUserId): KomgaAuthenticationActivity? =
        current().getLatestAuthenticationActivityForUser(userId)
}
