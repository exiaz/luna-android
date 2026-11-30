package com.luna.android.advanced

import java.io.File
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

data class AdvancedResult(val file: File, val title: String)

interface AdvancedEngine {
    val isSupported: Boolean
    suspend fun prepare(): Result<Unit>
    suspend fun download(
        url: String,
        taskId: String,
        destDir: File,
        onProgress: (percent: Float, etaSeconds: Long) -> Unit,
    ): Result<AdvancedResult>
    fun cancel(taskId: String): Boolean
    suspend fun updateEngine(): Result<String>
    suspend fun versionLabel(): String?
}

private val advancedHosts = setOf(
    "youtube.com", "youtu.be", "tiktok.com", "vm.tiktok.com", "vt.tiktok.com",
    "instagram.com", "x.com", "twitter.com", "facebook.com", "fb.watch", "vimeo.com",
    "twitch.tv", "clips.twitch.tv", "reddit.com", "v.redd.it", "dailymotion.com",
)

private val directExtensions = setOf(
    "mp4", "mkv", "webm", "mov", "m4v", "jpg", "jpeg", "png", "webp", "gif",
    "mp3", "m4a", "zip", "pdf", "bin", "iso", "apk",
)

fun shouldUseAdvanced(url: String): Boolean {
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return false
    }
    if (!uri.scheme.equals("http", ignoreCase = true) &&
        !uri.scheme.equals("https", ignoreCase = true)
    ) return false

    val host = uri.host?.lowercase(Locale.ROOT) ?: return false
    val normalizedHost = host.removePrefix("www.").removePrefix("m.")
        .removePrefix("mobile.").removePrefix("music.")
    val extension = uri.path.orEmpty().substringAfterLast('.', "").lowercase(Locale.ROOT)
    return extension !in directExtensions &&
        advancedHosts.any { normalizedHost == it || normalizedHost.endsWith(".$it") }
}

@Suppress("UNUSED_PARAMETER")
fun ytDlpArguments(url: String, outputTemplate: String): List<String> = listOf(
    // --print makes yt-dlp quiet, so progress needs --progress; --newline gives one update per line,
    // which is what the library's progress callback parses.
    "-f", "bv*+ba/b", "--merge-output-format", "mp4", "--no-playlist", "--no-mtime", "--progress", "--newline",
    "--restrict-filenames", "-o", outputTemplate, "--print", "after_move:filepath", "--no-simulate",
)
