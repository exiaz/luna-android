package com.luna.android.mornye

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MornyeEngineProvider {
    fun create(
        context: Context,
        onInboundLinkRequest: suspend (op: String, method: String, argsJson: String) -> Pair<Int, String> = { _, _, _ -> 404 to """{"error":"not_found"}""" },
    ): MornyeEngine = UnavailableMornyeEngine
}

private object UnavailableMornyeEngine : MornyeEngine {
    override val isSupported: Boolean = false
    override val engineState: StateFlow<MornyeEngineState> = MutableStateFlow(MornyeEngineState.UNAVAILABLE).asStateFlow()
    override val pendingVerification: StateFlow<MornyeVerificationChallenge?> = MutableStateFlow<MornyeVerificationChallenge?>(null).asStateFlow()

    override fun submitVerificationGrant(expectedState: String, grant: String?) = Unit

    private fun unsupported(): Nothing = error("Mornye engine is only available in the sideload build.")

    override suspend fun find(queryOrUrl: String) = MornyeFindResult("", emptyList(), "Mornye engine is unavailable in Play builds.")
    override suspend fun getInstalledExtensions() = Result.failure<List<MornyeExtension>>(IllegalStateException("Unavailable"))
    override suspend fun installExtensionFromFile(file: File) = Result.failure<MornyeExtension>(IllegalStateException("Unavailable"))
    override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override suspend fun removeExtension(extensionId: String) = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override suspend fun setProviderPriority(priorityIds: List<String>) = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override suspend fun setFallbackExtensionIds(allowedIds: List<String>) = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override suspend fun openRepository(registryUrl: String) = Result.failure<Pair<String, List<MornyeRepoExtension>>>(IllegalStateException("Unavailable"))
    override suspend fun installOrUpdateRepoExtension(extensionId: String, registryUrl: String, isUpdate: Boolean) = Result.failure<String>(IllegalStateException("Unavailable"))
    override suspend fun downloadTrack(
        track: MornyeTrack,
        options: MornyeDownloadOptions,
        itemId: String,
        stagingDir: File,
        priorityOrder: List<String>,
        fallbackDisabled: List<String>,
        onProgress: (MornyeProgressUpdate) -> Unit,
    ) = Result.failure<MornyeDownloadOutcome>(IllegalStateException("Unavailable"))
    override suspend fun cancelDownload(itemId: String) = Unit
    override suspend fun startLink(deviceName: String) = Result.failure<MornyeLinkStatus>(IllegalStateException("Unavailable"))
    override suspend fun stopLink() = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override suspend fun getLinkStatus() = Result.failure<MornyeLinkStatus>(IllegalStateException("Unavailable"))
    override suspend fun beginPairing() = Result.failure<MornyePairingInfo>(IllegalStateException("Unavailable"))
    override suspend fun endPairing() = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override suspend fun getLinkDevices() = Result.failure<List<MornyeLinkDevice>>(IllegalStateException("Unavailable"))
    override suspend fun revokeLinkDevice(deviceId: String) = Result.failure<Unit>(IllegalStateException("Unavailable"))
    override fun releaseIfIdle() = Unit
}
