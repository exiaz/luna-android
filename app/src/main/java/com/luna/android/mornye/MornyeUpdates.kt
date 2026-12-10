package com.luna.android.mornye

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class LunaSideloadUpdate(val version: String, val apkUrl: String)

private val stableVersion = Regex("""\d{1,9}\.\d{1,9}\.\d{1,9}""")

internal fun isNewerStableVersion(candidate: String, installed: String): Boolean {
    if (!stableVersion.matches(candidate) || !stableVersion.matches(installed)) return false
    return candidate.split('.').zip(installed.split('.'))
        .map { (next, current) -> next.toInt().compareTo(current.toInt()) }
        .firstOrNull { it != 0 } == 1
}

internal fun parseLunaSideloadUpdate(release: JSONObject, installed: String): LunaSideloadUpdate? {
    if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
    val tag = release.optString("tag_name")
    val version = tag.removePrefix("v")
    if (!isNewerStableVersion(version, installed)) return null
    val name = "luna-sideloadRelease-$version.apk"
    val url = "https://github.com/exiaz/luna-android/releases/download/$tag/$name"
    val assets = release.getJSONArray("assets")
    for (index in 0 until assets.length()) {
        val asset = assets.optJSONObject(index) ?: continue
        if (asset.optString("name") == name && asset.optString("browser_download_url") == url) {
            return LunaSideloadUpdate(version, url)
        }
    }
    return null
}

internal suspend fun latestStableRelease(client: OkHttpClient, repo: String): JSONObject =
    withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub release check returned HTTP ${response.code}")
            JSONObject(response.body?.string() ?: throw IOException("Missing GitHub release response"))
        }
    }
