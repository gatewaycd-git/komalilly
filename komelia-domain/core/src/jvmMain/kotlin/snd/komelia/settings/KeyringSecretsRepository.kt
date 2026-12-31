// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import com.github.javakeyring.PasswordAccessException
import io.github.oshai.kotlinlogging.KotlinLogging
import snd.komelia.secrets.AppKeyring

private const val KEYRING_SERVICE_NAME = "komalilly"

/** The name the original Komelia uses, and earlier Komalilly versions did. */
private const val KOMELIA_SERVICE_NAME = "komelia"

class KeyringSecretsRepository(private val keyring: AppKeyring) : SecretsRepository {
    override val keepsSignIns: Boolean get() = keyring.isAvailable

    override suspend fun getCookie(url: String): String? {
        return try {
            keyring.getPassword(KEYRING_SERVICE_NAME, url)
        } catch (ignored: PasswordAccessException) {
            null
        }
    }

    override suspend fun setCookie(url: String, cookie: String) {
        keyring.setPassword(KEYRING_SERVICE_NAME, url, cookie)
    }

    override suspend fun deleteCookie(url: String) {
        keyring.deletePassword(KEYRING_SERVICE_NAME, url)
    }

    // fork (19 Dec): kept in the password store like a sign-in, under a name of its own. Komelia kept no key on the
    // desktop, though the sign-in form says it's kept: it had to be typed in again at every start
    override suspend fun getApiKey(url: String): String? =
        keyring.getPassword(KEYRING_SERVICE_NAME, API_KEY_PREFIX + url)

    override suspend fun setApiKey(url: String, apiKey: String) {
        keyring.setPassword(KEYRING_SERVICE_NAME, API_KEY_PREFIX + url, apiKey)
    }

    override suspend fun deleteApiKey(url: String) {
        keyring.deletePassword(KEYRING_SERVICE_NAME, API_KEY_PREFIX + url)
    }

    override suspend fun getSecret(name: String): String? {
        val first = read(SECRET_PREFIX + name) ?: return null
        val pieces = first.removePrefix(IN_PIECES).takeIf { it != first }?.toIntOrNull() ?: return first
        // one with a piece missing is none
        return (1..pieces).map { read(pieceName(name, it)) ?: return null }.joinToString("")
    }

    /**
     * fork (27 Dec): a long one in pieces: Windows keeps 1,280 characters at most under one name, and the session of a
     * sign-in service is longer. The pieces come first, so that one cut short is never taken for a whole one.
     */
    override suspend fun setSecret(name: String, value: String) {
        deletePieces(name)
        if (value.length <= PIECE && !value.startsWith(IN_PIECES)) {
            keyring.setPassword(KEYRING_SERVICE_NAME, SECRET_PREFIX + name, value)
            return
        }
        val pieces = value.chunked(PIECE)
        pieces.forEachIndexed { i, piece -> keyring.setPassword(KEYRING_SERVICE_NAME, pieceName(name, i + 1), piece) }
        keyring.setPassword(KEYRING_SERVICE_NAME, SECRET_PREFIX + name, IN_PIECES + pieces.size)
    }

    override suspend fun deleteSecret(name: String) {
        deletePieces(name)
        keyring.deletePassword(KEYRING_SERVICE_NAME, SECRET_PREFIX + name)
    }

    /** Every piece in a row, so that none is left behind, also of one that was cut short while it was written. */
    private fun deletePieces(name: String) {
        var i = 1
        while (read(pieceName(name, i)) != null) keyring.deletePassword(KEYRING_SERVICE_NAME, pieceName(name, i++))
    }

    private fun read(account: String): String? = try {
        keyring.getPassword(KEYRING_SERVICE_NAME, account)
    } catch (ignored: PasswordAccessException) {
        null
    }

    private fun pieceName(name: String, number: Int) = "$SECRET_PREFIX$name#$number"
}

private const val PIECE = 1000
private const val IN_PIECES = "in-pieces:"
private const val SECRET_PREFIX = "secret:"

/** As Android names them (AndroidSecretsRepository). */
private const val API_KEY_PREFIX = "apiKey:"

/**
 * Copies the sign-ins to [serverUrls], and the keys typed into Settings, from the name the app used before. The old
 * ones stay. One that can't be copied is left out: the app asks to sign in to that server again.
 */
fun copyKomeliaSignIns(
    serverUrls: List<String>,
    read: (service: String, account: String) -> String?,
    write: (service: String, account: String, password: String) -> Unit,
) {
    val addresses = serverUrls.flatMap { listOf(it, it.trimEnd('/'), it.trimEnd('/') + "/") }
    for (account in (addresses + (SECRET_PREFIX + COMICVINE_KEY)).distinct()) {
        try {
            if (read(KEYRING_SERVICE_NAME, account) != null) continue
            read(KOMELIA_SERVICE_NAME, account)?.let { write(KEYRING_SERVICE_NAME, account, it) }
        } catch (e: Exception) {
            logger.warn(e) { "a sign-in couldn't be copied" }
        }
    }
}

private val logger = KotlinLogging.logger("snd.komelia.settings.KeyringSecretsRepository")

/** FindDetails.COMICVINE_KEY, which not every build has. */
private const val COMICVINE_KEY = "find-details.comicvine-key"
