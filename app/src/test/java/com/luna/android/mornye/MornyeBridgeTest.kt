package com.luna.android.mornye

import com.luna.android.storage.FlacStreamInfo
import com.luna.android.storage.readFlacStreamInfo
import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class MornyeBridgeTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val tidal = MornyeExtension(
        id = "tidal",
        name = "Tidal",
        displayName = "Tidal Provider",
        version = "2.4.1",
        enabled = true,
        hasDownloadProvider = true,
        hasMetadataProvider = true,
        status = "ready",
        errorMessage = "",
        qualityOptions = listOf(
            MornyeQualityOption("HI_RES_LOSSLESS", "Hi-Res FLAC Max", "lossless"),
            MornyeQualityOption("LOSSLESS", "FLAC Lossless", "lossless"),
            MornyeQualityOption("HIGH", "High 320", "lossy"),
        ),
    )

    private val qobuz = MornyeExtension(
        id = "qobuz",
        name = "Qobuz",
        displayName = "Qobuz Lossless",
        version = "1.6.0",
        enabled = true,
        hasDownloadProvider = true,
        hasMetadataProvider = true,
        status = "ready",
        errorMessage = "",
        qualityOptions = listOf(
            MornyeQualityOption("HI_RES", "Hi-Res FLAC", "lossless"),
            MornyeQualityOption("LOSSLESS", "FLAC Lossless", "lossless"),
        ),
    )

    private val spotifyMeta = MornyeExtension(
        id = "spotify",
        name = "Spotify",
        displayName = "Spotify Metadata",
        version = "1.9.0",
        enabled = true,
        hasDownloadProvider = false,
        hasMetadataProvider = true,
        status = "ready",
        errorMessage = "",
    )

    @Test
    fun `orderProviders respects priority and excludes metadata-only and disabled fallback`() {
        val ordered = orderProviders(
            installed = listOf(tidal, spotifyMeta, qobuz),
            selectedProviderId = "",
            allowProviderFallback = true,
            priorityOrder = listOf("qobuz", "tidal"),
            fallbackDisabled = listOf("tidal"),
        )
        assertEquals(listOf("qobuz"), ordered.map { it.id })

        val both = orderProviders(
            installed = listOf(tidal, spotifyMeta, qobuz),
            selectedProviderId = "",
            allowProviderFallback = true,
            priorityOrder = listOf("qobuz", "tidal"),
            fallbackDisabled = emptyList(),
        )
        assertEquals(listOf("qobuz", "tidal"), both.map { it.id })
    }

    @Test
    fun `buildQualityChain steps down lossless qualities without dropping to lossy`() {
        val chain = buildQualityChain(
            provider = tidal,
            requestedQuality = "HI_RES_LOSSLESS",
            allowFallback = true,
            defaultQuality = false,
            requestedWasLossless = true,
        )
        assertEquals(listOf("HI_RES_LOSSLESS", "LOSSLESS"), chain)
        assertTrue(isLosslessQuality(tidal, "HI_RES_LOSSLESS"))
        assertFalse(isLosslessQuality(tidal, "HIGH"))
    }

    @Test
    fun `isInsideDirectory blocks path traversal`() {
        val dir = File("build/tmp/mornye-test-stage")
        assertTrue(isInsideDirectory(File(dir, "track.flac"), dir))
        assertFalse(isInsideDirectory(File(dir, "../escape.flac"), dir))
        assertFalse(isInsideDirectory(dir, dir))
    }

    @Test
    fun `isStagingFileName identifies partial and tmp files`() {
        assertTrue(isStagingFileName("song.partial"))
        assertTrue(isStagingFileName("song.partial.flac"))
        assertTrue(isStagingFileName(".tmp12345"))
        assertFalse(isStagingFileName("song.flac"))
    }

    @Test
    fun `buildDownloadRequestJson includes required contract fields`() {
        val track = MornyeTrack(
            id = "tr-1",
            name = "Midnight City",
            artists = "M83",
            albumName = "Hurry Up, We're Dreaming",
            source = "spotify",
            rawJson = """{"isrc":"FR6V81100120","duration_ms":243000}""",
        )
        val json = JSONObject(
            buildDownloadRequestJson(
                track = track,
                itemId = "item-1",
                outputDir = File("build/tmp/stage"),
                service = "tidal",
                quality = "HI_RES_LOSSLESS",
                options = MornyeDownloadOptions(embedMetadata = true, embedLyrics = false),
                requireFlac = true,
            ),
        )
        assertEquals(1, json.getInt("contract_version"))
        assertEquals("item-1", json.getString("item_id"))
        assertEquals("tidal", json.getString("service"))
        assertEquals("HI_RES_LOSSLESS", json.getString("quality"))
        assertEquals(".flac", json.getString("output_ext"))
        assertEquals("FR6V81100120", json.getString("isrc"))
        assertTrue(json.getBoolean("embed_metadata"))
        assertFalse(json.getBoolean("embed_lyrics"))
        assertFalse(json.getBoolean("use_fallback"))
    }

    @Test
    fun `FLAC requires STREAMINFO with a nonzero sample count`() {
        val file = temporaryFolder.newFile("track.flac")
        file.writeBytes("\u0000\u0000\u0000\u0018ftypM4A ".toByteArray() + ByteArray(64))
        assertFalse(isNativeMornyeFlac(file))
        file.writeBytes("fLaC".toByteArray())
        assertFalse(isNativeMornyeFlac(file))
        val streamInfo = "fLaC".toByteArray() + ByteArray(64)
        streamInfo[7] = 34
        file.writeBytes(streamInfo)
        assertFalse(isNativeMornyeFlac(file))
        ByteBuffer.wrap(streamInfo, 18, 8).putLong((48_000L shl 44) or (23L shl 36) or 144_000L)
        file.writeBytes(streamInfo)
        assertTrue(isNativeMornyeFlac(file))
        assertEquals(FlacStreamInfo(48_000, 24, 144_000), file.inputStream().use(::readFlacStreamInfo))
        assertEquals(null, readFlacStreamInfo(streamInfo.copyOf(26).inputStream()))
    }

    @Test
    fun `verification helpers validate auth url and match callback grant`() {
        assertTrue(isValidVerificationAuthUrl("https://mornye.app/verify?state=abc"))
        assertFalse(isValidVerificationAuthUrl("http://mornye.app/verify"))
        assertFalse(isValidVerificationAuthUrl("https://user:pass@mornye.app/verify"))

        val callback = "mornye://session-grant?state=s123&grant=g456"
        assertEquals("s123", parseVerificationCallbackField(callback, "state"))
        assertEquals("g456", matchingVerificationGrant(callback, "s123"))
        assertEquals("", matchingVerificationGrant(callback, "wrong-state"))
        assertEquals("", matchingVerificationGrant("https://evil.com/?state=s123&grant=g456", "s123"))
    }

    @Test
    fun `link filtering rejects unsupported web pages and accepts media and music links`() {
        assertFalse(com.luna.android.extractor.UrlExtractor.isGrabbableSocialUrl("https://github.com/mornyeapp/Mornye"))
        assertFalse(com.luna.android.extractor.UrlExtractor.isGrabbableSocialUrl("https://example.com/article"))
        assertTrue(com.luna.android.extractor.UrlExtractor.isGrabbableSocialUrl("https://cdn.example.com/video.mp4"))
        assertTrue(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://open.spotify.com/track/123"))
        assertTrue(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://tidal.com/browse/track/456"))
        assertFalse(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://github.com/mornyeapp/Mornye"))
    }

    @Test
    fun `normalizeMornyePercent handles 0-1, 0-100, bytes ratio, missing bytesReceived, and NaN`() {
        assertEquals(42f, normalizeMornyePercent(0.42, 0L, -1L), 0.01f)
        assertEquals(42.5f, normalizeMornyePercent(42.5, 0L, -1L), 0.01f)
        assertEquals(50f, normalizeMornyePercent(0.1, 500L, 1000L), 0.01f)
        assertEquals(45f, normalizeMornyePercent(0.45, 0L, 1000L), 0.01f)
        assertEquals(0f, normalizeMornyePercent(Double.NaN, 0L, -1L), 0.01f)
    }

    @Test
    fun `youtube music filter requires watch id or playlist id`() {
        assertFalse(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://music.youtube.com/watch"))
        assertTrue(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://music.youtube.com/watch?v=abc123"))
        assertFalse(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://music.youtube.com/playlist"))
        assertTrue(com.luna.android.extractor.UrlExtractor.isSupportedMusicUrl("https://music.youtube.com/playlist?list=PL12345"))
    }
}
