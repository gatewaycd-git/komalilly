// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.komga.api

import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionCreateRequest
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionQuery
import snd.komga.client.collection.KomgaCollectionThumbnail
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId

interface KomgaCollectionsApi {
    suspend fun getAll(
        search: String? = null,
        libraryIds: List<KomgaLibraryId>? = null,
        pageRequest: KomgaPageRequest? = null,
    ): Page<KomgaCollection>

    /** fork: those that could hold it: its own server's (several servers, step 7). */
    suspend fun getAllFor(
        seriesId: KomgaSeriesId,
        search: String? = null,
        pageRequest: KomgaPageRequest? = null,
    ): Page<KomgaCollection> = getAll(search, null, pageRequest)

    suspend fun getOne(id: KomgaCollectionId): KomgaCollection

    suspend fun addOne(request: KomgaCollectionCreateRequest): KomgaCollection

    suspend fun updateOne(id: KomgaCollectionId, request: KomgaCollectionUpdateRequest)

    suspend fun deleteOne(id: KomgaCollectionId)

    suspend fun getSeriesForCollection(
        id: KomgaCollectionId,
        query: KomgaCollectionQuery? = null,
        pageRequest: KomgaPageRequest? = null,
    ): Page<KomeliaSeries>

    suspend fun getDefaultThumbnail(collectionId: KomgaCollectionId): ByteArray?
    suspend fun getThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId): ByteArray
    suspend fun getThumbnails(collectionId: KomgaCollectionId): List<KomgaCollectionThumbnail>

    suspend fun uploadThumbnail(
        collectionId: KomgaCollectionId,
        file: ByteArray,
        filename: String = "",
        selected: Boolean = true
    ): KomgaCollectionThumbnail

    suspend fun selectThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId)

    suspend fun deleteThumbnail(collectionId: KomgaCollectionId, thumbnailId: KomgaThumbnailId)
}