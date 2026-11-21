// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.komga

import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.w3c.dom.Element
import org.w3c.dom.asList
import snd.komelia.ui.Theme

private const val DARK_THEME_CLASS = "theme--dark"
private const val LIGHT_THEME_CLASS = "theme--light"

fun Element.changeTheme(theme: Theme) {
    val (from, to) = when (theme.type) {
        Theme.ThemeType.DARK -> LIGHT_THEME_CLASS to DARK_THEME_CLASS
        Theme.ThemeType.LIGHT -> DARK_THEME_CLASS to LIGHT_THEME_CLASS
    }
    (this.getElementsByClassName(from).asList().toList() + this)
        .forEach { it.classList.replace(from, to) }
}

fun getCurrentTheme(): Theme {
    val localStorageSettings = localStorage.getItem("vuex") ?: return Theme.LIGHT
    val persistedState = Json.decodeFromString<JsonObject>(localStorageSettings)["persistedState"] as? JsonObject
    val komgaTheme = persistedState?.get("theme") as? JsonPrimitive

    return when (komgaTheme?.content) {
        "theme.dark" -> Theme.DARK
        "theme.system" -> {
            if (window.matchMedia("(prefers-color-scheme: dark)").matches) Theme.DARK
            else Theme.LIGHT

        }

        else -> Theme.LIGHT
    }
}