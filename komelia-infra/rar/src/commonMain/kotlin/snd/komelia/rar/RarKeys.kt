// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.rar

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

internal const val AES_BLOCK = 16

internal fun decrypt(key: ByteArray, iv: ByteArray, bytes: ByteArray): ByteArray =
    Cipher.getInstance("AES/CBC/NoPadding")
        .apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }
        .doFinal(bytes)

/** How RAR makes keys of a password. That is slow on purpose, so what was made is kept: files mostly share it. */
internal class RarKeys(password: String) {
    private val utf8 = password.toByteArray(Charsets.UTF_8)
    private val utf16 = password.toByteArray(Charsets.UTF_16LE)
    private val made4 = mutableMapOf<String, Key4>()
    private val made5 = mutableMapOf<String, Key5>()

    class Key4(val key: ByteArray, val iv: ByteArray)

    /** [check] tells a wrong password from a right one, when the file has it too. */
    class Key5(val key: ByteArray, val check: ByteArray)

    /**
     * RAR 2.9 to 4. RAR itself has a fault here with passwords of 28 characters and more, whose own bytes it changes on
     * the way: files with one of those don't open with it.
     */
    fun rar4(salt: ByteArray): Key4 = made4.getOrPut(salt.contentToString()) {
        val sha = MessageDigest.getInstance("SHA-1")
        val start = utf16 + salt
        val turn = start.copyOf(start.size + 3)
        val iv = ByteArray(AES_BLOCK)
        for (i in 0 until TURNS_4) {
            for (byte in 0..2) turn[start.size + byte] = (i shr 8 * byte).toByte()
            sha.update(turn)
            if (i % (TURNS_4 / AES_BLOCK) == 0) {
                iv[i / (TURNS_4 / AES_BLOCK)] = (sha.clone() as MessageDigest).digest().last()
            }
        }
        val digest = sha.digest()
        Key4(key = ByteArray(AES_BLOCK) { digest[it / 4 * 4 + 3 - it % 4] }, iv = iv)
    }

    /** RAR 5: PBKDF2 with SHA-256, going on 32 turns after the key for a value that shows whether it is right. */
    fun rar5(salt: ByteArray, turnsLog2: Int): Key5 = made5.getOrPut("$turnsLog2 ${salt.contentToString()}") {
        // an empty one is no key to Java, and zeros at the end change nothing
        val secret = if (utf8.isEmpty()) ByteArray(1) else utf8
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }
        var turn = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val sum = turn.copyOf()
        val go = { turns: Int ->
            repeat(turns) {
                turn = mac.doFinal(turn)
                for (i in sum.indices) sum[i] = sum[i] xor turn[i]
            }
        }
        go((1 shl turnsLog2) - 1)
        val key = sum.copyOf()
        go(2 * AES_BLOCK)
        val check = ByteArray(CHECK)
        for (i in sum.indices) check[i % CHECK] = check[i % CHECK] xor sum[i]
        Key5(key, check)
    }

    companion object {
        const val CHECK = 8
        const val MOST_TURNS_LOG2 = 24 // what RAR itself allows; more would only keep the device busy
        private const val TURNS_4 = 0x40000
    }
}
