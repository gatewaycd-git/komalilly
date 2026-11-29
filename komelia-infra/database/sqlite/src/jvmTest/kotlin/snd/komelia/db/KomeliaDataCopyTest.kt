// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import snd.komelia.db.DataCopyException.Reason
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The desktop app's move to its own data folder: what is carried over, and what happens when that fails. */
class KomeliaDataCopyTest {
    private val temp: File = createTempDirectory("komalilly-data-copy").toFile()
    private val old = temp.resolve("Komelia/data")
    private val new = temp.resolve("Komalilly/data")
    private val open = mutableListOf<Connection>()
    private var servers = emptyList<String>()

    @AfterTest
    fun cleanup() {
        open.forEach { it.close() }
        temp.deleteRecursively()
        temp.deleteOnExit()
    }

    private fun connect(folder: File, name: String): Connection =
        DriverManager.getConnection("jdbc:sqlite:${folder.resolve(name)}").also { open += it }

    private fun Connection.run(sql: String) = createStatement().use { it.execute(sql) }
    private fun Connection.text(sql: String): String? =
        createStatement().use { s -> s.executeQuery(sql).use { if (it.next()) it.getString(1) else null } }

    /** The folder as the app leaves it; still open, with part of the data only in the -wal files. */
    private fun oldData(ownMigration: Boolean = true): Pair<Connection, Connection> {
        old.mkdirs()
        val app = connect(old, "komelia.sqlite")
        app.run("PRAGMA journal_mode=WAL")
        app.run("CREATE TABLE flyway_schema_history(script TEXT)")
        app.run("CREATE TABLE AppSettings(serverUrl TEXT)")
        app.run("CREATE TABLE UserFonts(name TEXT, path TEXT)")
        if (ownMigration) app.run("INSERT INTO flyway_schema_history VALUES ('V14__browse_default_books.sql')")
        app.run("INSERT INTO AppSettings VALUES ('http://10.0.0.5:25600')")
        app.run("INSERT INTO UserFonts VALUES ('Serif', '${old.resolve("fonts/serif.ttf")}')")
        val offline = connect(old, "offline.sqlite")
        offline.run("PRAGMA journal_mode=WAL")
        offline.run("CREATE TABLE SETTINGS(download_directory TEXT)")
        offline.run("CREATE TABLE OFFLINE_MEDIA_SERVER(url TEXT)")
        offline.run("INSERT INTO SETTINGS VALUES ('${old.resolve("offline_libraries")}')")
        offline.run("INSERT INTO OFFLINE_MEDIA_SERVER VALUES ('local://this-device'), ('https://komga.example')")
        return app to offline
    }

    private fun closeAll() {
        open.forEach { it.close() }
        open.clear()
    }

    private fun copier(free: Long = Long.MAX_VALUE) =
        KomeliaDataCopy(old.toPath(), new.toPath(), { free }, { servers = it })

    /** Reading a database makes an empty -wal and a -shm file beside it, which hold nothing. */
    private fun snapshot(folder: File) = folder.walk()
        .filter { it.isFile && !it.name.endsWith("-shm") && it.length() > 0 }
        .associate { it.name to it.readBytes().toList() }

    private fun assertCopied() {
        assertEquals("http://10.0.0.5:25600", connect(new, "komelia.sqlite").text("SELECT serverUrl FROM AppSettings"))
        assertEquals(
            new.resolve("offline_libraries").path,
            connect(new, "offline.sqlite").text("SELECT download_directory FROM SETTINGS")
        )
        assertFalse(new.resolve("copying-from-komelia").exists())
        assertFalse(new.resolve("copying.lock").exists())
    }

    private fun assertNothingLeft() {
        assertFalse(new.resolve("komelia.sqlite").exists())
        assertFalse(new.resolve("offline.sqlite").exists())
        assertFalse(new.resolve("copying-from-komelia").exists())
        assertFalse(new.resolve("copying.lock").exists())
    }

    @Test
    fun `copied, with the old folder left as it was`() {
        oldData()
        closeAll()
        val before = snapshot(old)
        assertTrue(copier().run())
        assertCopied()
        assertEquals(before, snapshot(old))
        assertEquals(setOf("https://komga.example", "http://10.0.0.5:25600"), servers.toSet())
    }

    @Test
    fun `while the old app is open, with what is still in its wal file`() {
        oldData()
        assertTrue(old.resolve("komelia.sqlite-wal").length() > 0)
        assertTrue(copier().run())
        assertCopied()
    }

    @Test
    fun `an old app that was killed left its wal file behind`() {
        oldData()
        // what a killed app leaves: the files without anything closing them
        val killed = temp.resolve("killed").also { it.mkdirs() }
        old.listFiles().orEmpty().filter { !it.name.endsWith("-shm") }.forEach { it.copyTo(killed.resolve(it.name)) }
        closeAll()
        old.deleteRecursively()
        killed.copyRecursively(old)
        assertTrue(copier().run())
        assertCopied()
    }

    @Test
    fun `done once`() {
        oldData()
        assertTrue(copier().run())
        val copied = connect(new, "komelia.sqlite")
        copied.run("UPDATE AppSettings SET serverUrl = 'http://changed'")
        assertFalse(copier().run())
        assertEquals("http://changed", copied.text("SELECT serverUrl FROM AppSettings"))
    }

    @Test
    fun `no old data, and the original Komelia's own data`() {
        assertFalse(copier().run())
        oldData(ownMigration = false)
        assertFalse(copier().run())
        assertNothingLeft()
    }

    @Test
    fun `downloaded books stay where they are and the app keeps using that folder`() {
        oldData()
        old.resolve("offline_libraries/Komga").mkdirs()
        old.resolve("offline_libraries/Komga/book.cbz").writeText("book")
        assertTrue(copier().run())
        assertEquals(
            old.resolve("offline_libraries").path,
            connect(new, "offline.sqlite").text("SELECT download_directory FROM SETTINGS")
        )
        assertTrue(old.resolve("offline_libraries/Komga/book.cbz").exists())
    }

    @Test
    fun `fonts and helper files come along`() {
        oldData()
        old.resolve("fonts").mkdirs()
        old.resolve("fonts/serif.ttf").writeText("font")
        old.resolve("onnxruntime/data").mkdirs()
        old.resolve("onnxruntime/data/runtime.dll").writeText("dll")
        new.resolve("onnxruntime").mkdirs() // made by the start of the app
        assertTrue(copier().run())
        assertCopied()
        assertEquals("font", new.resolve("fonts/serif.ttf").readText())
        assertEquals("dll", new.resolve("onnxruntime/data/runtime.dll").readText())
        assertEquals(
            new.resolve("fonts/serif.ttf").path,
            connect(new, "komelia.sqlite").text("SELECT path FROM UserFonts")
        )
    }

    @Test
    fun `a full disk is said, and trying again works once there is room`() {
        oldData()
        val error = assertFailsWith<DataCopyException> { copier(free = 1000).run() }
        assertEquals(Reason.NO_SPACE, error.reason)
        assertNothingLeft()
        assertTrue(copier().run())
        assertCopied()
    }

    @Test
    fun `no room for the helper files only leaves those out`() {
        oldData()
        old.resolve("onnxruntime").mkdirs()
        old.resolve("onnxruntime/runtime.dll").writeBytes(ByteArray(2_000_000))
        // room for the databases but not for the 2 MB
        assertTrue(copier(free = 50L * 1024 * 1024 + 1_000_000).run())
        assertCopied()
        assertFalse(new.resolve("onnxruntime/runtime.dll").exists())
    }

    @Test
    fun `cut off before anything was in place`() {
        oldData()
        new.resolve("copying-from-komelia").mkdirs()
        new.resolve("copying-from-komelia/komelia.sqlite").writeText("half of it")
        assertTrue(copier().run())
        assertCopied()
    }

    @Test
    fun `cut off between the two databases`() {
        oldData()
        new.resolve("copying-from-komelia").mkdirs()
        new.resolve("offline.sqlite").writeText("already in place")
        assertTrue(copier().run())
        assertCopied()
    }

    @Test
    fun `cut off while tidying up after the copy`() {
        oldData()
        assertTrue(copier().run())
        new.resolve("copying-from-komelia").mkdirs()
        assertFalse(copier().run())
        assertTrue(new.resolve("offline.sqlite").exists())
    }

    @Test
    fun `an offline database that isn't from a copy is never replaced`() {
        oldData()
        new.mkdirs()
        new.resolve("offline.sqlite").writeText("the user's")
        assertFalse(copier().run())
        assertEquals("the user's", new.resolve("offline.sqlite").readText())
    }

    @Test
    fun `damaged data`() {
        old.mkdirs()
        old.resolve("komelia.sqlite").writeText("this is not a database, ".repeat(500))
        assertEquals(Reason.DAMAGED, assertFailsWith<DataCopyException> { copier().run() }.reason)
        assertNothingLeft()
    }

    @Test
    fun `one damaged database leaves nothing half copied`() {
        oldData()
        closeAll()
        old.resolve("offline.sqlite").writeText("this is not a database, ".repeat(500))
        assertEquals(Reason.DAMAGED, assertFailsWith<DataCopyException> { copier().run() }.reason)
        assertNothingLeft()
    }

    @Test
    fun `old data locked by a program`() {
        val (app, _) = oldData()
        app.run("PRAGMA locking_mode=EXCLUSIVE")
        app.run("INSERT INTO AppSettings VALUES ('x')")
        assertEquals(Reason.IN_USE, assertFailsWith<DataCopyException> { copier().run() }.reason)
        assertNothingLeft()
    }

    @Test
    fun `a new folder that can't be made`() {
        oldData()
        new.parentFile.mkdirs()
        new.writeText("a file in its place")
        assertFailsWith<DataCopyException> { copier().run() }
        assertEquals("a file in its place", new.readText())
    }

    @Test
    fun `starting without the old data clears a half done copy`() {
        oldData()
        new.resolve("copying-from-komelia").mkdirs()
        new.resolve("offline.sqlite").writeText("half done")
        copier().giveUp()
        assertNothingLeft()
    }
}
