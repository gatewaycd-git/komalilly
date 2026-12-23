// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import snd.komelia.offline.OfflineDependencies
import snd.komelia.offline.readprogress.actions.ProgressCompleteForBookAction
import snd.komelia.offline.readprogress.actions.ProgressDeleteForBookAction
import snd.komelia.offline.readprogress.actions.ProgressMarkAction
import snd.komelia.offline.readprogress.actions.ProgressMarkProgressionAction
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Progression
import snd.komga.client.user.KomgaUserId

/** Progress read online kept on the device too, as the account on the server it was read on (upstream #124). */
class DeviceProgressMirror(
    private val module: OfflineDependencies,
    private val user: () -> KomgaUserId?,
) : ProgressMirror {

    override suspend fun marked(
        bookId: KomgaBookId,
        request: KomgaBookReadProgressUpdateRequest,
        isOnKomga: Boolean,
    ) {
        val user = user() ?: return
        val page = request.page
        when {
            request.completed == true ->
                module.actions.get<ProgressCompleteForBookAction>().run(bookId, user, isOnKomga)

            page != null -> module.actions.get<ProgressMarkAction>().run(bookId, user, page, isOnKomga)
        }
    }

    override suspend fun progression(bookId: KomgaBookId, progression: R2Progression, isOnKomga: Boolean) {
        val user = user() ?: return
        module.actions.get<ProgressMarkProgressionAction>().run(bookId, user, progression, isOnKomga)
    }

    override suspend fun deleted(bookId: KomgaBookId) {
        val user = user() ?: return
        module.actions.get<ProgressDeleteForBookAction>().run(bookId, user)
    }
}
