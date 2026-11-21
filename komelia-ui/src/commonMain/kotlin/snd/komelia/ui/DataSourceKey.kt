// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import androidx.compose.runtime.compositionLocalOf

/**
 * Counts data source switches; changes whenever pages switch data source (server, offline mode, or the downloads
 * shown while the server is down). Screens that cache their view model under a fixed key (library, series, book,
 * ...) include it in that key, so after a switch they build a fresh view model instead of showing data from the old
 * source.
 */
val LocalDataSourceKey = compositionLocalOf { 0 }
