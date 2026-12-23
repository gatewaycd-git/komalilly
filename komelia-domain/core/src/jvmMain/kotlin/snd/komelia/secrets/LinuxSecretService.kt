// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

import com.github.javakeyring.PasswordAccessException
import com.github.javakeyring.internal.KeyringBackend
import de.swiesend.secretservice.Item
import de.swiesend.secretservice.Prompt
import de.swiesend.secretservice.functional.Collection
import de.swiesend.secretservice.functional.SecretService
import de.swiesend.secretservice.functional.interfaces.CollectionInterface
import de.swiesend.secretservice.interfaces.Prompt.Completed
import org.freedesktop.dbus.DBusPath
import java.util.Optional
import kotlin.jvm.optionals.getOrNull

class LinuxSecretService : KeyringBackend, KnowsWhatIsStored {

    private val secretService = SecretService.create()
        .orElseThrow { RuntimeException("Failed to connect to secret service.") }
    private val collection: CollectionInterface = secretService.openSession()
        .flatMap { Collection.openDefault(Optional.of(it)) }
        .orElseThrow { RuntimeException("Failed to connect to secret service.") }

    override fun getPassword(service: String, account: String): String? {

        return collection.getItems(attributesFor(service, account))
            .getOrNull()?.firstOrNull()
            ?.let { path ->
                collection.getSecret(path).getOrNull()?.let {
                    if (it.isEmpty()) null
                    else String(it)
                }
            }
    }

    override fun setPassword(service: String, account: String, password: String) {
        val attributes = attributesFor(service, account)
        val label = "$service|$account"

        val objectPaths: List<String>? = collection.getItems(attributes).getOrNull()

        // fork (23 Dec): it only answers that it couldn't (locked, say), where the other systems' stores throw
        val isStored = if (objectPaths.isNullOrEmpty()) collection.createItem(label, password, attributes).isPresent
        else collection.updateItem(objectPaths.first(), label, password, attributes)
        if (!isStored) throw PasswordAccessException("the secret service didn't store it")
    }

    override fun deletePassword(service: String, account: String) {
        // fork (23 Dec): as above. While it's locked, "none" may only mean that it doesn't show any
        val items: List<String> = collection.getItems(attributesFor(service, account)).orElse(emptyList())
        if (collection.isLocked) throw PasswordAccessException("the secret service is locked")
        if (!items.all { deleteItem(it) }) throw PasswordAccessException("the secret service didn't delete it")
    }

    /**
     * fork (23 Dec): the library's own deleting first locks all of the user's passwords, so that the computer asks for
     * their password again; with that question closed, nothing was deleted. The app only deletes what it put there.
     */
    private fun deleteItem(path: String): Boolean {
        val service = secretService.service
        val question = Item(DBusPath(path), service).delete().getOrNull() ?: return false
        if (question.path == NO_QUESTION) return true
        val answer: Completed? = Prompt(service).await(question, secretService.timeout)
        return answer != null && !answer.dismissed
    }

    private fun attributesFor(service: String, account: String) = mapOf("service" to service, "account" to account)

    override fun close() {
        // its connection and session too
        secretService.close()
    }

    private companion object {
        /** What the store answers with when it has nothing to ask the user. */
        const val NO_QUESTION = "/"
    }
}
