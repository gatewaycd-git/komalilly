// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview

import io.ktor.client.HttpClient
import io.ktor.client.request.request
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.request
import io.ktor.http.Headers
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.util.appendAll
import io.ktor.util.filter

fun interface RequestInterceptor {
    suspend fun run(request: ResourceRequest): ResourceLoadResult?
}

data class ResourceRequest(
    val url: Url,
    val method: HttpMethod,
    val requestHeaders: Headers
)

suspend fun HttpClient.runRequest(request: ResourceRequest): ResourceLoadResult {
    val response = this.request {
        method = request.method
        url(request.url)
        headers.appendAll(
            request.requestHeaders.filter { headerName, _ -> headerName.lowercase() != "origin" })
    }
    val contentType = response.contentType()?.let { "${it.contentType}/${it.contentSubtype}" }

    return ResourceLoadResult(
        data = response.bodyAsBytes(),
        contentType = contentType
    )
}