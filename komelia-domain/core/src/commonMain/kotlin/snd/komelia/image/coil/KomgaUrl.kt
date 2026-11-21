// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import io.ktor.http.URLBuilder

fun removeEmptyPathSegments(url: String): String {
    val builder = URLBuilder(url)
    builder.pathSegments = builder.pathSegments.filter { it.isNotBlank() }
    return builder.buildString()
}