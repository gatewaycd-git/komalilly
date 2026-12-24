// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline.dto

import snd.komelia.db.offline.conditions.containsIgnoreCase
import snd.komelia.db.offline.progressOwners
import org.jetbrains.exposed.v1.core.or
import snd.komelia.db.offline.visibleLibraryIds
import kotlinx.datetime.LocalDate
import org.jetbrains.exposed.v1.core.ColumnSet
import org.jetbrains.exposed.v1.core.IntegerColumnType
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Sum
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.case
import org.jetbrains.exposed.v1.core.countDistinct
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.intLiteral
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import snd.komelia.db.ExposedRepository
import snd.komelia.db.offline.conditions.BookSearchHelper
import snd.komelia.db.offline.conditions.RequiredJoin
import snd.komelia.db.offline.offset
import snd.komelia.db.offline.page
import snd.komelia.db.offline.tables.OfflineBookMetadataAuthorTable
import snd.komelia.db.offline.tables.OfflineBookMetadataLinkTable
import snd.komelia.db.offline.tables.OfflineBookMetadataTable
import snd.komelia.db.offline.tables.OfflineBookMetadataTagTable
import snd.komelia.db.offline.tables.OfflineBookTable
import snd.komelia.db.offline.tables.OfflineLibraryTable
import snd.komelia.db.offline.tables.OfflineMediaServerTable
import snd.komelia.db.offline.tables.OfflineMediaTable
import snd.komelia.db.offline.tables.OfflineReadProgressTable
import snd.komelia.db.offline.tables.OfflineSeriesMetadataTable
import snd.komelia.db.offline.tables.OfflineSeriesTable
import snd.komelia.db.offline.tables.OfflineUserTable
import snd.komelia.db.offline.toSortFields
import snd.komelia.db.plain
import snd.komelia.formatDecimal
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.api.repository.OfflineBookDtoRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadata
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.Media
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.ReadProgress
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId
import kotlin.time.Instant

class ExposedOfflineBookDtoRepository(
    database: Database
) : OfflineBookDtoRepository, ExposedRepository(database) {

    private val bookTable = OfflineBookTable
    private val mediaTable = OfflineMediaTable
    private val bookMetaTable = OfflineBookMetadataTable
    private val readProgressTable = OfflineReadProgressTable
    private val bookMetaAuthorsTable = OfflineBookMetadataAuthorTable
    private val bookMetaTagTable = OfflineBookMetadataTagTable
    private val bookMetaLinkTable = OfflineBookMetadataLinkTable
    private val seriesTable = OfflineSeriesTable
    private val seriesMetaTable = OfflineSeriesMetadataTable

    private val libraryTable = OfflineLibraryTable
    private val serverTable = OfflineMediaServerTable
    private val userTable = OfflineUserTable

    private val sorts = mapOf(
        // fork: titles sort without regard to capitals and accents, as on Komga
        "name" to bookTable.name.plain(),
        "series" to seriesMetaTable.titleSort.plain(),
        "created" to bookTable.createdDate,
        "createdDate" to bookTable.createdDate,
        "lastModified" to bookTable.lastModifiedDate,
        "lastModifiedDate" to bookTable.lastModifiedDate,
        "fileSize" to bookTable.fileSize,
        "size" to bookTable.fileSize,
        "fileHash" to bookTable.fileHash,
        "url" to bookTable.url,
        "media.status" to mediaTable.status,
        "media.comment" to mediaTable.comment,
        "media.mediaType" to mediaTable.mediaType,
        "media.pagesCount" to mediaTable.pageCount,
        // fork (23 Dec): what the client calls it
        "metadata.pagesCount" to mediaTable.pageCount,
        "metadata.title" to bookMetaTable.title.plain(),
        "metadata.numberSort" to bookMetaTable.numberSort,
        "metadata.releaseDate" to bookMetaTable.releaseDate,
        "readProgress.lastModified" to readProgressTable.lastModifiedDate,
        "readProgress.readDate" to readProgressTable.readDate,
//            "readList.number" to rlb.NUMBER,
    )

    /**
     * fork: a book matches a search by its own title or its series' (only the series' before, which was enough
     * offline; "All libraries" read from the device online needs books findable by title, as on Komga)
     */
    private fun matchesSearch(term: String): Op<Boolean> =
        bookMetaTable.title.containsIgnoreCase(term) or OfflineSeriesMetadataTable.title.containsIgnoreCase(term)

    // fork: the user's server and this device's local libraries (see visibleLibraryIds)
    private fun serverLibrariesCondition(userId: KomgaUserId): Query = visibleLibraryIds(userId)

    override suspend fun findAll(
        userId: KomgaUserId,
        pageRequest: KomgaPageRequest
    ): Page<KomeliaBook> {
        return findAll(userId, KomgaBookSearch(), pageRequest)
    }

    override suspend fun findAll(
        userId: KomgaUserId,
        search: KomgaBookSearch,
        pageRequest: KomgaPageRequest,
        downloadedOnly: Boolean,
    ): Page<KomeliaBook> {
        return transaction {
            val (conditions, joins) = BookSearchHelper(userId).toCondition(search.condition)
            findAll(
                // offline lists show only books that can be read here: the not-downloaded siblings stay in the
                // database (for "x of y downloaded" and syncing) but never appear as greyed covers (user, 2026-11-10).
                // fork: online, "All libraries" read from here lists every book of the Komga copy (downloadedOnly off)
                conditions = if (downloadedOnly) conditions and (bookTable.fileDownloaded eq true) else conditions,
                userId = userId,
                pageRequest = pageRequest,
                searchTerm = search.fullTextSearch,
                joins = joins
            )
        }
    }

    override suspend fun findAllDownloaded(
        userId: KomgaUserId,
        search: KomgaBookSearch,
        pageRequest: KomgaPageRequest
    ): Page<KomeliaBook> {
        return transaction {
            val (conditions, joins) = BookSearchHelper(userId).toCondition(search.condition)
            findAll(
                conditions = conditions and (bookTable.fileDownloaded eq true),
                userId = userId,
                pageRequest = pageRequest,
                searchTerm = search.fullTextSearch,
                joins = joins
            )
        }
    }

    // fork: split into countAll / the page query, with the search and library limits in one place (was one long
    // function; a join block whose every branch did nothing is gone)
    private fun findAll(
        conditions: Op<Boolean>,
        userId: KomgaUserId,
        pageRequest: KomgaPageRequest,
        searchTerm: String?,
        joins: Set<RequiredJoin>
    ): Page<KomeliaBook> {
        val count = countAll(conditions, userId, searchTerm, joins)

        val orderBy = pageRequest.sort.orders.flatMap {
            it.toSortFields(sorts)
        }
        val result = selectBase(userId, joins)
            .where { conditions }
            .limitedTo(userId, searchTerm)
            .orderBy(*orderBy.toTypedArray())
            .apply { if (pageRequest.unpaged == false) limit(pageRequest.size ?: 20).offset(pageRequest.offset()) }
            .fetchAndMap()

        return page(result, pageRequest, count, orderBy.isNotEmpty())
    }

    /** Only books matching [searchTerm] (when given) in libraries [userId] may see. */
    private fun Query.limitedTo(userId: KomgaUserId, searchTerm: String?): Query = apply {
        if (searchTerm != null) andWhere { matchesSearch(searchTerm) }
        if (userId != OfflineUser.ROOT) {
            andWhere { bookTable.libraryId.inSubQuery(serverLibrariesCondition(userId)) }
        }
    }

    /**
     * How many books match. fork: only the tables the conditions say they use ([joins]) and the search looks in: with
     * all of them, as the page needs, counting took many times longer than the page itself.
     */
    private fun countAll(
        conditions: Op<Boolean>,
        userId: KomgaUserId,
        searchTerm: String?,
        joins: Set<RequiredJoin>,
    ): Long {
        var tables: ColumnSet = bookTable
        if (RequiredJoin.Media in joins) {
            tables = tables.join(mediaTable, JoinType.LEFT, bookTable.id, mediaTable.bookId)
        }
        if (RequiredJoin.BookMetadata in joins || searchTerm != null) {
            tables = tables.join(bookMetaTable, JoinType.LEFT, bookTable.id, bookMetaTable.bookId)
        }
        if (RequiredJoin.SeriesMetadata in joins || searchTerm != null) {
            tables = tables.join(seriesMetaTable, JoinType.LEFT, bookTable.seriesId, seriesMetaTable.seriesId)
        }
        if (joins.any { it is RequiredJoin.ReadProgress }) {
            tables = tables.join(
                readProgressTable, JoinType.LEFT, bookTable.id, readProgressTable.bookId,
                additionalConstraint = { readProgressTable.userId.inList(progressOwners(userId)) },
            )
        }
        val count = bookTable.id.countDistinct()
        return tables.select(count)
            .where { conditions }
            .limitedTo(userId, searchTerm)
            // no groupBy here: grouping by book made every group count 1, so the total was always 1
            .firstOrNull()
            ?.let { it[count] } ?: 0
    }

    override suspend fun get(
        bookId: KomgaBookId,
        userId: KomgaUserId
    ): KomeliaBook {
        return findByIdOrNull(bookId, userId) ?: throw IllegalStateException("Book $bookId is not found")
    }

    override suspend fun findByIdOrNull(
        bookId: KomgaBookId,
        userId: KomgaUserId
    ): KomeliaBook? {
        return transaction {
            selectBase(userId)
                .where { bookTable.id.eq(bookId.value) }
                .fetchAndMap()
                .firstOrNull()
        }
    }

    override suspend fun findPreviousInSeriesOrNull(
        bookId: KomgaBookId,
        userId: KomgaUserId
    ): KomeliaBook? {
        return transaction {
            findSiblingSeries(bookId, userId, next = false)
        }
    }

    override suspend fun findNextInSeriesOrNull(
        bookId: KomgaBookId,
        userId: KomgaUserId
    ): KomeliaBook? {
        return transaction {
            findSiblingSeries(bookId, userId, next = true)
        }
    }


    // fork: split into onDeckSeriesIds / firstUnreadBook (was one long function; same queries)
    override suspend fun findAllOnDeck(
        userId: KomgaUserId,
        filterOnLibraryIds: Collection<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest,
        downloadedOnly: Boolean,
    ): Page<KomeliaBook> {
        val downloaded: Op<Boolean> = if (downloadedOnly) bookTable.fileDownloaded eq true else Op.TRUE
        return transaction {
            val seriesIds = onDeckSeriesIds(userId, filterOnLibraryIds, downloaded)

            val pageIndex = pageRequest.pageIndex ?: 0
            val pageSize = pageRequest.size ?: 20
            val result = seriesIds
                .drop(pageIndex * pageSize)
                .take(pageSize)
                .mapNotNull { seriesId -> firstUnreadBook(seriesId, userId, downloaded) }

            page(
                result,
                pageRequest,
                seriesIds.size.toLong(),
                true
            )
        }
    }

    /** Counts a series' books for which [condition] holds (in a query grouped by series). */
    private fun countBooksWhere(condition: Op<Boolean>): Sum<Int> = Sum(
        case().When(condition, intLiteral(1)).Else(0),
        IntegerColumnType()
    )

    /**
     * Series "on deck": some books read, some never opened, none in progress; most recently read first. Counts only
     * [downloaded] books (offline lists never show the not-downloaded siblings).
     */
    private fun onDeckSeriesIds(
        userId: KomgaUserId,
        filterOnLibraryIds: Collection<KomgaLibraryId>?,
        downloaded: Op<Boolean>,
    ): List<String> {
        val countUnread = countBooksWhere(readProgressTable.completed.isNull())
        val countRead = countBooksWhere(readProgressTable.completed.eq(true))
        val countInProgress = countBooksWhere(readProgressTable.completed.eq(false))

        return seriesTable
            .join(
                otherTable = bookTable,
                joinType = JoinType.LEFT,
                onColumn = seriesTable.id,
                otherColumn = bookTable.seriesId,
            )
            .join(
                otherTable = readProgressTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.id,
                otherColumn = readProgressTable.bookId,
                additionalConstraint = { readProgressTable.userId.inList(progressOwners(userId)) }
            )
            .join(
                otherTable = seriesMetaTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.seriesId,
                otherColumn = seriesMetaTable.seriesId,
            )
            .select(seriesTable.id)
            .where { downloaded }
            .apply {
                filterOnLibraryIds?.takeIf { it.isNotEmpty() }?.let { ids ->
                    andWhere { seriesTable.libraryId.inList(ids.map { it.value }) }
                }
                if (userId != OfflineUser.ROOT) {
                    andWhere { seriesTable.libraryId.inSubQuery(serverLibrariesCondition(userId)) }
                }
            }
            // fork: only series with something read; the others were all counted through first
            .andWhere { seriesTable.id.inSubQuery(seriesWithSomethingRead(userId)) }
            .groupBy(seriesTable.id)
            .having({
                countUnread.greaterEq(1)
                    .and { countRead.greaterEq(1) }
                    .and { countInProgress.eq(0) }
            })
            .orderBy(readProgressTable.lastModifiedDate.max(), SortOrder.DESC)
            .map { it[seriesTable.id] }
    }

    private fun seriesWithSomethingRead(userId: KomgaUserId): Query = readProgressTable
        .join(bookTable, JoinType.INNER, readProgressTable.bookId, bookTable.id)
        .select(bookTable.seriesId)
        .where { readProgressTable.userId.inList(progressOwners(userId)) and readProgressTable.completed.eq(true) }

    /** The series' first never-opened book by number. */
    private fun firstUnreadBook(seriesId: String, userId: KomgaUserId, downloaded: Op<Boolean>): KomeliaBook? =
        selectBase(userId)
            .where {
                bookTable.seriesId.eq(seriesId)
                    .and { readProgressTable.completed.isNull() }
                    .and { downloaded }
            }
            .orderBy(bookMetaTable.numberSort, SortOrder.ASC)
            .limit(1)
            .fetchAndMap()
            .firstOrNull()

    private fun selectBase(
        userId: KomgaUserId,
        joins: Set<RequiredJoin> = emptySet()
    ): Query {
        val selectFields = bookTable.columns +
                bookMetaTable.columns +
                mediaTable.columns +
                readProgressTable.columns +
                seriesMetaTable.title

        return bookTable
            .join(
                otherTable = mediaTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.id,
                otherColumn = mediaTable.bookId,
            )
            .join(
                otherTable = bookMetaTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.id,
                otherColumn = bookMetaTable.bookId,
            )
            .join(
                otherTable = readProgressTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.id,
                otherColumn = readProgressTable.bookId,
                additionalConstraint = { readProgressTable.userId.inList(progressOwners(userId)) }
            )
            .join(
                otherTable = seriesMetaTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.seriesId,
                otherColumn = seriesMetaTable.seriesId,
            )
            .apply {
                joins.forEach { join ->
                    when (join) {
                        // TODO
                        is RequiredJoin.ReadList -> Unit
                        // always joined
                        RequiredJoin.BookMetadata -> Unit
                        RequiredJoin.Media -> Unit
                        is RequiredJoin.ReadProgress -> Unit
                        // Series joins - not needed
                        RequiredJoin.BookMetadataAggregation -> Unit
                        RequiredJoin.SeriesMetadata -> Unit
                        is RequiredJoin.Collection -> Unit
                    }
                }
            }
            .select(selectFields)
    }

    private fun findSiblingSeries(
        bookId: KomgaBookId,
        userId: KomgaUserId,
        next: Boolean
    ): KomeliaBook? {
        val result = bookTable
            .join(
                otherTable = bookMetaTable,
                joinType = JoinType.LEFT,
                onColumn = bookTable.id,
                otherColumn = bookMetaTable.bookId,
            )
            .select(bookTable.seriesId, bookMetaTable.numberSort)
            .where { bookTable.id.eq(bookId.value) }
            .first()

        val seriesId = result[bookTable.seriesId]
        val numberSort = result[bookMetaTable.numberSort]

        return selectBase(userId)
            .where {
                bookTable.seriesId.eq(seriesId)
                    // fork: the previous book was looked for among those after this one too: it was the last one
                    .and {
                        if (next) bookMetaTable.numberSort.greater(numberSort)
                        else bookMetaTable.numberSort.less(numberSort)
                    }
            }
            .orderBy(bookMetaTable.numberSort, if (next) SortOrder.ASC else SortOrder.DESC)
            .limit(1)
            .fetchAndMap()
            .firstOrNull()
    }

    private fun selectAuthors(bookIds: List<String>): Map<String, List<KomgaAuthor>> {
        return bookMetaAuthorsTable.selectAll()
            .where { bookMetaAuthorsTable.bookId.inList(bookIds) }
//            .filter { it[bookMetaAuthorsTable.name] != null }
            .groupBy(
                { it[bookMetaAuthorsTable.bookId] },
                {
                    KomgaAuthor(
                        it[bookMetaAuthorsTable.name],
                        it[bookMetaAuthorsTable.role]
                    )
                }
            )
    }

    private fun selectTags(bookIds: List<String>): Map<String, List<String>> {
        return bookMetaTagTable.selectAll()
            .where { bookMetaTagTable.bookId.inList(bookIds) }
            .groupBy(
                { it[bookMetaTagTable.bookId] },
                { it[bookMetaTagTable.tag] }
            )
    }

    private fun selectLinks(bookIds: List<String>): Map<String, List<KomgaWebLink>> {
        return bookMetaLinkTable.selectAll()
            .where { bookMetaLinkTable.bookId.inList(bookIds) }
            .groupBy(
                { it[bookMetaLinkTable.bookId] },
                {
                    KomgaWebLink(
                        it[bookMetaLinkTable.label],
                        it[bookMetaLinkTable.url]
                    )
                }
            )
    }

    private fun Query.fetchAndMap(): List<KomeliaBook> {
        val rows = this.toList()
        val bookIds = rows.map { it[bookTable.id] }

        val authors = selectAuthors(bookIds)
        val tags = selectTags(bookIds)
        val links = selectLinks(bookIds)

        return rows.map { row ->
            val bookId = row[bookTable.id]
            row.toKomeliaBook(
                authors = authors[bookId].orEmpty(),
                tags = tags[bookId].orEmpty(),
                links = links[bookId].orEmpty()
            )
        }
    }

    private fun ResultRow.toKomeliaBook(
        authors: List<KomgaAuthor>,
        tags: List<String>,
        links: List<KomgaWebLink>
    ): KomeliaBook {
        return KomeliaBook(
            id = KomgaBookId(this[bookTable.id]),
            seriesId = KomgaSeriesId(this[bookTable.seriesId]),
            seriesTitle = this[seriesMetaTable.title],
            libraryId = KomgaLibraryId(this[bookTable.libraryId]),
            name = this[bookTable.name],
            url = this[bookTable.url],
            number = this[bookTable.number],
            created = Instant.fromEpochSeconds(this[bookTable.createdDate]),
            lastModified = Instant.fromEpochSeconds(this[bookTable.lastModifiedDate]),
            fileLastModified = Instant.fromEpochSeconds(this[bookTable.remoteFileModifiedDate]),
            sizeBytes = this[bookTable.fileSize],
            size = "${(this[bookTable.fileSize].toFloat() / 1024 / 1024).formatDecimal(2)}MiB",
            media = this.toKomgaMedia(),
            metadata = this.toKomgaMetadata(authors, tags, links),
            readProgress = this.toKomgaReadProgress(),
            deleted = this[bookTable.deleted],
            fileHash = this[bookTable.fileHash],
            oneshot = this[bookTable.oneshot],
            downloaded = this[bookTable.fileDownloaded],
            localFileLastModified = if (this[bookTable.fileDownloaded])
                Instant.fromEpochSeconds(this[bookTable.localFileModifiedDate])
            else null,
            remoteFileUnavailable = this[bookTable.remoteUnavailable]
        )
    }

    private fun ResultRow.toKomgaMetadata(
        authors: List<KomgaAuthor>,
        tags: List<String>,
        links: List<KomgaWebLink>
    ): KomgaBookMetadata {
        return KomgaBookMetadata(
            title = this[bookMetaTable.title],
            summary = this[bookMetaTable.summary],
            number = this[bookMetaTable.number],
            numberSort = this[bookMetaTable.numberSort],
            releaseDate = this[bookMetaTable.releaseDate]?.let { LocalDate.parse(it) },
            authors = authors,
            tags = tags,
            isbn = this[bookMetaTable.isbn],
            links = links,
            titleLock = this[bookMetaTable.titleLock],
            summaryLock = this[bookMetaTable.summaryLock],
            numberLock = this[bookMetaTable.numberLock],
            numberSortLock = this[bookMetaTable.numberSortLock],
            releaseDateLock = this[bookMetaTable.releaseDateLock],
            authorsLock = this[bookMetaTable.authorsLock],
            tagsLock = this[bookMetaTable.tagsLock],
            isbnLock = this[bookMetaTable.isbnLock],
            linksLock = this[bookMetaTable.linksLock],
            created = Instant.fromEpochSeconds(this[bookMetaTable.createdDate]),
            lastModified = Instant.fromEpochSeconds(this[bookMetaTable.lastModifiedDate]),
        )
    }

    private fun ResultRow.toKomgaMedia(): Media {
        return Media(
            status = KomgaMediaStatus.valueOf(this[mediaTable.status]),
            mediaType = this[mediaTable.mediaType],
            pagesCount = this[mediaTable.pageCount],
            comment = this[mediaTable.comment],
            epubDivinaCompatible = this[mediaTable.epubDivinaCompatible],
            epubIsKepub = this[mediaTable.epubIsKepub],
            mediaProfile = this[mediaTable.mediaProfile]?.let { MediaProfile.valueOf(it) },
        )
    }

    private fun ResultRow.toKomgaReadProgress(): ReadProgress? {
        if (getOrNull(readProgressTable.userId) == null) return null

        return ReadProgress(
            page = this[readProgressTable.page],
            completed = this[readProgressTable.completed],
            readDate = Instant.fromEpochSeconds(this[readProgressTable.readDate]),
            deviceId = this[readProgressTable.deviceId],
            deviceName = this[readProgressTable.deviceName],
            created = Instant.fromEpochSeconds(this[readProgressTable.createdDate]),
            lastModified = Instant.fromEpochSeconds(this[readProgressTable.lastModifiedDate]),
        )
    }
}
