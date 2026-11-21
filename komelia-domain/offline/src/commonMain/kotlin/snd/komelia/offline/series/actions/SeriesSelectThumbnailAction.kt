// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// Not implemented offline yet (TODO stubs); the parameters show what the action will need.
@file:Suppress("UnusedParameter")

package snd.komelia.offline.series.actions

import snd.komelia.offline.action.OfflineAction
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.series.KomgaSeriesId

class SeriesSelectThumbnailAction : OfflineAction {

    suspend fun run(
        seriesId: KomgaSeriesId,
        thumbnailId: KomgaThumbnailId
    ) {
        // fork: not built offline or for local libraries; an ordinary error instead of TODO(), which crashed the app
        throw UnsupportedOperationException("Not available offline or in local libraries")
    }
}