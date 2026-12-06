// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

/**
 * Counts data source switches; changes whenever pages switch data source (server, offline mode, or the downloads
 * shown while the server is down) or a server is signed in to or out of. Screens that cache their view model under a
 * fixed key (library, series, book, ...) include it in that key, so after a switch they build a fresh view model
 * instead of showing data from the old source.
 */
val LocalDataSourceKey = compositionLocalOf { 0 }

/**
 * fork: the counter for [LocalDataSourceKey]: one more each time the data source ([apis]) or the set of servers
 * signed in to ([signedIn]; null until it has been read) changes. Signing out of one server of several left Home and
 * Browse showing its books until the app restarted (5 Dec). Counting starts once both are known, so start-up itself
 * doesn't make every page load twice.
 */
fun dataSourceGenerations(apis: Flow<Any>, signedIn: Flow<Set<String>?>): Flow<Int> =
    combine(apis, signedIn.filterNotNull().distinctUntilChanged()) { api, servers -> api to servers }
        .withIndex()
        .map { it.index }
