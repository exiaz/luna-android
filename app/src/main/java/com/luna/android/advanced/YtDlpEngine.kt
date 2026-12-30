package com.luna.android.advanced

import android.content.Context
import android.util.AtomicFile
import com.luna.android.R
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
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
                    val cachedEngine = appContext.noBackupFilesDir
                        .resolve(YoutubeDL.baseName).resolve(YoutubeDL.ytdlpDirName).resolve(YoutubeDL.ytdlpBin)
                    val hasCachedEngine = cachedEngine.isFile
                    YoutubeDL.getInstance().init(appContext)
                    FFmpeg.getInstance().init(appContext)
                    if (hasCachedEngine) refreshBundledEngine(cachedEngine)
                    initialized = true
                }
            }.onFailure { if (it is CancellationException) throw it }
        }
    }

    override suspend fun download(
        url: String,
        taskId: String,
        destDir: File,
        options: AdvancedOptions,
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
                val cookiesFile = options.cookieHeader?.takeIf { it.isNotBlank() }
                    ?.let { buildNetscapeCookiesFile(url, it) }
                    ?.let { contents ->
                        tempDir.mkdirs()
                        File(tempDir, "cookies.txt").apply { writeText(contents) }
                    }
                val request = YoutubeDLRequest(url)
                request.addCommands(ytDlpArguments(url, outputTemplate, options, cookiesFile?.absolutePath))
                request.addOption("-P", "home:${destDir.absolutePath}")
                request.addOption("-P", "temp:${tempDir.absolutePath}")
                val response = YoutubeDL.getInstance().execute(request, taskId) { percent, eta, _ ->
                    // The library calls back for every output line and reports -1 for lines that carry no
                    // progress; treating that as 0% would keep resetting the bar.
                    if (percent >= 0f) onProgress(percent.coerceIn(0f, 100f), eta.coerceAtLeast(0L))
                }
                val files = response.out.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .map(::File)
                    .filter { it.isFile && it.length() > 0L }
                    .toList()
                if (files.isEmpty()) {
                    val message = response.err.trim().takeLast(300).ifEmpty { "Download output is missing or empty" }
                    throw IOException(message)
                }
                val file = files.first()
                Result.success(AdvancedResult(file, file.nameWithoutExtension, files.drop(1)))
            } catch (error: CancellationException) {
                throw error
            } catch (_: YoutubeDL.CanceledException) {
                Result.failure(CancellationException("Cancelled"))
            } catch (error: YoutubeDLException) {
                val messageResId = advancedAccessErrorMessage(error.message)
                Result.failure(messageResId?.let { AdvancedAccessException(it, error) } ?: error)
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
        if (initialized) readEngineVersion() else null
    }

    private fun readEngineVersion(): String? = runCatching {
        YoutubeDL.getInstance().execute(YoutubeDLRequest(emptyList<String>()).addOption("--version"))
            .out.lineSequence().map(String::trim).firstOrNull { engineVersionPattern.matches(it) }
    }.getOrNull()

    private fun refreshBundledEngine(cachedEngine: File) {
        // Keep a manually updated engine when it is at least as recent as the bundled one.
        val cachedVersion = readEngineVersion() ?: return
        if (cachedVersion >= bundledEngineVersion) return

        val target = AtomicFile(cachedEngine)
        val output = target.startWrite()
        try {
            appContext.resources.openRawResource(R.raw.ytdlp).use { it.copyTo(output) }
            target.finishWrite(output)
        } catch (error: Exception) {
            target.failWrite(output)
            throw error
        }
    }

    private companion object {
        const val bundledEngineVersion = "2026.12.06"
        val engineVersionPattern = Regex("""\d{4}\.\d{2}\.\d{2}(?:\.\d+)?""")
        val initializationMutex = Mutex()

        @Volatile
        var initialized = false
    }
}
