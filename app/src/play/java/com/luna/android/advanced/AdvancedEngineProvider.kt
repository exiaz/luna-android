package com.luna.android.advanced

import android.content.Context
import java.io.File

object AdvancedEngineProvider {
    @Suppress("UNUSED_PARAMETER")
    fun create(context: Context): AdvancedEngine = UnsupportedAdvancedEngine
}

private object UnsupportedAdvancedEngine : AdvancedEngine {
    override val isSupported = false

    override suspend fun prepare(): Result<Unit> = unsupported()

    override suspend fun download(
        url: String,
        taskId: String,
        destDir: File,
        options: AdvancedOptions,
        onProgress: (percent: Float, etaSeconds: Long) -> Unit,
    ): Result<AdvancedResult> = unsupported()

    override fun cancel(taskId: String): Boolean = false

    override suspend fun updateEngine(): Result<String> = unsupported()

    override suspend fun versionLabel(): String? = null

    private fun <T> unsupported(): Result<T> =
        Result.failure(UnsupportedOperationException("yt-dlp is not available in this build"))
}
