// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.book.editbulk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.oshai.kotlinlogging.KotlinLogging
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.dialogs.FieldOfSeveral
import snd.komelia.ui.dialogs.tabs.DialogTab
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.PatchValue
import snd.komga.client.common.patch
import snd.komga.client.common.patchLists

private val logger = KotlinLogging.logger("snd.komelia.ui.dialogs.book.editbulk.BookBulkEditDialogViewModel")

class BookBulkEditDialogViewModel(
    val books: List<KomeliaBook>,
    val onDialogDismiss: () -> Unit,
    private val bookApi: KomgaBookApi,
    private val referentialApi: KomgaReferentialApi,
    private val notifications: AppNotifications,
) {
    var allTags by mutableStateOf<List<String>>(emptyList())
        private set
    private val tagsField = FieldOfSeveral(emptyList<String>())
    var tags by tagsField
    private val tagsLockField = FieldOfSeveral.of(books, false) { it.metadata.tagsLock }
    var tagsLock by tagsLockField
    private val authorsLockField = FieldOfSeveral.of(books, false) { it.metadata.authorsLock }
    var authorsLock by authorsLockField

    private val defaultRoles =
        listOf("writer", "penciller", "inker", "colorist", "letterer", "cover", "editor", "translator")

    var authors by mutableStateOf(
        (defaultRoles.plus(books.flatMap { it.metadata.authors }.map { it.role }))
            .associateWith { emptyList<KomgaAuthor>() }
    )

    private val authorsTab = AuthorsTab(this)
    private val tagsTab = TagsTab(this)
    var currentTab by mutableStateOf<DialogTab>(authorsTab)

    suspend fun initialize() {
        notifications.runCatchingToNotifications {
            allTags = referentialApi.getTags()
        }.onFailure { logger.catching(it) }
    }

    fun tabs(): List<DialogTab> = listOf(authorsTab, tagsTab)

    suspend fun saveChanges() {
        notifications.runCatchingToNotifications {
            books.forEach { book ->
                val bookMetadata = book.metadata
                val newAuthors = authors.flatMap { (_, authorsForRole) -> authorsForRole }
                val request = KomgaBookMetadataUpdateRequest(
                    // fork (24 Dec): none filled in, also with a role of its own added: each keeps those it has
                    authors = if (newAuthors.isEmpty()) PatchValue.Unset
                    else patchLists(bookMetadata.authors, newAuthors),
                    authorsLock = authorsLockField.change { patch(bookMetadata.authorsLock, it) },
                    tags = tagsField.change { patchLists(bookMetadata.tags, it) },
                    tagsLock = tagsLockField.change { patch(bookMetadata.tagsLock, it) },
                )

                bookApi.updateMetadata(book.id, request)

            }
            onDialogDismiss()
        }
    }
}
