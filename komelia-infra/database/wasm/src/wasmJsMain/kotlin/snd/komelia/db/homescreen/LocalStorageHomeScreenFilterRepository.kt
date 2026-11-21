// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.homescreen

import kotlinx.browser.localStorage
import org.w3c.dom.set
import snd.komelia.db.LocalStorageJson
import snd.komelia.homefilters.HomeScreenFilter

const val HOME_FILTERS_KEY = "homeFilters"

class LocalStorageHomeScreenFilterRepository {
    val json = LocalStorageJson.json

    fun getFilters(): List<HomeScreenFilter>? {
        return localStorage.getItem(HOME_FILTERS_KEY)
            ?.let { json.decodeFromString<List<HomeScreenFilter>>(it) }
    }

    fun putFilters(filters: List<HomeScreenFilter>) {
        localStorage[HOME_FILTERS_KEY] = json.encodeToString(filters)
    }
}