// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import io.github.oshai.kotlinlogging.KotlinLogging
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteErrorCode
import org.sqlite.SQLiteException
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption
import java.sql.Connection
import java.sql.DriverManager
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.isDirectory
import kotlin.io.path.walk

private val logger = KotlinLogging.logger("snd.komelia.db.KomeliaDataCopy")

/** Why the old data couldn't be copied; [cause] has the technical words. */
class DataCopyException(val reason: Reason, cause: Throwable) : Exception(cause.message, cause) {
    enum class Reason { NO_SPACE, IN_USE, DAMAGED, NO_ACCESS, OTHER }
}

/**
 * The desktop app used the original Komelia's data folder before it had its own. On the first start with its own
 * folder the data is copied over; nothing in the old folder is changed or deleted.
 *
 * Everything is first made ready in [staging], inside the new folder. The settings database is moved out of there
 * last: until it is in place the copy hasn't happened, and the next start does it over.
 */
class KomeliaDataCopy(
    private val old: Path,
    private val new: Path,
    private val freeSpace: (Path) -> Long = { Files.getFileStore(it).usableSpace },
    /** Called with the addresses of the servers in the copied data, before the copy takes effect. */
    private val onServers: (List<String>) -> Unit = {},
) {
    private val staging = new.resolve("copying-from-komelia")

    /** Returns true when there was data to copy and it was copied. */
    fun run(): Boolean {
        if (new.resolve(APP_DB).exists() || !isOldDataThere()) return false
        return explainingFailures {
            new.createDirectories()
            // a second window opened at the same moment waits here, then finds the copy done
            lockFile { if (new.resolve(APP_DB).exists()) false else copy() }
        }
    }

    /** Clears what an unfinished copy left, for starting without the old data. */
    fun giveUp() {
        explainingFailures { clearUnfinishedCopy() }
    }

    private fun isOldDataThere() = old.resolve(APP_DB).exists() && old.toAbsolutePath() != new.toAbsolutePath()

    private fun copy(): Boolean {
        clearUnfinishedCopy()
        // not from an unfinished copy: never replaced
        if (new.resolve(OFFLINE_DB).exists()) return false
        try {
            if (!isKomalillyData()) return false
            staging.createDirectories()
            checkSpace()
            copyDatabase(APP_DB)
            val hasOffline = old.resolve(OFFLINE_DB).exists()
            if (hasOffline) copyDatabase(OFFLINE_DB)
            val copiedFolders = FOLDERS.filter { copyFolder(it) }
            pointToNewFolders(hasOffline, copiedFolders)
            if (hasOffline) tellServers()

            copiedFolders.forEach { moveFolder(it) }
            if (hasOffline) moveIntoPlace(OFFLINE_DB)
            moveIntoPlace(APP_DB)
        } catch (e: Throwable) {
            runCatching { clearUnfinishedCopy() }.onFailure { e.addSuppressed(it) }
            throw e
        }
        runCatching { staging.toFile().deleteRecursively() }
        logger.info { "copied the data in $old to $new" }
        return true
    }

    /** [staging] still there and no settings database: the copy was cut off. */
    private fun clearUnfinishedCopy() {
        if (!staging.exists() || new.resolve(APP_DB).exists()) return
        for (suffix in listOf("", "-wal", "-shm", "-journal")) new.resolve(OFFLINE_DB + suffix).deleteIfExists()
        // last: it is what marks the copy as unfinished
        if (!staging.toFile().deleteRecursively()) throw IOException("couldn't delete $staging")
    }

    /** The folder can also be the original Komelia's own, which is left to it. */
    private fun isKomalillyData(): Boolean = open(old.resolve(APP_DB), readOnly = true).use { db ->
        db.createStatement().use { statement ->
            val hasHistory = statement
                .executeQuery("SELECT 1 FROM sqlite_master WHERE name = 'flyway_schema_history'").use { it.next() }
            hasHistory && statement
                .executeQuery("SELECT 1 FROM flyway_schema_history WHERE script = '$FIRST_OWN_MIGRATION'")
                .use { it.next() }
        }
    }

    private fun checkSpace() {
        val needed = listOf(APP_DB, OFFLINE_DB).flatMap { listOf(it, "$it-wal") }
            .map { old.resolve(it) }.filter { it.exists() }.sumOf { it.fileSize() }
        if (freeSpace(new) < needed + SPARE_BYTES) throw NoSpaceException("$needed bytes to copy to $new")
    }

    /** A complete copy even while the old app has the database open, with what is still in its -wal file. */
    private fun copyDatabase(name: String) {
        val target = staging.resolve(name)
        open(old.resolve(name), readOnly = true).use { db ->
            db.prepareStatement("VACUUM INTO ?").use {
                it.setString(1, target.toAbsolutePath().toString())
                it.execute()
            }
        }
        open(target).use { db ->
            val result = db.createStatement().use { s ->
                s.executeQuery("PRAGMA quick_check(1)").use { if (it.next()) it.getString(1) else "no answer" }
            }
            if (result != "ok") throw DamagedException("$name: $result")
        }
    }

    /** Fonts and downloaded helper files: nice to have, the app works (or offers them again) without. */
    private fun copyFolder(name: String): Boolean {
        val source = old.resolve(name)
        val target = staging.resolve(name)
        return try {
            if (!source.isDirectory() || new.resolve(name).hasFiles()) return false
            val files = source.walk().toList()
            if (files.isEmpty()) return false
            if (freeSpace(new) < files.sumOf { it.fileSize() } + SPARE_BYTES) {
                throw NoSpaceException("no room for $source")
            }
            files.forEach {
                val to = target.resolve(source.relativize(it).toString())
                to.parent.createDirectories()
                Files.copy(it, to)
            }
            true
        } catch (e: IOException) {
            logger.warn(e) { "$source wasn't copied" }
            target.toFile().deleteRecursively()
            false
        }
    }

    private fun moveFolder(name: String) {
        // an empty one made by the app's start
        Files.move(staging.resolve(name), new.resolve(name), REPLACE_EXISTING)
    }

    private fun pointToNewFolders(hasOffline: Boolean, copiedFolders: List<String>) {
        if (FONTS in copiedFolders) open(staging.resolve(APP_DB)).use { db ->
            val newPath = "? || substr(path, length(?) + 1)"
            db.prepareStatement("UPDATE UserFonts SET path = $newPath WHERE substr(path, 1, length(?)) = ?").use {
                val from = old.resolve(FONTS).toString()
                it.setString(1, new.resolve(FONTS).toString())
                for (i in 2..4) it.setString(i, from)
                it.executeUpdate()
            }
        }
        // downloaded books stay where they are, and the app keeps using that folder; it is only left when empty
        val oldDownloads = old.resolve(DOWNLOADS)
        if (hasOffline && !oldDownloads.hasFiles()) open(staging.resolve(OFFLINE_DB)).use { db ->
            db.prepareStatement("UPDATE SETTINGS SET download_directory = ? WHERE download_directory = ?").use {
                it.setString(1, new.resolve(DOWNLOADS).toString())
                it.setString(2, oldDownloads.toString())
                it.executeUpdate()
            }
        }
    }

    private fun tellServers() {
        val urls = mutableListOf<String>()
        open(staging.resolve(OFFLINE_DB)).use { db -> urls += db.strings("SELECT url FROM OFFLINE_MEDIA_SERVER") }
        open(staging.resolve(APP_DB)).use { db -> urls += db.strings("SELECT serverUrl FROM AppSettings") }
        onServers(urls.filter { it.startsWith("http") }.distinct())
    }

    private fun moveIntoPlace(name: String) {
        val file = staging.resolve(name)
        FileChannel.open(file, StandardOpenOption.WRITE).use { it.force(true) }
        Files.move(file, new.resolve(name), ATOMIC_MOVE)
    }

    private fun <T> lockFile(action: () -> T): T {
        val file = new.resolve("copying.lock")
        return try {
            FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
                channel.lock().use { action() }
            }
        } finally {
            // in use by another window that waits: that one deletes it
            runCatching { file.deleteIfExists() }
        }
    }

    private fun open(file: Path, readOnly: Boolean = false): Connection {
        val config = SQLiteConfig().apply {
            setReadOnly(readOnly)
            busyTimeout = 5_000
        }
        return DriverManager.getConnection("jdbc:sqlite:$file", config.toProperties())
    }

    private fun Connection.strings(sql: String): List<String> = createStatement().use { statement ->
        statement.executeQuery(sql).use { rows ->
            buildList { while (rows.next()) rows.getString(1)?.let { add(it) } }
        }
    }

    private fun Path.hasFiles() = isDirectory() && walk().any()

    private fun <T> explainingFailures(action: () -> T): T = try {
        action()
    } catch (e: DataCopyException) {
        throw e
    } catch (e: Exception) {
        throw DataCopyException(reasonOf(e), e)
    }

    private fun reasonOf(e: Exception): DataCopyException.Reason = when (e) {
        is NoSpaceException -> DataCopyException.Reason.NO_SPACE
        is DamagedException -> DataCopyException.Reason.DAMAGED
        is SQLiteException -> when (e.resultCode.code and 0xff) {
            SQLiteErrorCode.SQLITE_FULL.code -> DataCopyException.Reason.NO_SPACE
            SQLiteErrorCode.SQLITE_BUSY.code, SQLiteErrorCode.SQLITE_LOCKED.code -> DataCopyException.Reason.IN_USE
            SQLiteErrorCode.SQLITE_CORRUPT.code, SQLiteErrorCode.SQLITE_NOTADB.code -> DataCopyException.Reason.DAMAGED
            SQLiteErrorCode.SQLITE_CANTOPEN.code, SQLiteErrorCode.SQLITE_READONLY.code,
            SQLiteErrorCode.SQLITE_PERM.code -> DataCopyException.Reason.NO_ACCESS
            else -> DataCopyException.Reason.OTHER
        }
        is java.nio.file.AccessDeniedException -> DataCopyException.Reason.NO_ACCESS
        // Windows says in words, not by its kind, that another program has the file open
        is java.nio.file.FileSystemException -> DataCopyException.Reason.IN_USE
        else -> DataCopyException.Reason.OTHER
    }

    private class NoSpaceException(message: String) : IOException(message)
    private class DamagedException(message: String) : IOException(message)

    private companion object {
        const val APP_DB = "komelia.sqlite"
        const val OFFLINE_DB = "offline.sqlite"
        const val FONTS = "fonts"
        const val DOWNLOADS = "offline_libraries"
        val FOLDERS = listOf(FONTS, "onnxruntime", "onnx", "mangajanai")
        const val FIRST_OWN_MIGRATION = "V14__browse_default_books.sql"
        const val SPARE_BYTES = 50L * 1024 * 1024
    }
}
