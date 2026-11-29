package com.luna.android.engine

import java.io.IOException
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class ProbeResult(
    val finalUrl: String,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val etag: String?,
    val lastModified: String?,
    val suggestedFileName: String?,
)

class HttpProbe(private val client: OkHttpClient) {
    suspend fun probe(url: String): ProbeResult = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        val head = client.newCall(request.head().build()).useResponse { response ->
            val size = response.contentLength()
            if (response.isSuccessful && size > 0L && response.acceptsRanges()) {
                response.toProbeResult(size, true)
            } else {
                null
            }
        }
        if (head != null) return@withContext head

        client.newCall(request.get().header("Range", "bytes=0-0").build()).useResponse { response ->
            when (response.code) {
                206 -> {
                    val size = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty())
                        ?.takeIf { it.groupValues[1] == "0" && it.groupValues[2] == "0" }
                        ?.groupValues?.get(3)?.toLongOrNull()?.takeIf { it > 0L }
                        ?: throw IOException("Invalid probe Content-Range")
                    response.toProbeResult(size, true)
                }
                200 -> {
                    val size = response.contentLength()
                    response.toProbeResult(size, size > 0L && response.acceptsRanges())
                }
                416 -> {
                    if (response.header("Content-Range").equals("bytes */0", ignoreCase = true)) {
                        response.toProbeResult(0L, false)
                    } else {
                        throw IOException("HTTP ${response.code} while probing download")
                    }
                }
                else -> throw IOException("HTTP ${response.code} while probing download")
            }
        }
    }

    private fun Response.contentLength(): Long =
        header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0L } ?: -1L

    private fun Response.acceptsRanges(): Boolean =
        header("Accept-Ranges").equals("bytes", ignoreCase = true)

    private fun Response.toProbeResult(size: Long, supportsRange: Boolean) = ProbeResult(
        request.url.toString(), size, supportsRange, header("ETag"), header("Last-Modified"),
        header("Content-Disposition")?.let(::dispositionFileName),
    )

    private fun dispositionFileName(disposition: String): String? {
        val encoded = EXTENDED_FILE_NAME.find(disposition)?.groupValues?.get(1)?.trim()
        val decoded = encoded?.let {
            runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrNull()
        }
        return decoded?.takeIf(String::isNotBlank) ?: FILE_NAME.find(disposition)?.let {
            it.groups[1]?.value ?: it.groups[2]?.value?.trim()
        }
    }

    private companion object {
        val EXTENDED_FILE_NAME = Regex("""(?:^|;)\s*filename\*\s*=\s*UTF-8'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
        val FILE_NAME = Regex("""(?:^|;)\s*filename\s*=\s*(?:"([^"]*)"|([^;]+))""", RegexOption.IGNORE_CASE)
    }
}

internal val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

internal suspend fun <T> Call.useResponse(block: suspend (Response) -> T): T = coroutineScope {
    val cancelOnExit = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            this@useResponse.cancel()
        }
    }
    try {
        execute().use { block(it) }
    } finally {
        cancelOnExit.cancel()
    }
}
