// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import snd.komelia.settings.SecretsRepository

internal class SecretsInMemory : SecretsRepository {
    val others = mutableMapOf<String, String>()
    private val signIns = mutableMapOf<String, String>()
    override suspend fun getCookie(url: String) = signIns["cookie:$url"]
    override suspend fun setCookie(url: String, cookie: String) { signIns["cookie:$url"] = cookie }
    override suspend fun deleteCookie(url: String) { signIns.remove("cookie:$url") }
    override suspend fun getApiKey(url: String) = signIns["key:$url"]
    override suspend fun setApiKey(url: String, apiKey: String) { signIns["key:$url"] = apiKey }
    override suspend fun deleteApiKey(url: String) { signIns.remove("key:$url") }
    override suspend fun getSecret(name: String) = others[name]
    override suspend fun setSecret(name: String, value: String) { others[name] = value }
    override suspend fun deleteSecret(name: String) { others.remove(name) }
}
