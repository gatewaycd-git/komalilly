// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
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
import javax.sql.DataSource


/**
 * fork: the offline database has one connection that writes, and whoever waits for it gives up after 30 s. One held
 * this long (in ms) is logged with the code that took it, so that the log names what everything else waited for.
 */
private const val HELD_TOO_LONG = 10_000L

class KomeliaDatabase(private val databaseDir: String) {
    val app: Database
    val offline: Database
    val offlineReadOnly: Database

    /** fork: books opened from other apps, kept apart from everything else; made when the first one is opened. */
    val openedFiles: Database by lazy {
        val config = SQLiteConfig().apply {
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            enforceForeignKeys(true)
            transactionMode = SQLiteConfig.TransactionMode.IMMEDIATE
            busyTimeout = 5_000
        }
        val datasource = HikariDataSource(
            HikariConfig().apply {
                // fork (19 Dec): Sturdy*: writes go on working after a full disk (see SturdyDataSource)
                dataSource = SturdyDataSource(
                    SQLiteDataSource(config).apply { url = "jdbc:sqlite:${databaseDir}/opened-files.sqlite" }
                )
                poolName = "DB opened files pool"
                maximumPoolSize = 1
            }
        )
        flywayMigrate(datasource, OfflineMigrations())
        Database.connect(datasource)
    }

    init {
        val appUrl = "jdbc:sqlite:${databaseDir}/komelia.sqlite"
        val appConfig = SQLiteConfig().apply {
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            enforceForeignKeys(true)
            busyTimeout = 5_000
        }
        appConfig.newConnectionConfig()
        val appDatasource = HikariDataSource(
            HikariConfig().apply {
                dataSource = SturdyDataSource(SQLiteDataSource(appConfig).apply { url = appUrl })
                poolName = "DB app pool"
                maximumPoolSize = 1
            }
        )

        val offlineUrl = "jdbc:sqlite:${databaseDir}/offline.sqlite"
        val offlineWriteConfig = SQLiteConfig().apply {
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            enforceForeignKeys(true)
            transactionMode= SQLiteConfig.TransactionMode.IMMEDIATE
            busyTimeout = 5_000
        }
        val offlineWriteDatasource = HikariDataSource(
            HikariConfig().apply {
                dataSource = SturdyDataSource(SQLiteDataSource(offlineWriteConfig).apply { url = offlineUrl })
                poolName = "DB offline pool"
                maximumPoolSize = 1
                leakDetectionThreshold = HELD_TOO_LONG
            }
        )

        val offlineReadOnlyConfig = SQLiteConfig().apply {
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            enforceForeignKeys(true)
            setReadOnly(true)
        }
        flywayMigrate(appDatasource, AppMigrations())
        flywayMigrate(offlineWriteDatasource, OfflineMigrations())

        // fork: kept connections: opening one for every lookup took most of its time
        val offlineReadOnlyDatasource = HikariDataSource(
            HikariConfig().apply {
                dataSource = SQLiteDataSource(offlineReadOnlyConfig).apply { url = offlineUrl }
                poolName = "DB offline read pool"
                maximumPoolSize = 4
                minimumIdle = 1
                isReadOnly = true
            }
        )

        app = Database.connect(appDatasource)
        offline = Database.connect(offlineWriteDatasource)
        offlineReadOnly = Database.connect(
            datasource = offlineReadOnlyDatasource,
            databaseConfig = DatabaseConfig { defaultReadOnly = true }
        )

        TransactionManager.defaultDatabase = app
    }

    private fun flywayMigrate(datasource: DataSource, resourcesProvider: MigrationResourcesProvider) {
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
}

/** fork (19 Dec): what runs around the migrations: for the app's database, [OldKomgaCache]. */
internal fun migrationCallbacks(provider: MigrationResourcesProvider): Array<Callback> =
    if (provider is AppMigrations) arrayOf(OldKomgaCache) else emptyArray()
