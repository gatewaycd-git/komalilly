// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import java.lang.reflect.Proxy
import java.net.ConnectException

/** As this one, but whoever asks it about a book or series finds that the server is away. */
fun KomgaApi.withoutServer(): KomgaApi = object : KomgaApi by this {
    override val bookApi: KomgaBookApi = away()
    override val seriesApi: KomgaSeriesApi = away()
}

private inline fun <reified T> away(): T = Proxy.newProxyInstance(
    T::class.java.classLoader, arrayOf(T::class.java),
) { _, method, _ -> throw ConnectException("The server was asked: ${method.name}") } as T
