// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.api

import kotlinx.coroutines.flow.StateFlow
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.offline.api.repository.OfflineReferentialRepository
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId

class OfflineReferentialApi(
    private val referentialRepository: OfflineReferentialRepository,
    private val offlineUserId: StateFlow<KomgaUserId>,
) : KomgaReferentialApi {
    /**
     * fork (24 Dec): with none named, the libraries whose books and series are listed. It was everything on the device,
     * also of servers that aren't shown: a Home row's editor offered names that find nothing.
     */
    private suspend fun listedLibraries() = referentialRepository.findListedLibraries(offlineUserId.value)

    override suspend fun getAuthors(
        search: String?,
        role: String?,
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?,
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        pageRequest: KomgaPageRequest?
    ): Page<KomgaAuthor> {
        val pageRequest = pageRequest ?: KomgaPageRequest()
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllAuthorsByNameAndLibraries(
                search,
                role,
                libraryIds,
                pageRequest
            )

            collectionId != null -> referentialRepository.findAllAuthorsByNameAndCollection(
                search,
                role,
                collectionId,
                pageRequest
            )

            seriesId != null -> referentialRepository.findAllAuthorsByNameAndSeries(
                search,
                role,
                seriesId,
                pageRequest
            )

            readListId != null -> referentialRepository.findAllAuthorsByNameAndReadList(
                search,
                role,
                readListId,
                pageRequest
            )

            else -> referentialRepository.findAllAuthorsByNameAndLibraries(
                search,
                role,
                listedLibraries(),
                pageRequest
            )
        }
    }

    override suspend fun getAuthorsNames(search: String?): List<String> {
        return referentialRepository.findAllAuthorsNamesByName(search ?: "")
    }

    override suspend fun getAuthorsRoles(): List<String> {
        return referentialRepository.findAllAuthorsRoles()
    }

    override suspend fun getGenres(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllGenresByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllGenresByCollection(collectionId)
            else -> referentialRepository.findAllGenresByLibraries(listedLibraries())
        }
    }

    override suspend fun getSharingLabels(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllSharingLabelsByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllSharingLabelsByCollection(collectionId)
            else -> referentialRepository.findAllSharingLabelsByLibraries(listedLibraries())
        }
    }

    override suspend fun getTags(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllSeriesAndBookTagsByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllSeriesAndBookTagsByCollection(collectionId)
            else -> referentialRepository.findAllSeriesAndBookTagsByLibraries(listedLibraries())
        }
    }

    override suspend fun getBookTags(
        seriesId: KomgaSeriesId?,
        readListId: KomgaReadListId?,
        libraryIds: List<KomgaLibraryId>
    ): List<String> {
        return when {
            seriesId != null -> referentialRepository.findAllBookTagsBySeries(seriesId)
            readListId != null -> referentialRepository.findAllBookTagsByReadList(readListId)
            libraryIds.isNotEmpty() -> referentialRepository.findAllBookTagsByLibraries(libraryIds)
            else -> referentialRepository.findAllBookTagsByLibraries(listedLibraries())
        }
    }

    override suspend fun getSeriesTags(
        libraryId: KomgaLibraryId?,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryId != null -> referentialRepository.findAllSeriesTagsByLibrary(libraryId)
            collectionId != null -> referentialRepository.findAllSeriesTagsByCollection(collectionId)
            else -> listedLibraries().flatMap { referentialRepository.findAllSeriesTagsByLibrary(it) }
                .distinct().sortedBy { it.lowercase() }
        }
    }

    override suspend fun getLanguages(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllLanguagesByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllLanguagesByCollection(collectionId)
            else -> referentialRepository.findAllLanguagesByLibraries(listedLibraries())
        }
    }

    override suspend fun getPublishers(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllPublishersByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllPublishersByCollection(collectionId)
            else -> referentialRepository.findAllPublishersByLibraries(listedLibraries())
        }
    }

    override suspend fun getAgeRatings(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllAgeRatingsByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllAgeRatingsByCollection(collectionId)
            else -> referentialRepository.findAllAgeRatingsByLibraries(listedLibraries())
        }.map { it?.toString() ?: "None" }
    }

    override suspend fun getSeriesReleaseDates(
        libraryIds: List<KomgaLibraryId>,
        collectionId: KomgaCollectionId?
    ): List<String> {
        return when {
            libraryIds.isNotEmpty() -> referentialRepository.findAllSeriesReleaseDatesByLibraries(libraryIds)
            collectionId != null -> referentialRepository.findAllSeriesReleaseDatesByCollection(collectionId)
            else -> referentialRepository.findAllSeriesReleaseDatesByLibraries(listedLibraries())
        }.map { it.year.toString() }
    }
}