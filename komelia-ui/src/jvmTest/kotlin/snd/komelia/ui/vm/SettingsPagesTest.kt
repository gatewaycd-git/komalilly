// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import coil3.memory.MemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaActuatorApi
import snd.komelia.komga.api.KomgaAnnouncementsApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaSettingsApi
import snd.komelia.komga.api.KomgaTaskApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.offline.sync.model.OfflineLogEntry
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.image.ReduceKernel
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.EpubReaderType
import snd.komelia.ui.LoadState
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogViewModel
import snd.komelia.ui.fake
import snd.komelia.ui.settings.analysis.MediaAnalysisViewModel
import snd.komelia.ui.settings.announcements.AnnouncementsViewModel
import snd.komelia.ui.settings.authactivity.AuthenticationActivityViewModel
import snd.komelia.ui.settings.epub.EpubReaderSettingsViewModel
import snd.komelia.ui.settings.imagereader.ImageReaderSettingsViewModel
import snd.komelia.ui.settings.offline.logs.OfflineLogsState
import snd.komelia.ui.settings.server.ServerSettingsViewModel
import snd.komelia.ui.settings.users.UsersViewModel
import snd.komelia.ui.suspending
import snd.komga.client.announcements.KomgaJsonFeed
import snd.komga.client.announcements.KomgaJsonFeed.KomgaAnnouncementId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.common.PatchValue
import snd.komga.client.library.KomgaLibraryCreateRequest
import snd.komga.client.library.KomgaLibraryUpdateRequest
import snd.komga.client.settings.KomgaSettings
import snd.komga.client.settings.KomgaSettingsUpdateRequest
import snd.komga.client.settings.KomgaThumbnailSize
import snd.komga.client.settings.SettingMultiSource
import snd.komga.client.user.KomgaAuthenticationActivity
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The settings pages, a server's and the app's own: what they show, and that a choice is sent or kept as chosen. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsPagesTest {
    private val notifications = AppNotifications()
    private val sent = mutableListOf<Any?>()

    private var onServer = KomgaSettings(
        deleteEmptyCollections = true, deleteEmptyReadLists = false, rememberMeDurationDays = 30,
        thumbnailSize = KomgaThumbnailSize.LARGE, taskPoolSize = 3, serverPort = SettingMultiSource(25600, 8000, 8000),
        serverContextPath = SettingMultiSource(null, null, null),
    )

    private suspend fun said() = notifications.getNotifications().first().map { it.message }

    private suspend fun TestScope.start() {
        readServerMessages()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
    }

    /** An answer for every question of an API: what was asked is noted down, its last argument left out. */
    private inline fun <reified T> server(crossinline answers: suspend (String, Array<Any?>) -> Any?): T =
        fake { method, args ->
            suspending(args) { answers(method.name.substringBefore('-'), args) }
        }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun user(id: String): KomgaUser = Json.decodeFromString(
        """{"id":"$id","email":"$id@example.org","roles":["ADMIN"],"sharedAllLibraries":true,
        "sharedLibrariesIds":[],"labelsAllow":[],"labelsExclude":[]}"""
    )

    private fun serverSettings(tasks: Int = 0) = fresh {
        ServerSettingsViewModel(
            appNotifications = notifications,
            settingsApi = server<KomgaSettingsApi> { name, args ->
                if (name == "getSettings") onServer else Unit.also { sent += args[0] }
            },
            bookApi = server<KomgaBookApi> { name, args -> sent += "$name ${args[0]}"; Unit },
            libraryApi = server<KomgaLibraryApi> { name, args -> sent += "$name ${args.dropLast(1)}"; Unit },
            libraries = { listOf(TestData.library("l1"), TestData.library("l2")) },
            taskApi = server<KomgaTaskApi> { _, _ -> tasks },
            actuatorApi = server<KomgaActuatorApi> { name, _ -> sent += name; Unit },
        )
    }

    // -------------------------------------------------------------------------------------------- a server's pages
    @Test
    fun `only what was changed is sent to the server`() = runTest {
        start()
        val page = serverSettings()
        page.initialize()
        advanceUntilIdle()
        assertEquals(true, page.deleteEmptyCollections.value)
        assertEquals<Pair<Int?, Int?>>(30 to 3, page.rememberMeDurationDays.value to page.taskPoolSize.value)
        assertFalse(page.isChanged.value)

        page.onDeleteEmptyReadListsChange(true)
        page.onTaskPoolSizeChange(5)
        page.onThumbnailSizeChange(KomgaThumbnailSize.LARGE)
        assertTrue(page.isChanged.value)
        page.updateSettings()
        advanceUntilIdle()
        val request = assertIs<KomgaSettingsUpdateRequest>(sent.single())
        val some = mapOf("deleteEmptyReadLists" to request.deleteEmptyReadLists, "taskPoolSize" to request.taskPoolSize)
        assertEquals(listOf<Any?>(true, 5), some.values.map { (it as PatchValue.Some<*>).value })
        val untouched = listOf(
            request.deleteEmptyCollections, request.rememberMeDurationDays, request.renewRememberMeKey,
            request.thumbnailSize, request.serverPort, request.serverContextPath,
        )
        assertEquals(setOf<Any>(PatchValue.Unset), untouched.toSet())
        assertFalse(page.isChanged.value, "read again from the server")
    }

    @Test
    fun `an empty number is asked for, and discarding brings back what the server has`() = runTest {
        start()
        val page = serverSettings()
        page.initialize()
        page.onRememberMeDurationDaysChange(null)
        page.onTaskPoolSizeChange(null)
        assertTrue(page.rememberMeDurationDaysValidationMessage.value != null)
        assertTrue(page.taskPoolSizeValidationMessage.value != null)
        page.onServerPortChange(8080)
        page.onServerContextPathChange("/komga")
        page.onRememberMeDurationDaysChange(10)
        page.resetChanges()
        assertEquals<Pair<Int?, Int?>>(30 to 3, page.rememberMeDurationDays.value to page.taskPoolSize.value)
        assertEquals<Pair<Int?, String?>>(8000 to null, page.serverPort.value to page.serverContextPath.value)
        assertFalse(page.isChanged.value)
    }

    @Test
    fun `acting on the whole server reaches each of its libraries`() = runTest {
        start()
        val page = serverSettings(tasks = 4)
        advanceUntilIdle()
        page.onScanAllLibraries(deep = true)
        page.onEmptyTrashForAllLibraries()
        page.regenerateThumbnails(forBiggerResultOnly = true)
        page.onCancelAllTasks()
        page.onShutDown()
        advanceUntilIdle()
        assertEquals<List<Any?>>(
            listOf(
                "scan [l1, true]", "scan [l2, true]", "emptyTrash [l1]", "emptyTrash [l2]",
                "regenerateThumbnails true", "shutdown",
            ),
            sent,
        )
        assertTrue(said().any { "4 tasks" in it })
    }

    @Test
    fun `a library's settings are sent whole, and a missing name asked for`() = runTest {
        start()
        var closed = 0
        val api = server<KomgaLibraryApi> { _, args ->
            sent.add(args.dropLast(1))
            TestData.library("new")
        }
        val edit = LibraryEditDialogViewModel(TestData.library("l1", "Comics"), { closed++ }, api, notifications)
        edit.setLibraryName("")
        edit.onNextTabSwitch()
        assertEquals(0 to emptyList(), closed to sent.toList())
        assertTrue(edit.libraryNameError != null)
        edit.setLibraryName("Manga")
        edit.scanPdf = false
        edit.onNextTabSwitch()
        val update = assertIs<KomgaLibraryUpdateRequest>((sent.single() as List<*>)[1])
        assertEquals<Pair<String?, String?>>("Manga" to "/comics", update.name to update.root)
        assertEquals<Pair<Boolean?, Boolean?>>(false to true, update.scanPdf to update.scanEpub)
        assertEquals(1, closed)

        sent.clear()
        val add = LibraryEditDialogViewModel(null, { closed++ }, api, notifications)
        add.setLibraryName("New")
        repeat(3) { add.onNextTabSwitch() }
        assertEquals(1, closed, "the last tab is not left yet")
        add.onNextTabSwitch()
        assertTrue(add.rootFolderError != null)
        assertEquals(add.tabs().first(), add.currentTab, "back where the folder is asked for")
        add.setRootFolder("/new")
        repeat(4) { add.onNextTabSwitch() }
        val created = assertIs<KomgaLibraryCreateRequest>((sent.single() as List<*>)[0])
        assertEquals("New" to "/new", created.name to created.root)
    }

    @Test
    fun `users are listed with when they were last here, and removed`() = runTest {
        start()
        val users = mutableListOf(user("u1"), user("u2"))
        val api = server<KomgaUserApi> { name, args ->
            when (name) {
                "getAllUsers" -> users.toList()
                "getLatestAuthenticationActivityForUser" -> seen(args[0].toString())
                "deleteUser" -> users.removeAll { it.id.value == args[0].toString() }.let { }
                else -> error("unexpected $name")
            }
        }
        val page = fresh { UsersViewModel(notifications, api, user("u1")) }
        page.initialize()
        advanceUntilIdle()
        assertEquals(listOf("u1", "u2"), page.users.values.map { it?.userId?.value })
        page.onUserDelete(KomgaUserId("u2"))
        advanceUntilIdle()
        assertEquals(listOf("u1"), page.users.keys.map { it.id.value })
    }

    private fun seen(user: String) = KomgaAuthenticationActivity(
        KomgaUserId(user), "$user@example.org", "10.0.0.1", "Komalilly", true, null, Instant.parse(TestData.DATE),
        "web",
    )

    @Test
    fun `sign-ins are listed in pages, one's own or everybody's`() = runTest {
        start()
        val api = server<KomgaUserApi> { name, args ->
            val request = args[0] as KomgaPageRequest
            sent += "$name ${request.pageIndex}"
            TestData.page(listOf(seen("u1"))).copy(number = checkNotNull(request.pageIndex), totalPages = 4)
        }
        for ((mine, asked) in listOf(true to "getMeAuthenticationActivity", false to "getAuthenticationActivity")) {
            sent.clear()
            val page = fresh { AuthenticationActivityViewModel(mine, api, notifications) }
            page.initialize()
            page.loadPage(3)
            advanceUntilIdle()
            assertEquals<List<Any?>>(listOf("$asked 0", "$asked 2"), sent)
            assertEquals(listOf(3, 4, 1), listOf(page.currentPage, page.totalPages, page.activity.size))
        }
    }

    @Test
    fun `books Komga could not read, and the news, are shown, or that they couldn't be`() = runTest {
        start()
        var fails = false
        val books = server<KomgaBookApi> { _, args ->
            if (fails) error("no server")
            sent += args[0]
            TestData.page(listOf(TestData.book("broken"))).copy(totalPages = 2)
        }
        val analysis = fresh { MediaAnalysisViewModel(books, notifications) }
        analysis.initialize()
        advanceUntilIdle()
        assertEquals(listOf("broken") to 2, analysis.books.map { it.id.value } to analysis.totalPages)

        val news = server<KomgaAnnouncementsApi> { name, args ->
            if (fails) error("no server")
            if (name == "getAnnouncements") KomgaJsonFeed("1", "News", null, null, emptyList())
            else Unit.also { sent += args[0] }
        }
        val announcements = fresh { AnnouncementsViewModel(notifications, news) }
        advanceUntilIdle()
        assertEquals("News", assertIs<LoadState.Success<KomgaJsonFeed>>(announcements.state.value).value.title)
        announcements.markAsRead(KomgaAnnouncementId("a1"))
        advanceUntilIdle()
        assertEquals("[a1]", sent.last().toString().replace(Regex("KomgaAnnouncementId\\(value=(.*?)\\)"), "$1"))

        fails = true
        analysis.loadPage(2)
        announcements.load()
        advanceUntilIdle()
        assertIs<LoadState.Error>(analysis.state.value)
        assertIs<LoadState.Error>(announcements.state.value)
    }

    // ------------------------------------------------------------------------------------------- the app's own pages
    /** Every switch and choice of the reader's page, turned one by one: that setting is kept, and no other. */
    @Test
    fun `each choice on the reader's page is kept under its own name`() = runTest {
        start()
        val settings = Store<ImageReaderSettingsRepository>()
        var cleared = 0
        val covers = fake<MemoryCache> { method, _ ->
            if (method.name == "clear") cleared += 1
            null
        }
        val page = fresh {
            ImageReaderSettingsViewModel(settings.repo, notifications, null, null, null, null, null, covers, null)
        }
        page.initialize()
        val upsampling = page.availableUpsamplingModes.last()
        // the list is empty without the picture library, as here
        val kernel = ReduceKernel.LANCZOS2
        val choices = listOf<Triple<String, Any, () -> Unit>>(
            Triple("UpsamplingMode", upsampling) { page.onUpsamplingModeChange(upsampling) },
            Triple("DownsamplingKernel", kernel) { page.onDownsamplingKernelChange(kernel) },
            Triple("LinearLightDownsampling", true) { page.onLinearLightDownsamplingChange(true) },
            Triple("LoadThumbnailPreviews", true) { page.onLoadThumbnailsPreviewChange(true) },
            Triple("VolumeKeysNavigation", true) { page.onVolumeKeysNavigationChange(true) },
            Triple("SwipeToTurnPages", true) { page.onSwipeToTurnPagesChange(true) },
            Triple("ControlsByDoubleTap", true) { page.onControlsByDoubleTapChange(true) },
            Triple("PreloadDownloaded", true) { page.onPreloadDownloadedChange(true) },
        )
        for ((name, value, choose) in choices) {
            val before = settings.puts.size
            choose()
            advanceUntilIdle()
            assertEquals(listOf(name to value), settings.puts.drop(before))
        }
        val again = fresh {
            ImageReaderSettingsViewModel(settings.repo, notifications, null, null, null, null, null, covers, null)
        }
        again.initialize()
        assertEquals(upsampling to kernel, again.upsamplingMode.value to again.downsamplingKernel.value)
        assertTrue(again.swipeToTurnPages.value && again.controlsByDoubleTap.value && again.volumeKeysNavigation.value)
        page.onClearImageCache()
        assertEquals(1, cleared)
    }

    @Test
    fun `the chosen EPUB reader is kept`() = runTest {
        start()
        val settings = Store<EpubReaderSettingsRepository>()
        val page = fresh { EpubReaderSettingsViewModel(settings.repo) }
        page.initialize()
        for (type in EpubReaderType.entries) {
            page.onSelectedTypeChange(type)
            advanceUntilIdle()
            val again = fresh { EpubReaderSettingsViewModel(settings.repo) }
            again.initialize()
            assertEquals(type, again.selectedEpubReader.value)
        }
    }

    @Test
    fun `the log is shown by kind, in pages, and cleared`() = runTest {
        start()
        val log = MutableList(45) { OfflineLogEntry(message = "error $it", type = OfflineLogEntry.Type.ERROR) }
        log += OfflineLogEntry(message = "info", type = OfflineLogEntry.Type.INFO)
        val journal = server<LogJournalRepository> { name, args ->
            if (name == "deleteAll") return@server log.clear()
            val of = log.filter { it.type == args[0] }
            val (limit, offset) = args[1] as Int to (args[2] as Long).toInt()
            pageOf(of.drop(offset).take(limit), offset / limit, (of.size + limit - 1) / limit)
        }
        val page = OfflineLogsState(journal, this)
        page.initialize()
        page.onPageChange(3)
        advanceUntilIdle()
        assertEquals(listOf(3, 3, 5), listOf(page.pageNumber.value, page.totalPages.value, page.logs.value.size))
        page.onTabChange(OfflineLogsState.TaskTab.INFO)
        advanceUntilIdle()
        assertEquals(1 to listOf("info"), page.pageNumber.value to page.logs.value.map { it.message })
        page.onLogsDelete()
        advanceUntilIdle()
        assertEquals(emptyList(), page.logs.value)
    }

    private fun <T> pageOf(items: List<T>, number: Int, pages: Int): Page<T> =
        TestData.page(items).copy(number = number, totalPages = pages)
}
