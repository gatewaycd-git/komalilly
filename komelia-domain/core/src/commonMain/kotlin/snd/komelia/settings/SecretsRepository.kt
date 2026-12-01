// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings


interface SecretsRepository {
    /** fork: false: there is nowhere to keep sign-ins, they last until the app is closed (Linux without a keyring). */
    val keepsSignIns: Boolean get() = true

    suspend fun getCookie(url: String): String?

    suspend fun setCookie(url: String, cookie: String)

    suspend fun deleteCookie(url: String)

    suspend fun getApiKey(url: String): String?
    suspend fun setApiKey(url: String, apiKey: String)
    suspend fun deleteApiKey(url: String)

    /**
     * fork: other secrets by name, such as the ComicVine key for Find details. Kept where the sign-in cookie is:
     * the app's private storage on Android, the system keyring on desktop. Not kept on the web app.
     */
    suspend fun getSecret(name: String): String?
    suspend fun setSecret(name: String, value: String)
    suspend fun deleteSecret(name: String)

}