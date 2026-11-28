// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.serialization.json.Json

object LocalStorageJson {
    val json = Json {
        ignoreUnknownKeys = true
        // a stored choice that no longer exists reads as its default
        coerceInputValues = true
    }
}