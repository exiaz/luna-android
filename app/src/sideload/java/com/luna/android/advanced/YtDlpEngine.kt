package com.luna.android.advanced

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class YtDlpEngine(private val appContext: Context) : AdvancedEngine {
    override val isSupported = true

    override suspend fun prepare(): Result<Unit> = withContext(Dispatchers.IO) {
        initializationMutex.withLock {
            runCatching {
                if (!initialized) {
                    YoutubeDL.getInstance().init(appContext)
                    FFmpeg.getInstance().init(appContext)
                    initialized = true
                }
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    override suspend fun download(
        url: String,
        taskId: String,
        destDir: File,
        onProgress: (percent: Float, etaSeconds: Long) -> Unit,
    ): Result<AdvancedResult> {
        prepare().getOrElse { return Result.failure(it) }
        // Partial and fragment files live in a per-task folder so a cancel or failure leaves nothing behind.
        val tempDir = File(destDir, ".ytdlp-$taskId")
        return withContext(Dispatchers.IO) {
            try {
                destDir.mkdirs()
                if (!destDir.isDirectory) throw IOException("Could not create the download directory")

                // A relative template: an absolute one would make yt-dlp ignore the -P paths below.
                val outputTemplate = "%(title).80B [%(id)s].%(ext)s"
                val request = YoutubeDLRequest(url)
                request.addCommands(ytDlpArguments(url, outputTemplate))
                request.addOption("-P", "home:${destDir.absolutePath}")
                request.addOption("-P", "temp:${tempDir.absolutePath}")
                val response = YoutubeDL.getInstance().execute(request, taskId) { percent, eta, _ ->
                    // The library calls back for every output line and reports -1 for lines that carry no
                    // progress; treating that as 0% would keep resetting the bar.
                    if (percent >= 0f) onProgress(percent.coerceIn(0f, 100f), eta.coerceAtLeast(0L))
                }
                val file = response.out.lineSequence().lastOrNull { it.isNotBlank() }?.let(::File)
                if (file == null || !file.isFile || file.length() == 0L) {
                    val message = response.err.trim().takeLast(300).ifEmpty { "Download output is missing or empty" }
                    throw IOException(message)
                }
                Result.success(AdvancedResult(file, file.nameWithoutExtension))
            } catch (error: CancellationException) {
                throw error
            } catch (_: YoutubeDL.CanceledException) {
                Result.failure(CancellationException("Cancelled"))
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                runCatching { tempDir.deleteRecursively() }
            }
        }
    }

    override fun cancel(taskId: String): Boolean = YoutubeDL.getInstance().destroyProcessById(taskId)

    override suspend fun updateEngine(): Result<String> {
        prepare().getOrElse { return Result.failure(it) }
        return withContext(Dispatchers.IO) {
            runCatching {
                when (YoutubeDL.getInstance().updateYoutubeDL(appContext, YoutubeDL.UpdateChannel._STABLE)) {
                    YoutubeDL.UpdateStatus.DONE -> "Updated"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE, null -> "Already up to date"
                }
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    override suspend fun versionLabel(): String? = withContext(Dispatchers.IO) {
        if (initialized) {
            val ytDlp = YoutubeDL.getInstance()
            runCatching { ytDlp.versionName(appContext)?.takeIf { it.isNotBlank() } ?: ytDlp.version(appContext)?.takeIf { it.isNotBlank() } }
                .getOrNull()
                // Neither value is filled until the first update, so ask the binary itself.
                ?: runCatching {
                    ytDlp.execute(YoutubeDLRequest(emptyList<String>()).addOption("--version"))
                        .out.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
                }.getOrNull()
        } else {
            null
        }
    }

    private companion object {
        val initializationMutex = Mutex()

        @Volatile
        var initialized = false
    }
}
