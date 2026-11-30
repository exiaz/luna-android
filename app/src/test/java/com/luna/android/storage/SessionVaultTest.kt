package com.luna.android.storage

import android.content.SharedPreferences
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionVaultTest {
    private val host = "instagram.com"
    private val cookie = "sessionid=fictional; ds_user_id=1"
    private val prefs = FakePreferences()
    private val vault = SessionVault(prefs, FakeSecretBox())

    @Test
    fun saveAndLoadRoundTrip() {
        vault.save(host, cookie)

        assertTrue(vault.has(host))
        assertEquals(cookie, vault.load(host))
        val blob = Base64.getDecoder().decode(prefs.getString(host, null)!!)
        assertFalse(blob.contentEquals(cookie.toByteArray()))
    }

    @Test
    fun missingHostReturnsNull() {
        assertNull(vault.load(host))
        assertFalse(vault.has(host))
    }

    @Test
    fun clearRemovesOnlyTheSelectedHost() {
        vault.save(host, cookie)
        vault.save("example.com", "a=b")

        vault.clear(host)

        assertNull(vault.load(host))
        assertFalse(prefs.contains(host))
        assertEquals("a=b", vault.load("example.com"))
    }

    @Test
    fun corruptDataIsCleared() {
        for (corrupt in listOf("!", Base64.getEncoder().encodeToString(byteArrayOf(0)))) {
            prefs.edit().putString(host, corrupt).apply()

            assertNull(vault.load(host))
            assertFalse(prefs.contains(host))
        }
    }

    @Test
    fun requiresAnExactNonEmptySessionIdPair() {
        val invalidCookies = listOf(
            null, "", "ds_user_id=1", "sessionid=", "sessionid=\"\"", "sessionid= ; a=b", "xsessionid=abc",
        )
        for (invalid in invalidCookies) {
            assertFalse(isInstagramSession(invalid))
        }
        assertTrue(isInstagramSession("a=b; sessionid=abc; c=d"))
    }

    private class FakeSecretBox : SecretBox {
        override fun encrypt(plain: ByteArray): ByteArray = byteArrayOf(1) + xor(plain)

        override fun decrypt(blob: ByteArray): ByteArray {
            require(blob.firstOrNull() == 1.toByte())
            return xor(blob.copyOfRange(1, blob.size))
        }

        private fun xor(bytes: ByteArray): ByteArray =
            ByteArray(bytes.size) { index -> (bytes[index].toInt() xor 0x5A).toByte() }
    }

    private class FakePreferences : SharedPreferences {
        private val values = mutableMapOf<String, String>()

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()
        override fun getString(key: String, defValue: String?): String? = values[key] ?: defValue
        override fun contains(key: String): Boolean = values.containsKey(key)
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            error("Unexpected string set read")
        override fun getInt(key: String, defValue: Int): Int = error("Unexpected int read")
        override fun getLong(key: String, defValue: Long): Long = error("Unexpected long read")
        override fun getFloat(key: String, defValue: Float): Float = error("Unexpected float read")
        override fun getBoolean(key: String, defValue: Boolean): Boolean = error("Unexpected boolean read")
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val changes = mutableMapOf<String, String?>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
                changes[key] = value
            }

            override fun remove(key: String): SharedPreferences.Editor = putString(key, null)
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

            override fun commit(): Boolean {
                if (clearAll) values.clear()
                for ((key, value) in changes) {
                    if (value == null) values.remove(key) else values[key] = value
                }
                changes.clear()
                clearAll = false
                return true
            }

            override fun apply() {
                commit()
            }

            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor =
                error("Unexpected string set write")
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = error("Unexpected int write")
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = error("Unexpected long write")
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = error("Unexpected float write")
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
                error("Unexpected boolean write")
        }
    }
}
