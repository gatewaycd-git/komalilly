// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_NAME = "komalilly.secrets"
private const val METHOD = "AES/GCM/NoPadding"
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private const val KEY_BITS = 256

/** Encrypts with a key in Android's Keystore, which the app can use but nobody can take out of the device. */
class KeystoreBox : SecretBox {
    override fun seal(text: String): String {
        val cipher = try {
            encrypting(key() ?: newKey())
        } catch (ignored: KeyPermanentlyInvalidatedException) {
            encrypting(newKey())
        } catch (ignored: UnrecoverableKeyException) {
            encrypting(newKey())
        }
        check(cipher.iv.size == IV_BYTES) { "Unexpected length: ${cipher.iv.size}" }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()), Base64.NO_WRAP)
    }

    override fun open(sealed: String): String = try {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val key = key()
        if (key == null || bytes.size <= IV_BYTES) throw LostKeyException()
        val cipher = Cipher.getInstance(METHOD)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw LostKeyException(e)
    } catch (e: UnrecoverableKeyException) {
        throw LostKeyException(e)
    } catch (e: AEADBadTagException) {
        throw LostKeyException(e)
    } catch (e: IllegalArgumentException) {
        throw LostKeyException(e)
    }

    private fun encrypting(key: SecretKey) = Cipher.getInstance(METHOD).apply { init(Cipher.ENCRYPT_MODE, key) }

    private fun key(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(KEY_NAME, null) as SecretKey?

    private fun newKey(): SecretKey {
        val use = KeyGenParameterSpec.Builder(KEY_NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(use) }.generateKey()
    }
}
