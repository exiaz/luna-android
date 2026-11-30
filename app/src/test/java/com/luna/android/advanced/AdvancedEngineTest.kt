package com.luna.android.advanced

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedEngineTest {
    @Test
    fun supportedPageUrlsUseAdvanced() {
        listOf(
            "https://www.youtube.com/watch?v=example",
            "https://youtu.be/example",
            "https://m.youtube.com/watch?v=example",
            "https://www.tiktok.com/@example/video/123",
            "https://www.instagram.com/reel/example/",
            "https://x.com/example/status/123",
            "https://vimeo.com/123",
            "HTTP://Player.VIMEO.COM/video/123",
        ).forEach { url -> assertTrue(url, shouldUseAdvanced(url)) }
    }

    @Test
    fun directFilesAndUnsupportedUrlsSkipAdvanced() {
        listOf(
            "https://example.com/video.mp4",
            "https://youtube.com/download/archive.zip",
            "https://youtube.com/download/video.MP4?token=example",
            "https://example.com/watch?v=example",
            "https://notyoutube.com/watch?v=example",
            "https://youtube.com.example.com/watch?v=example",
            "ftp://youtube.com/watch?v=example",
            "garbage string",
        ).forEach { url -> assertFalse(url, shouldUseAdvanced(url)) }
    }

    @Test
    fun ytDlpArgumentsKeepOptionsAndValuesAsOrderedTokens() {
        val template = "/downloads/my output/%(title).80B [%(id)s].%(ext)s"
        assertEquals(
            listOf(
                "-f", "bv*+ba/b", "--merge-output-format", "mp4", "--no-playlist", "--no-mtime",
                "--progress", "--newline", "--restrict-filenames", "-o", template, "--print", "after_move:filepath", "--no-simulate",
            ),
            ytDlpArguments("https://vimeo.com/123", template),
        )
    }
}
