// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import com.juul.indexeddb.Database
import com.juul.indexeddb.VersionChangeTransaction
import com.juul.indexeddb.openDatabase

internal const val COLOR_CORRECTION_STORE = "bookColorCorrection"
internal const val COLOR_CURVES_STORE = "bookColorCurves"
internal const val COLOR_LEVELS_STORE = "bookColorLevels"

internal const val COLOR_CURVE_PRESETS = "colorCurvePresets"
internal const val COLOR_LEVELS_PRESETS = "colorLevelsPresets"

private const val CURRENT_VERSION = 2

suspend fun getIndexedDb() = openDatabase("Komelia", CURRENT_VERSION) { database, oldVersion, newVersion ->
    if (oldVersion < 1) version1Migrate(database)
}

private fun VersionChangeTransaction.version1Migrate(database: Database) {
    database.createObjectStore(COLOR_CORRECTION_STORE)
    database.createObjectStore(COLOR_CURVES_STORE)
    database.createObjectStore(COLOR_LEVELS_STORE)
    database.createObjectStore(COLOR_CURVE_PRESETS)
    database.createObjectStore(COLOR_LEVELS_PRESETS)
}