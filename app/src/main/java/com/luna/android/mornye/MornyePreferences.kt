package com.luna.android.mornye

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

class MornyePreferences(private val prefs: SharedPreferences) {
    private val _providerOrder = MutableStateFlow(decodeList(prefs.getString("mornye_provider_order", null)))
    val providerOrder: StateFlow<List<String>> = _providerOrder.asStateFlow()

    private val _fallbackDisabled = MutableStateFlow(decodeList(prefs.getString("mornye_fallback_disabled", null)))
    val fallbackDisabled: StateFlow<List<String>> = _fallbackDisabled.asStateFlow()

    private val _qualityFallback = MutableStateFlow(prefs.getBoolean("mornye_quality_fallback", true))
    val qualityFallback: StateFlow<Boolean> = _qualityFallback.asStateFlow()

    private val _providerFallback = MutableStateFlow(prefs.getBoolean("mornye_provider_fallback", true))
    val providerFallback: StateFlow<Boolean> = _providerFallback.asStateFlow()

    private val _embedMetadata = MutableStateFlow(prefs.getBoolean("mornye_embed_metadata", true))
    val embedMetadata: StateFlow<Boolean> = _embedMetadata.asStateFlow()

    private val _embedLyrics = MutableStateFlow(prefs.getBoolean("mornye_embed_lyrics", true))
    val embedLyrics: StateFlow<Boolean> = _embedLyrics.asStateFlow()

    private val _defaultQuality = MutableStateFlow(prefs.getString("mornye_default_quality", null) ?: "HI_RES_LOSSLESS")
    val defaultQuality: StateFlow<String> = _defaultQuality.asStateFlow()

    private val _lastRepoUrl = MutableStateFlow(prefs.getString("mornye_last_repo_url", null) ?: "")
    val lastRepoUrl: StateFlow<String> = _lastRepoUrl.asStateFlow()

    private val _mornyeLinkEnabled = MutableStateFlow(prefs.getBoolean("mornye_link_enabled", false))
    val mornyeLinkEnabled: StateFlow<Boolean> = _mornyeLinkEnabled.asStateFlow()

    fun setProviderOrder(order: List<String>) {
        _providerOrder.value = order
        prefs.edit().putString("mornye_provider_order", encodeList(order)).apply()
    }

    fun setFallbackDisabled(disabled: List<String>) {
        _fallbackDisabled.value = disabled
        prefs.edit().putString("mornye_fallback_disabled", encodeList(disabled)).apply()
    }

    fun setQualityFallback(enabled: Boolean) {
        _qualityFallback.value = enabled
        prefs.edit().putBoolean("mornye_quality_fallback", enabled).apply()
    }

    fun setProviderFallback(enabled: Boolean) {
        _providerFallback.value = enabled
        prefs.edit().putBoolean("mornye_provider_fallback", enabled).apply()
    }

    fun setEmbedMetadata(enabled: Boolean) {
        _embedMetadata.value = enabled
        prefs.edit().putBoolean("mornye_embed_metadata", enabled).apply()
    }

    fun setEmbedLyrics(enabled: Boolean) {
        _embedLyrics.value = enabled
        prefs.edit().putBoolean("mornye_embed_lyrics", enabled).apply()
    }

    fun setDefaultQuality(quality: String) {
        _defaultQuality.value = quality
        prefs.edit().putString("mornye_default_quality", quality).apply()
    }

    fun setLastRepoUrl(url: String) {
        _lastRepoUrl.value = url
        prefs.edit().putString("mornye_last_repo_url", url).apply()
    }

    fun setMornyeLinkEnabled(enabled: Boolean) {
        _mornyeLinkEnabled.value = enabled
        prefs.edit().putBoolean("mornye_link_enabled", enabled).apply()
    }

    fun currentOptions(providerId: String = ""): MornyeDownloadOptions = MornyeDownloadOptions(
        providerId = providerId,
        quality = _defaultQuality.value,
        qualityFallback = _qualityFallback.value,
        providerFallback = _providerFallback.value,
        embedMetadata = _embedMetadata.value,
        embedLyrics = _embedLyrics.value,
    )

    private fun encodeList(items: List<String>): String = JSONArray(items).toString()

    private fun decodeList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }
}
