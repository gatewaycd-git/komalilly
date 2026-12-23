// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.migrations

import io.github.snd_r.komelia.db.sqlite.sqlite.generated.resources.Res
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class OfflineMigrations : MigrationResourcesProvider() {

    private val migrations = listOf(
        "V1__offline_mode.sql",
        "V2__prefer_local_content.sql",
        "V3__server_heartbeat.sql",
        "V4__check_outdated_downloads.sql",
        "V5__metadata_only_books.sql",
        "V6__wifi_only_downloads.sql",
        "V7__keep_next_downloaded.sql",
        "V8__keep_next_enabled.sql",
        "V9__prefer_local_content_default_on.sql",
        "V10__move_downloads_on_location_change.sql",
        "V11__unreachable_timeout_15s.sql",
        "V12__local_libraries.sql",
        "V13__komga_copy.sql",
        "V14__local_library_groups.sql",
        "V15__names_colours_saved_servers.sql",
        "V16__sync_dates_per_server.sql",
        "V17__plain_http_per_server.sql",
        "V18__indexes.sql",
        "V19__progress_on_komga.sql",
    )

    override suspend fun getMigration(name: String): ByteArray? {
        return try {
            Res.readBytes("files/migrations/offline/$name")
        } catch (ignored: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
    }

    override suspend fun getMigrations(): Map<String, ByteArray> {
        return migrations.associateWith { Res.readBytes("files/migrations/offline/$it") }
    }
}