package com.luna.android.advanced

import com.luna.android.R
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

enum class AdvancedQuality(val label: String, val formatSelector: String, val audioOnly: Boolean, val outputFormat: String) {
    BEST("Best", "bv*+ba/b", false, "mp4"),
    P1080("1080p", "bv*[height<=1080]+ba/b[height<=1080]/b", false, "mp4"),
    P720("720p", "bv*[height<=720]+ba/b[height<=720]/b", false, "mp4"),
    AUDIO_M4A("M4A", "ba[ext=m4a]/ba/b", true, "m4a"),
    AUDIO_MP3("MP3", "ba/b", true, "mp3");

    companion object {
        fun fromName(raw: String?): AdvancedQuality = entries.firstOrNull { it.name == raw } ?: BEST
    }
}

data class AdvancedOptions(
    val quality: AdvancedQuality = AdvancedQuality.BEST,
    val allowPlaylist: Boolean = false,
    val cookieHeader: String? = null,
)

data class AdvancedResult(val file: File, val title: String, val extraFiles: List<File> = emptyList())

internal class AdvancedAccessException(val messageResId: Int, cause: Throwable) : IOException(cause)

internal fun advancedAccessErrorMessage(stderr: String?): Int? {
    val errors = stderr.orEmpty().lineSequence().map(String::trimStart).filter { it.startsWith("ERROR:") }.toList()
    return when {
        errors.any { it.contains("only works when logged-in", ignoreCase = true) || it.contains("HTTP Error 401:") } ->
            R.string.error_advanced_sign_in
        errors.any { it.contains("HTTP Error 403:") } -> R.string.error_advanced_access_denied
        else -> null
    }
}

interface AdvancedEngine {
    val isSupported: Boolean
    suspend fun prepare(): Result<Unit>
    suspend fun download(
        url: String,
        taskId: String,
        destDir: File,
        options: AdvancedOptions = AdvancedOptions(),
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
fun ytDlpArguments(
    url: String,
    outputTemplate: String,
    options: AdvancedOptions = AdvancedOptions(),
    cookiesFilePath: String? = null,
): List<String> = buildList {
    val quality = options.quality
    addAll(listOf("-f", quality.formatSelector))
    if (quality.audioOnly) {
        addAll(listOf("-x", "--audio-format", quality.outputFormat))
    } else {
        addAll(listOf("--merge-output-format", quality.outputFormat))
    }
    if (!options.allowPlaylist) add("--no-playlist")
    // --print makes yt-dlp quiet, so progress needs --progress and --newline for the library callback.
    addAll(listOf(
        "--no-mtime", "--progress", "--newline", "--restrict-filenames", "-o", outputTemplate,
        "--print", "after_move:filepath", "--no-simulate",
    ))
    if (!cookiesFilePath.isNullOrBlank()) addAll(listOf("--cookies", cookiesFilePath))
}

private val cookieNamePattern = Regex("[!#\$%&'*+.^_`|~0-9A-Za-z-]+")

fun buildNetscapeCookiesFile(url: String, cookieHeader: String): String? {
    if (cookieHeader.isBlank()) return null
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        return null
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    val domain = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
    if (domain.isBlank()) return null

    val lines = cookieHeader.split(';').mapNotNull { pair ->
        val separator = pair.indexOf('=')
        if (separator < 0) return@mapNotNull null
        val name = pair.substring(0, separator).trim(' ')
        val value = pair.substring(separator + 1).trim(' ')
        if (!cookieNamePattern.matches(name) || value.any { it.isISOControl() }) return@mapNotNull null
        ".$domain\tTRUE\t/\tTRUE\t0\t$name\t$value"
    }
    if (lines.isEmpty()) return null
    return lines.joinToString(separator = "\n", prefix = "# Netscape HTTP Cookie File\n", postfix = "\n")
}
