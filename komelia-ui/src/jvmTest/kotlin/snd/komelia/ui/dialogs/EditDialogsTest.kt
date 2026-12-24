// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.ui.LoadState
import snd.komelia.ui.dialogs.book.edit.BookEditDialogViewModel
import snd.komelia.ui.dialogs.book.edit.BookEditMetadataState
import snd.komelia.ui.dialogs.collectionadd.AddToCollectionDialogViewModel
import snd.komelia.ui.dialogs.collectionedit.CollectionEditDialogViewModel
import snd.komelia.ui.dialogs.oneshot.OneshotEditDialogViewModel
import snd.komelia.ui.dialogs.readlistadd.AddToReadListDialogViewModel
import snd.komelia.ui.dialogs.readlistedit.ReadListEditDialogViewModel
import snd.komelia.ui.dialogs.series.edit.SeriesEditDialogViewModel
import snd.komelia.ui.dialogs.series.edit.SeriesEditMetadataState
import snd.komelia.ui.dialogs.user.PasswordChangeDialogViewModel
import snd.komelia.ui.dialogs.user.UserAddDialogViewModel
import snd.komelia.ui.dialogs.user.UserEditDialogViewModel
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.PatchValue
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesStatus
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserCreateRequest
import snd.komga.client.user.KomgaUserId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Dialogs that change something on the server: what was changed is sent, all the rest left as it is there. */
class EditDialogsTest {
    private val date = Instant.parse(TestData.DATE)
    private val width = flowOf(100.dp)
    private val notifications = AppNotifications()
    private val calls = mutableListOf<Pair<String, List<Any?>>>()
    private var closed = 0
    private var fails = false

    // (lists as they are after reading an answer: the client compares only that kind)
    private val book = TestData.book("b1").let {
        it.copy(
            metadata = it.metadata.copy(
                authors = arrayListOf(KomgaAuthor("Ann", "writer"), KomgaAuthor("Bob", "lettering assistant")),
                tags = arrayListOf("Cats"), summary = "Tall grass", numberSort = 1.5f,
            )
        )
    }
    private val series = TestData.series("s1").let {
        val metadata = it.metadata.copy(
            genres = arrayListOf("Horror"), tags = arrayListOf("Cats"), publisher = "Image",
        )
        it.copy(metadata = metadata)
    }
    private val list = KomgaReadList(KomgaReadListId("r"), "Read", "", true, listOf(book.id), date, date, false)
    private val collection = KomgaCollection(KomgaCollectionId("c"), "C", true, listOf(series.id), date, date, false)

    private inline fun <reified T> server(crossinline answer: (String) -> Any? = { }): T = fake { method, args ->
        suspending(args) {
            val name = method.name.substringBefore('-')
            if (fails) throw IOException("no server")
            if (!name.startsWith("get")) calls += name to args.dropLast(1)
            answer(name)
        }
    }

    private val bookApi = server<KomgaBookApi> { name ->
        when (name) {
            "getThumbnails" -> emptyList<Any>()
            "getBookList" -> TestData.page(listOf(book))
            else -> Unit
        }
    }
    private val seriesApi = server<KomgaSeriesApi> { name ->
        when (name) {
            "getThumbnails" -> emptyList<Any>()
            "getOneSeries" -> series
            else -> Unit
        }
    }
    private val referentialApi = server<KomgaReferentialApi> { listOf("known") }
    private val readListApi = server<KomgaReadListApi> { name ->
        when (name) {
            "getAll", "getAllFor" -> TestData.page(listOf(list, list.copy(id = KomgaReadListId("r2"), name = "Taken")))
            "getThumbnails" -> emptyList<Any>()
            "addOne" -> list
            else -> Unit
        }
    }
    private val collectionApi = server<KomgaCollectionsApi> { name ->
        when (name) {
            "getAll", "getAllFor" ->
                TestData.page(listOf(collection, collection.copy(id = KomgaCollectionId("c2"), name = "Taken")))

            "getThumbnails" -> emptyList<Any>()
            "addOne" -> collection
            else -> Unit
        }
    }

    /** What a request changes: the names of its fields that are set, with their values. */
    private fun changes(request: Any?): Map<String, Any?> = checkNotNull(request).javaClass.declaredFields
        .onEach { it.isAccessible = true }
        .mapNotNull { field -> (field.get(request) as? PatchValue<*>)?.let { field.name to it } }
        .filter { (_, value) -> value != PatchValue.Unset }
        .associate { (name, value) -> name to (value as? PatchValue.Some)?.value }

    private fun lastChanges() = changes(calls.last().second[1])

    /** The state behind the dialog's tabs, which the tabs change. */
    private inline fun <reified T> metadataOf(dialog: Any): T = dialog.javaClass.getDeclaredField("metadataState").let {
        it.isAccessible = true
        it.get(dialog) as T
    }

    // ----------------------------------------------------------------------------------------------- one at a time
    @Test
    fun `a series saved without a change changes nothing`() = runTest {
        val dialog = SeriesEditDialogViewModel(series, { closed++ }, seriesApi, referentialApi, notifications, width)
        dialog.initialize()
        assertTrue(dialog.canSave)
        dialog.saveChanges()
        assertEquals(emptyMap(), lastChanges())
        assertEquals(1, closed)
    }

    @Test
    fun `of a series only what was changed is sent, and it can be emptied`() = runTest {
        val dialog = SeriesEditDialogViewModel(series, { closed++ }, seriesApi, referentialApi, notifications, width)
        val state = metadataOf<SeriesEditMetadataState>(dialog)
        state.status = KomgaSeriesStatus.ENDED
        state.genres = emptyList()
        state.publisher = ""
        dialog.saveChanges()
        assertEquals<Map<String, Any?>>(
            mapOf("status" to KomgaSeriesStatus.ENDED, "genres" to emptyList<String>(), "publisher" to ""),
            lastChanges(),
        )
        state.title = " "
        assertFalse(dialog.canSave, "a series needs a title")
    }

    @Test
    fun `a book saved without a change changes nothing, whatever its authors are called`() = runTest {
        val dialog = BookEditDialogViewModel(book, { closed++ }, bookApi, referentialApi, notifications, width)
        dialog.initialize()
        dialog.saveChanges()
        assertEquals(emptyMap(), lastChanges())

        val state = metadataOf<BookEditMetadataState>(dialog)
        state.authors += "inker" to listOf(KomgaAuthor("Cat", "inker"))
        state.numberSortText = " 2 "
        dialog.saveChanges()
        assertEquals(setOf("authors", "numberSort"), lastChanges().keys)
        assertEquals(2f, lastChanges()["numberSort"])
        val authors = (lastChanges()["authors"] as List<*>).map { it as KomgaAuthor }
        assertEquals(setOf("Ann", "Bob", "Cat"), authors.map { it.name }.toSet(), "the others stay")
        state.numberSortText = "two"
        assertFalse(dialog.canSave)
    }

    @Test
    fun `a one-shot is a series and a book, each saved with its own`() = runTest {
        val dialog = OneshotEditDialogViewModel(
            null, null, KomgaSeriesId("s1"), { closed++ }, notifications, bookApi, seriesApi, referentialApi, width,
        )
        fails = true
        dialog.initialize()
        assertIs<LoadState.Error>(dialog.loadState.value)
        fails = false
        dialog.reload()
        val state = assertIs<LoadState.Success<OneshotEditDialogViewModel.OneshotEditVmState>>(dialog.loadState.value)
        state.value.seriesMetadataState.publisher = "Dark Horse"
        state.value.bookMetadataState.summary = "New"
        dialog.saveChanges()
        assertEquals(listOf("update", "updateMetadata"), calls.map { it.first })
        assertEquals<Map<String, Any?>>(mapOf("publisher" to "Dark Horse"), changes(calls[0].second[1]))
        assertEquals<Map<String, Any?>>(mapOf("summary" to "New"), changes(calls[1].second[1]))
        assertEquals(1, closed)
    }

    @Test
    fun `without the server the dialog stays open, with what was typed`() = runTest {
        val dialog = BookEditDialogViewModel(book, { closed++ }, bookApi, referentialApi, notifications, width)
        fails = true
        metadataOf<BookEditMetadataState>(dialog).title = "Typed"
        dialog.saveChanges()
        assertEquals(0, closed)
        assertEquals("Typed", metadataOf<BookEditMetadataState>(dialog).title)
        assertEquals(1, notifications.getNotifications().first().size)
        fails = false
        dialog.saveChanges()
        assertEquals<Map<String, Any?>>(mapOf("title" to "Typed"), lastChanges())
        assertEquals(1, closed)
    }

    // ------------------------------------------------------------------------------------ read lists, collections
    @Test
    fun `a read list's name is its own, and only what was changed is sent`() = runTest {
        val dialog = ReadListEditDialogViewModel(list, { closed++ }, readListApi, notifications, width)
        dialog.saveChanges()
        assertEquals(0, calls.size, "not before it has looked for lists of the same name")
        dialog.initialize()
        dialog.name = "Taken"
        assertNotNull(dialog.nameValidationError)
        dialog.saveChanges()
        assertEquals(0, calls.size)
        dialog.name = "Read"
        assertNull(dialog.nameValidationError, "its own name is no other's")
        dialog.summary = "Good ones"
        dialog.saveChanges()
        assertEquals<Map<String, Any?>>(mapOf("summary" to "Good ones"), lastChanges())
    }

    @Test
    fun `a collection's name is its own, and only what was changed is sent`() = runTest {
        val dialog = CollectionEditDialogViewModel(collection, { closed++ }, collectionApi, notifications, width)
        dialog.initialize()
        dialog.name = "Taken"
        assertNotNull(dialog.nameValidationError)
        dialog.name = "New"
        dialog.manualOrdering = false
        dialog.saveChanges()
        assertEquals<Map<String, Any?>>(mapOf("name" to "New", "ordered" to false), lastChanges())
    }

    @Test
    fun `adding to a list keeps what is in it, each once, and can make a new one`() = runTest {
        val books = listOf(book, TestData.book("b2"))
        val toList = AddToReadListDialogViewModel(books, { closed++ }, readListApi, notifications)
        toList.initialize()
        toList.addTo(toList.readLists.first { it.id == list.id })
        assertEquals("[b1, b2]", lastChanges()["bookIds"].toString().replace(Regex("\\w+\\(value=(\\w+)\\)"), "$1"))
        toList.createNew("Later")
        assertEquals("addOne", calls.last().first)

        val several = listOf(TestData.series("s2"), series)
        val toCollection = AddToCollectionDialogViewModel(several, { closed++ }, collectionApi, notifications)
        toCollection.initialize()
        toCollection.addTo(toCollection.collections.first { it.id == collection.id })
        assertEquals("[s1, s2]", lastChanges()["seriesIds"].toString().replace(Regex("\\w+\\(value=(\\w+)\\)"), "$1"))
        toCollection.createNew("Later")
        assertEquals(4, closed)
    }

    // ----------------------------------------------------------------------------------------------------- users
    private val user = KomgaUser(
        KomgaUserId("u"), "u@example.org", setOf("USER", "FILE_DOWNLOAD", "PAGE_STREAMING"), true, emptySet(),
        emptySet(), emptySet(), null,
    )

    @Test
    fun `a user saved without a change stays as they are, and what they may see is sent whole`() = runTest {
        val userApi = server<KomgaUserApi>()
        val dialog = UserEditDialogViewModel(notifications, user, flowOf(listOf(TestData.library("l1"))), userApi)
        dialog.saveChanges()
        assertEquals(emptyMap(), lastChanges())
        dialog.shareAllLibraries = false
        dialog.addSharedLibrary(KomgaLibraryId("l1"))
        dialog.addSharedLibrary(KomgaLibraryId("l2"))
        dialog.removeSharedLibrary(KomgaLibraryId("l2"))
        dialog.ageRestriction = UserEditDialogViewModel.AgeRestriction.ALLOW_ONLY
        dialog.ageRating = 12
        dialog.saveChanges()
        assertEquals(setOf("sharedLibraries", "ageRestriction"), lastChanges().keys)
        assertTrue("12" in lastChanges()["ageRestriction"].toString())
        assertTrue("all=false" in lastChanges()["sharedLibraries"].toString())
        assertTrue("l1" in lastChanges()["sharedLibraries"].toString())
        assertFalse("l2" in lastChanges()["sharedLibraries"].toString())
    }

    @Test
    fun `a new user needs an address and a password, and gets the ticked permissions`() = runTest {
        val dialog = UserAddDialogViewModel(notifications, server<KomgaUserApi> { user })
        assertFalse(dialog.isValid)
        dialog.onEmailChange("new@example.org")
        dialog.onPasswordChange("")
        assertNotNull(dialog.passwordValidationError)
        dialog.onPasswordChange("secret")
        assertTrue(dialog.isValid)
        dialog.fileDownloadRole = false
        dialog.addUser()
        val request = assertIs<KomgaUserCreateRequest>(calls.single().second[0])
        assertEquals("new@example.org" to setOf("PAGE_STREAMING"), request.email to request.roles)
        assertIs<LoadState.Success<Unit>>(dialog.state.value)
        fails = true
        dialog.addUser()
        assertIs<LoadState.Error>(dialog.state.value)
    }

    @Test
    fun `a password is changed for the user it was opened for`() = runTest {
        val userApi = server<KomgaUserApi>()
        PasswordChangeDialogViewModel(notifications, userApi, null).changePassword("mine")
        PasswordChangeDialogViewModel(notifications, userApi, user).changePassword("theirs")
        assertEquals("updateMyPassword" to listOf<Any?>("mine"), calls[0])
        assertEquals("updatePassword", calls[1].first)
        assertEquals(listOf("u", "theirs"), calls[1].second.map { "$it" })
    }
}
