package com.luna.android.engine

import java.io.IOException
import java.net.URLDecoder
import java.util.Base64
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
    val contentType: String? = null,
)

class HttpProbe(private val client: OkHttpClient) {
    suspend fun probe(url: String): ProbeResult = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        val head = runCatching {
            client.newCall(request.head().build()).useResponse { response ->
                val size = response.contentLength()
                if (response.isSuccessful && size > 0L && response.acceptsRanges()) {
                    response.toProbeResult(size, true)
                } else {
                    null
                }
            }
        }.getOrNull()
        if (head != null) return@withContext head

        client.newCall(request.get().header("Range", "bytes=0-0").build()).useResponse { response ->
            when (response.code) {
                206 -> {
                    val parsed = parseContentRange(response.header("Content-Range"))
                    val size = parsed
                        ?.takeIf { it.start == 0L && it.end == 0L && it.total != null && it.total > 0L }
                        ?.total
                        ?: throw IOException("Invalid probe Content-Range")
                    response.toProbeResult(size, true)
                }
                200 -> {
                    val size = response.contentLength()
                    response.toProbeResult(size, size > 0L && response.acceptsRanges())
                }
                416 -> {
                    val rawRange = response.header("Content-Range")?.trim().orEmpty()
                    val normalized = rawRange.removePrefixIgnoreCase("bytes").trim()
                    if (normalized == "*/0") {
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
        header("Content-Disposition")?.let(::dispositionFileName), header("Content-Type"),
    )

    private fun dispositionFileName(disposition: String): String? {
        val encoded = EXTENDED_FILE_NAME.find(disposition)?.groupValues?.get(1)?.trim()
        val decoded = encoded?.let {
            runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrNull()
        }
        if (!decoded.isNullOrBlank()) return decoded
        val raw = FILE_NAME.find(disposition)?.let {
            it.groups[1]?.value ?: it.groups[2]?.value?.trim()
        } ?: return null
        val mimeDecoded = decodeMimeWords(raw)
        return runCatching { URLDecoder.decode(mimeDecoded.replace("+", "%2B"), "UTF-8") }
            .getOrDefault(mimeDecoded)
            .takeIf(String::isNotBlank)
    }

    private fun decodeMimeWords(input: String): String =
        MIME_WORD_REGEX.replace(input) { match ->
            runCatching {
                val charsetName = match.groupValues[1]
                val encoding = match.groupValues[2].uppercase()
                val text = match.groupValues[3]
                val bytes = when (encoding) {
                    "B" -> Base64.getDecoder().decode(text)
                    "Q" -> decodeQuotedPrintable(text)
                    else -> return@replace match.value
                }
                String(bytes, charset(charsetName))
            }.getOrDefault(match.value)
        }

    private fun decodeQuotedPrintable(encoded: String): ByteArray {
        val out = ArrayList<Byte>(encoded.length)
        var i = 0
        while (i < encoded.length) {
            val ch = encoded[i]
            when {
                ch == '=' && i + 2 < encoded.length -> {
                    val hex = encoded.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        out.add(hex.toByte())
                        i += 3
                    } else {
                        out.add(ch.code.toByte())
                        i++
                    }
                }
                ch == '_' -> {
                    out.add(' '.code.toByte())
                    i++
                }
                else -> {
                    out.add(ch.code.toByte())
                    i++
                }
            }
        }
        return out.toByteArray()
    }

    private companion object {
        val EXTENDED_FILE_NAME = Regex("""(?:^|;)\s*filename\*\s*=\s*UTF-8'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
        val FILE_NAME = Regex("""(?:^|;)\s*filename\s*=\s*(?:"([^"]*)"|([^;]+))""", RegexOption.IGNORE_CASE)
        val MIME_WORD_REGEX = Regex("""=\?([^?]+)\?([BQ])\?([^?]+)\?=""", RegexOption.IGNORE_CASE)
    }
}

internal data class ParsedContentRange(
    val start: Long,
    val end: Long,
    val total: Long?,
)

internal fun parseContentRange(header: String?): ParsedContentRange? {
    val trimmed = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val body = trimmed.removePrefixIgnoreCase("bytes").trim()
    val slashIdx = body.indexOf('/')
    if (slashIdx <= 0 || slashIdx != body.lastIndexOf('/')) return null
    val rangePart = body.substring(0, slashIdx).trim()
    val totalPart = body.substring(slashIdx + 1).trim()
    val dashIdx = rangePart.indexOf('-')
    if (dashIdx <= 0 || dashIdx != rangePart.lastIndexOf('-')) return null
    val start = rangePart.substring(0, dashIdx).trim().toLongOrNull() ?: return null
    val end = rangePart.substring(dashIdx + 1).trim().toLongOrNull() ?: return null
    if (start < 0L || end < start) return null
    val total = if (totalPart == "*") {
        null
    } else {
        val parsedTotal = totalPart.toLongOrNull() ?: return null
        if (parsedTotal <= 0L || end >= parsedTotal) return null
        parsedTotal
    }
    return ParsedContentRange(start = start, end = end, total = total)
}

private fun String.removePrefixIgnoreCase(prefix: String): String =
    if (startsWith(prefix, ignoreCase = true) && (length == prefix.length || this[prefix.length].isWhitespace())) {
        substring(prefix.length)
    } else {
        this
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
