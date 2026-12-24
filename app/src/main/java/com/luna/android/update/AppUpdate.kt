package com.luna.android.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.luna.android.BuildConfig
import com.luna.android.R
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class AppUpdate(val version: String, val apkUrl: String)

private val stableVersion = Regex("""\d{1,9}\.\d{1,9}\.\d{1,9}""")

internal fun isNewerStableVersion(candidate: String, installed: String): Boolean {
    if (!stableVersion.matches(candidate) || !stableVersion.matches(installed)) return false
    return candidate.split('.').zip(installed.split('.'))
        .map { (next, current) -> next.toInt().compareTo(current.toInt()) }
        .firstOrNull { it != 0 } == 1
}

/** Null when [installed] is current. Throws when a newer release has no official APK, so that is not shown as up to date. */
internal fun parseAppUpdate(release: JSONObject, installed: String): AppUpdate? {
    if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
    val tag = release.optString("tag_name")
    val version = tag.removePrefix("v")
    if (!isNewerStableVersion(version, installed)) return null
    val name = "luna-release-$version.apk"
    val url = "https://github.com/exiaz/luna-android/releases/download/$tag/$name"
    val assets = release.getJSONArray("assets")
    for (index in 0 until assets.length()) {
        val asset = assets.optJSONObject(index) ?: continue
        if (asset.optString("name") == name && asset.optString("browser_download_url") == url) {
            return AppUpdate(version, url)
        }
    }
    throw IOException("Release $tag has no official APK")
}

private suspend fun fetchAppUpdate(client: OkHttpClient, installed: String): AppUpdate? =
    withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/exiaz/luna-android/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub release check returned HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("Missing GitHub release response")
            parseAppUpdate(JSONObject(body), installed)
        }
    }

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState
    data object Failed : UpdateState
}

@Composable
fun AppUpdateRow(client: OkHttpClient) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var browserMissing by remember { mutableStateOf(false) }
    val current = state

    fun check() {
        state = UpdateState.Checking
        browserMissing = false
        scope.launch {
            state = try {
                val update = fetchAppUpdate(client, BuildConfig.VERSION_NAME.substringBefore('-'))
                if (update != null) UpdateState.Available(update) else UpdateState.UpToDate
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                UpdateState.Failed
            }
        }
    }

    fun openDownload(update: AppUpdate) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)))
        } catch (_: ActivityNotFoundException) {
            browserMissing = true
        }
    }

    LunaCard(modifier = Modifier.fillMaxWidth()) {
        val status = when {
            browserMissing -> stringResource(R.string.app_update_no_browser)
            current == UpdateState.UpToDate -> stringResource(R.string.app_update_latest)
            current is UpdateState.Available -> stringResource(R.string.app_update_available, current.update.version)
            current == UpdateState.Failed -> stringResource(R.string.app_update_failed)
            else -> null
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_update_title), style = LunaTypography.CardTitle, color = colors.text)
                if (status != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(status, style = LunaTypography.Meta, color = colors.muted)
                }
            }
            TextButton(
                enabled = current != UpdateState.Checking,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = { if (current is UpdateState.Available) openDownload(current.update) else check() },
            ) {
                Text(
                    stringResource(
                        when (current) {
                            UpdateState.Checking -> R.string.app_update_checking
                            is UpdateState.Available -> R.string.app_update_download
                            else -> R.string.app_update_check
                        },
                    ),
                    color = colors.accent,
                )
            }
        }
    }
}
