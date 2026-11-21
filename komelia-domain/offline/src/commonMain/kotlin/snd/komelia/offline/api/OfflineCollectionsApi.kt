// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.api

import snd.komelia.komga.api.KomgaCollectionsApi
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

class OfflineCollectionsApi : KomgaCollectionsApi {
    override suspend fun getAll(
        search: String?,
        libraryIds: List<KomgaLibraryId>?,
        pageRequest: KomgaPageRequest?
    ): Page<KomgaCollection> {
        return Page.empty()
    }

    override suspend fun getOne(id: KomgaCollectionId): KomgaCollection {
        throw notOffline()
    }

    override suspend fun addOne(request: KomgaCollectionCreateRequest): KomgaCollection {
        throw notOffline()
    }

    override suspend fun updateOne(
        id: KomgaCollectionId,
        request: KomgaCollectionUpdateRequest
    ) {
    }

    override suspend fun deleteOne(id: KomgaCollectionId) {
    }

    override suspend fun getSeriesForCollection(
        id: KomgaCollectionId,
        query: KomgaCollectionQuery?,
        pageRequest: KomgaPageRequest?
    ): Page<KomeliaSeries> {
        return Page.empty()
    }

    override suspend fun getDefaultThumbnail(collectionId: KomgaCollectionId): ByteArray? {
        return null
    }

    override suspend fun getThumbnail(
        collectionId: KomgaCollectionId,
        thumbnailId: KomgaThumbnailId
    ): ByteArray {
        throw notOffline()
    }

    override suspend fun getThumbnails(collectionId: KomgaCollectionId): List<KomgaCollectionThumbnail> {
        return emptyList()
    }

    override suspend fun uploadThumbnail(
        collectionId: KomgaCollectionId,
        file: ByteArray,
        filename: String,
        selected: Boolean
    ): KomgaCollectionThumbnail {
        throw notOffline()
    }

    override suspend fun selectThumbnail(
        collectionId: KomgaCollectionId,
        thumbnailId: KomgaThumbnailId
    ) {
    }

    override suspend fun deleteThumbnail(
        collectionId: KomgaCollectionId,
        thumbnailId: KomgaThumbnailId
    ) {
    }
}

// fork: Collections aren't kept offline. An ordinary error, shown like any other, instead of TODO(),
// which crashed the app
private fun notOffline() = IllegalStateException("Collections aren't available offline")
