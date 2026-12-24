// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.github.oshai.kotlinlogging.KotlinLogging
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.callback.Callback
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import snd.komelia.db.migrations.AppMigrations
import snd.komelia.db.migrations.OldKomgaCache
import snd.komelia.db.migrations.MigrationResourcesProvider
import snd.komelia.db.migrations.OfflineMigrations
import snd.komelia.isDamagedData
import java.io.File
import java.io.IOException
import javax.sql.DataSource


private val logger = KotlinLogging.logger {}

/**
 * fork: the offline database has one connection that writes, and whoever waits for it gives up after 30 s. One held
 * this long (in ms) is logged with the code that took it, so that the log names what everything else waited for.
 */
private const val HELD_TOO_LONG = 10_000L

/**
 * The app's databases. fork (19 Dec, integration-test review): a damaged one ends the start with
 * [DamagedDatabaseException] (whatever was opened before it closed again), and so does one found damaged while the app
 * was in use (see [DamageNotes]); the app offers to repair it ([DatabaseRepair]). The database of books opened from
 * other apps is repaired without asking, as it is opened only when one is: what was done goes to [onRepaired].
 */
class KomeliaDatabase(
    private val databaseDir: String,
    private val onRepaired: (RepairReport) -> Unit = {},
) : AutoCloseable {
    val app: Database
    val offline: Database
    val offlineReadOnly: Database

    /** fork (19 Dec): the pools opened, closed again when the start fails part way or the databases are closed. */
    private val pools = mutableListOf<HikariDataSource>()

    /** fork: books opened from other apps, kept apart from everything else; made when the first one is opened. */
    val openedFiles: Database by lazy {
        try {
            openOpenedFiles()
        } catch (e: DamagedDatabaseException) {
            // fork (19 Dec): a place in a book opened from another app is all it holds: repaired straight away
            logger.warn(e) { "the database of books opened from other apps is damaged: repaired" }
            onRepaired(DatabaseRepair(File(databaseDir)).repair(StoredData.OPENED_FILES))
            openOpenedFiles()
        }
    }

    private fun openOpenedFiles(): Database = opening(StoredData.OPENED_FILES) { file ->
        val config = SQLiteConfig().apply {
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            enforceForeignKeys(true)
            transactionMode = SQLiteConfig.TransactionMode.IMMEDIATE
            busyTimeout = 5_000
        }
        val datasource = pool(
            HikariConfig().apply {
                // fork (19 Dec): Sturdy*: writes go on working after a full disk (see SturdyDataSource)
                dataSource = SturdyDataSource(SQLiteDataSource(config).apply { url = "jdbc:sqlite:${file.path}" })
                poolName = "DB opened files pool"
                maximumPoolSize = 1
            }
        )
        migrate(datasource, OfflineMigrations())
        Database.connect(datasource).also { DamageNotes.register(it, file) }
    }

    init {
        try {
            app = opening(StoredData.APP) { file ->
                val appConfig = SQLiteConfig().apply {
                    setJournalMode(SQLiteConfig.JournalMode.WAL)
                    enforceForeignKeys(true)
                    busyTimeout = 5_000
                }
                val appDatasource = pool(
                    HikariConfig().apply {
                        dataSource =
                            SturdyDataSource(SQLiteDataSource(appConfig).apply { url = "jdbc:sqlite:${file.path}" })
                        poolName = "DB app pool"
                        maximumPoolSize = 1
                    }
                )
                migrate(appDatasource, AppMigrations())
                Database.connect(appDatasource).also { DamageNotes.register(it, file) }
            }

            val offlineDatabases = opening(StoredData.OFFLINE) { file ->
                val offlineUrl = "jdbc:sqlite:${file.path}"
                val offlineWriteConfig = SQLiteConfig().apply {
                    setJournalMode(SQLiteConfig.JournalMode.WAL)
                    enforceForeignKeys(true)
                    transactionMode = SQLiteConfig.TransactionMode.IMMEDIATE
                    busyTimeout = 5_000
                }
                val offlineWriteDatasource = pool(
                    HikariConfig().apply {
                        dataSource = SturdyDataSource(SQLiteDataSource(offlineWriteConfig).apply { url = offlineUrl })
                        poolName = "DB offline pool"
                        maximumPoolSize = 1
                        leakDetectionThreshold = HELD_TOO_LONG
                    }
                )
                migrate(offlineWriteDatasource, OfflineMigrations())

                val offlineReadOnlyConfig = SQLiteConfig().apply {
                    setJournalMode(SQLiteConfig.JournalMode.WAL)
                    enforceForeignKeys(true)
                    setReadOnly(true)
                }
                // fork: kept connections: opening one for every lookup took most of its time
                val offlineReadOnlyDatasource = pool(
                    HikariConfig().apply {
                        dataSource =
                            SturdyDataSource(SQLiteDataSource(offlineReadOnlyConfig).apply { url = offlineUrl })
                        poolName = "DB offline read pool"
                        maximumPoolSize = 4
                        minimumIdle = 1
                        isReadOnly = true
                    }
                )
                val write = Database.connect(offlineWriteDatasource)
                val read = Database.connect(
                    datasource = offlineReadOnlyDatasource,
                    databaseConfig = DatabaseConfig { defaultReadOnly = true }
                )
                DamageNotes.register(write, file)
                DamageNotes.register(read, file)
                write to read
            }
            offline = offlineDatabases.first
            offlineReadOnly = offlineDatabases.second
        } catch (e: Throwable) {
            close()
            throw e
        }

        TransactionManager.defaultDatabase = app
    }

    private fun pool(config: HikariConfig): HikariDataSource = HikariDataSource(config).also { pools += it }

    /**
     * fork (19 Dec): opens one of the databases, or says it is damaged: when SQLite says so, or when it was found
     * damaged while the app was in use. Whatever this one opened is closed again then.
     */
    private fun <T> opening(data: StoredData, open: (File) -> T): T {
        val file = File(databaseDir, data.fileName)
        // fork (23 Dec): before anything opens it: SQLite makes an empty one where none is
        try {
            DatabaseRepair(File(databaseDir)).finishRepair(data)
        } catch (e: IOException) {
            logger.warn(e) { "a repair of ${data.fileName} that stopped couldn't be finished" }
            throw DamagedDatabaseException(data, file, noticedWhileRunning = false, cause = e)
        }
        if (DamageNotes.isNoted(file)) throw DamagedDatabaseException(data, file, noticedWhileRunning = true)
        val before = pools.size
        try {
            return open(file)
        } catch (e: Exception) {
            val opened = pools.subList(before, pools.size)
            opened.forEach { runCatching { it.close() } }
            opened.clear()
            if (isDamagedData(e)) throw DamagedDatabaseException(data, file, noticedWhileRunning = false, cause = e)
            throw e
        }
    }

    /** Closes every database; the app does so only when its start failed part way. */
    override fun close() {
        pools.forEach { runCatching { it.close() } }
        pools.clear()
    }
}

/** Brings a database up to the app's version: an empty one is made whole. */
internal fun migrate(datasource: DataSource, resourcesProvider: MigrationResourcesProvider) {
    Flyway(
        Flyway.configure()
            .loggers("slf4j")
            .dataSource(datasource)
            .resourceProvider(resourcesProvider)
            .javaMigrationClassProvider(resourcesProvider)
            // fork (19 Dec): an old database's Komga cache emptied before V12 drops it (see OldKomgaCache)
            .callbacks(*migrationCallbacks(resourcesProvider))
    ).migrate()
}

/** fork (19 Dec): what runs around the migrations: for the app's database, [OldKomgaCache]. */
internal fun migrationCallbacks(provider: MigrationResourcesProvider): Array<Callback> =
    if (provider is AppMigrations) arrayOf(OldKomgaCache) else emptyArray()
