// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

/** The browser checks certificates itself and doesn't show them to the page. */
actual suspend fun readServerCertificate(host: String, port: Int): ServerCertificate? = null
