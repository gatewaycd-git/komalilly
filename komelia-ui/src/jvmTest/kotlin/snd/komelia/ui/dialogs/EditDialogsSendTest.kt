// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.test.runTest
import snd.komelia.AppNotifications
import snd.komelia.ui.dialogs.book.editbulk.BookBulkEditDialogViewModel
import snd.komelia.ui.dialogs.series.editbulk.SeriesBulkEditDialogViewModel
import snd.komelia.ui.dialogs.user.UserEditDialogViewModel
import snd.komelia.ui.fake
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesStatus
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import snd.komga.client.user.KomgaUserUpdateRequest
import kotlinx.coroutines.flow.flowOf
import io.github.vinceglb.filekit.PlatformFile
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the edit dialogs send to the server: only what was changed in them. */
class EditDialogsSendTest {

    @Test
    fun `tags for several books leave their authors alone`() = runTest {
        val books = listOf(
            bookBy("1", KomgaAuthor("Ann", "writer")),
            bookBy("2", KomgaAuthor("Bob", "inker")),
        )
        val sent = mutableListOf<KomgaBookMetadataUpdateRequest>()
        val dialog = BookBulkEditDialogViewModel(
            books = books, onDialogDismiss = {},
            bookApi = fake { method, args ->
                if (method.name.startsWith("updateMetadata")) sent += args[1] as KomgaBookMetadataUpdateRequest
                Unit
            },
            referentialApi = fake(), notifications = AppNotifications(),
        )
        dialog.tags = listOf("new tag")
        dialog.saveChanges()

        assertEquals(2, sent.size)
        assertEquals(listOf(PatchValue.Unset, PatchValue.Unset), sent.map { it.authors }, "the authors")
    }

    @Test
    fun `the status of several series leaves the rest alone`() = runTest {
        val series = listOf("Alpha", "Beta").map { publisher ->
            TestData.series(publisher).let {
                it.copy(
                    metadata = it.metadata.copy(
                        publisher = publisher, language = publisher.take(2).lowercase(),
                        genres = listOf("g $publisher"),
                        tags = listOf("t $publisher"), sharingLabels = listOf("s $publisher"),
                        ageRating = publisher.length,
                    )
                )
            }
        }
        val sent = mutableListOf<KomgaSeriesMetadataUpdateRequest>()
        val dialog = SeriesBulkEditDialogViewModel(
            series = series, onDialogDismiss = {},
            seriesApi = fake { method, args ->
                if (method.name.startsWith("update")) sent += args[1] as KomgaSeriesMetadataUpdateRequest
                Unit
            },
            referentialApi = fake(), notifications = AppNotifications(),
        )
        dialog.status = KomgaSeriesStatus.HIATUS
        dialog.saveChanges()

        assertEquals(2, sent.size)
        val touched = sent.map { request ->
            mapOf(
                "publisher" to request.publisher, "language" to request.language, "genres" to request.genres,
                "tags" to request.tags, "sharing labels" to request.sharingLabels, "age" to request.ageRating,
                "direction" to request.readingDirection,
            ).filterValues { it != PatchValue.Unset }
        }
        assertEquals(listOf(emptyMap(), emptyMap()), touched)
    }

    @Test
    fun `what is filled in for several series is set for each`() = runTest {
        val series = listOf("Alpha", "Beta").map { name ->
            TestData.series(name).let {
                it.copy(metadata = it.metadata.copy(publisher = name, tags = listOf(name), tagsLock = name == "Alpha"))
            }
        }
        val sent = mutableListOf<KomgaSeriesMetadataUpdateRequest>()
        val dialog = SeriesBulkEditDialogViewModel(
            series = series, onDialogDismiss = {},
            seriesApi = fake { method, args ->
                if (method.name.startsWith("update")) sent += args[1] as KomgaSeriesMetadataUpdateRequest
                Unit
            },
            referentialApi = fake(), notifications = AppNotifications(),
        )
        dialog.publisher = "Gamma"
        dialog.publisher = "" // filled in and emptied again: none, for both
        dialog.genres = listOf("Mystery")
        dialog.saveChanges()

        assertEquals(listOf("set: ", "set: "), sent.map { it.publisher.said() })
        assertEquals(listOf("set: [Mystery]", "set: [Mystery]"), sent.map { it.genres.said() })
        assertEquals(listOf(PatchValue.Unset, PatchValue.Unset), sent.map { it.tags })
        assertEquals(listOf(PatchValue.Unset, PatchValue.Unset), sent.map { it.tagsLock }, "one is locked, one isn't")
    }

    @Test
    fun `a role of its own without a name leaves the authors of several books alone`() = runTest {
        val book = TestData.book("1").let {
            it.copy(metadata = it.metadata.copy(authors = listOf(KomgaAuthor("Ann", "writer"))))
        }
        val sent = mutableListOf<KomgaBookMetadataUpdateRequest>()
        val dialog = BookBulkEditDialogViewModel(
            books = listOf(book, TestData.book("2")), onDialogDismiss = {},
            bookApi = fake { method, args ->
                if (method.name.startsWith("updateMetadata")) sent += args[1] as KomgaBookMetadataUpdateRequest
                Unit
            },
            referentialApi = fake(), notifications = AppNotifications(),
        )
        dialog.authors += "photographer" to emptyList()
        dialog.saveChanges()
        assertEquals(listOf(PatchValue.Unset, PatchValue.Unset), sent.map { it.authors })

        dialog.authors += "photographer" to listOf(KomgaAuthor("Eve", "photographer"))
        dialog.saveChanges()
        val eve = listOf(KomgaAuthor("Eve", "photographer"))
        assertEquals(listOf("set: $eve", "set: $eve"), sent.takeLast(2).map { it.authors.said() })
    }

    @Test
    fun `a user keeps the rights the dialog doesn't show`() = runTest {
        val user = KomgaUser(
            id = KomgaUserId("u"), email = "someone@example.org",
            roles = setOf("USER", "FILE_DOWNLOAD", "PAGE_STREAMING", "KOBO_SYNC", "KOREADER_SYNC"),
            sharedAllLibraries = true, sharedLibrariesIds = emptySet(), labelsAllow = emptySet(),
            labelsExclude = emptySet(), ageRestriction = null,
        )
        val sent = mutableListOf<KomgaUserUpdateRequest>()
        val dialog = UserEditDialogViewModel(
            AppNotifications(), user, flowOf(emptyList()),
            fake { method, args ->
                if (method.name.startsWith("updateUser")) sent += args[1] as KomgaUserUpdateRequest
                Unit
            },
        )
        dialog.pageStreamingRole = false
        dialog.saveChanges()

        val roles = (sent.single().roles as PatchValue.Some).value
        assertEquals(setOf("USER", "FILE_DOWNLOAD", "KOBO_SYNC", "KOREADER_SYNC"), roles.toSet())
    }

    @Test
    fun `only the picked cover is marked`() {
        val state = PosterEditState(flowOf(100.dp))
        state.onThumbnailUpload(listOf(PlatformFile(File("a.png")), PlatformFile(File("b.png"))))
        state.onUploadThumbnailSelect(state.userUploadedThumbnails.first())
        assertEquals(listOf(true, false), state.userUploadedThumbnails.map { it.selected })
    }

    private fun bookBy(id: String, author: KomgaAuthor) =
        TestData.book(id).let { it.copy(metadata = it.metadata.copy(authors = listOf(author))) }

    /** What is sent, in words: the client's own class has no equals. */
    private fun PatchValue<*>.said() = when (this) {
        is PatchValue.Some -> "set: $value"
        PatchValue.None -> "emptied"
        PatchValue.Unset -> "left alone"
    }
}
