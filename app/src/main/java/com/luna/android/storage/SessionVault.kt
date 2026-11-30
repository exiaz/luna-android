package com.luna.android.storage

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretBox {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

class KeystoreSecretBox : SecretBox {
    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        check(iv.size == IV_BYTES)
        return iv + cipher.doFinal(plain)
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size >= IV_BYTES + TAG_BITS / 8)
        val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey
            ?: error("Session key unavailable")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, blob, 0, IV_BYTES))
        return cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
    }

    private fun getOrCreateKey(): SecretKey = synchronized(keyLock) {
        keyStore().getKey(KEY_ALIAS, null) as? SecretKey
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
                init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .setUserAuthenticationRequired(false)
                        .build(),
                )
            }.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "luna_session_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        val keyLock = Any()
    }
}

class SessionVault(private val prefs: SharedPreferences, private val box: SecretBox) {
    @Synchronized
    fun save(host: String, cookie: String) {
        val blob = box.encrypt(cookie.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(host, Base64.getEncoder().encodeToString(blob)).apply()
    }

    @Synchronized
    fun load(host: String): String? {
        return try {
            val encoded = prefs.getString(host, null) ?: return null
            box.decrypt(Base64.getDecoder().decode(encoded)).toString(Charsets.UTF_8)
        } catch (_: javax.crypto.AEADBadTagException) {
            clear(host) // data is corrupt or the key changed: unrecoverable
            null
        } catch (_: IllegalArgumentException) {
            clear(host) // not valid base64 or too short
            null
        } catch (_: IllegalStateException) {
            clear(host) // key permanently missing
            null
        } catch (_: Exception) {
            null // transient Keystore failure: keep the entry and try again later
        }
    }

    @Synchronized
    fun clear(host: String) {
        prefs.edit().remove(host).apply()
    }

    fun has(host: String): Boolean = load(host) != null
}

fun isInstagramSession(cookie: String?): Boolean =
    cookie?.splitToSequence(';')?.any { pair ->
        val trimmed = pair.trim()
        trimmed.startsWith("sessionid=") &&
            trimmed.removePrefix("sessionid=").trim().removeSurrounding("\"").isNotBlank()
    } == true
