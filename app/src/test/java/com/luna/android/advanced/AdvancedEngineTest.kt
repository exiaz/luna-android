package com.luna.android.advanced

import com.luna.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedEngineTest {
    @Test
    fun distinguishesProviderSignInFromDeniedAccess() {
        assertEquals(
            R.string.error_advanced_sign_in,
            advancedAccessErrorMessage("ERROR: [vimeo] The web client only works when logged-in."),
        )
        assertEquals(
            R.string.error_advanced_access_denied,
            advancedAccessErrorMessage("ERROR: unable to download video data: HTTP Error 403: Forbidden"),
        )
        assertNull(advancedAccessErrorMessage("WARNING: retrying after HTTP Error 403: Forbidden"))
        assertNull(advancedAccessErrorMessage("ERROR: FFmpeg could not open the input file"))
    }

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

    @Test
    fun videoQualityUsesHeightLimitedSelectors() {
        for ((quality, height) in listOf(AdvancedQuality.P1080 to 1080, AdvancedQuality.P720 to 720)) {
            val args = ytDlpArguments("https://vimeo.com/123", "output", AdvancedOptions(quality))
            assertEquals(
                listOf("-f", "bv*[height<=$height]+ba/b[height<=$height]/b", "--merge-output-format", "mp4"),
                args.take(4),
            )
        }
    }

    @Test
    fun audioQualityExtractsTheSelectedFormat() {
        assertEquals(
            listOf("-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a"),
            ytDlpArguments("https://vimeo.com/123", "output", AdvancedOptions(AdvancedQuality.AUDIO_M4A)).take(5),
        )
        assertEquals(
            listOf("-f", "ba/b", "-x", "--audio-format", "mp3"),
            ytDlpArguments("https://vimeo.com/123", "output", AdvancedOptions(AdvancedQuality.AUDIO_MP3)).take(5),
        )
    }

    @Test
    fun allowingPlaylistsOmitsNoPlaylistFlag() {
        val url = "https://www.youtube.com/playlist?list=example"
        assertEquals(
            ytDlpArguments(url, "output").filterNot { it == "--no-playlist" },
            ytDlpArguments(url, "output", AdvancedOptions(allowPlaylist = true)),
        )
    }

    @Test
    fun cookieFilePathIsAppendedAsOneToken() {
        val url = "https://vimeo.com/123"
        val path = "/downloads/download temp/cookies.txt"
        val defaults = ytDlpArguments(url, "output")
        assertEquals(defaults + listOf("--cookies", path), ytDlpArguments(url, "output", cookiesFilePath = path))
        assertEquals(defaults, ytDlpArguments(url, "output", cookiesFilePath = " "))
    }

    @Test
    fun netscapeCookiesUseTheHttpsDomainAndSkipInvalidPairs() {
        assertEquals(
            "# Netscape HTTP Cookie File\n.youtube.com\tTRUE\t/\tTRUE\t0\tsession\tabc==\n" +
                ".youtube.com\tTRUE\t/\tTRUE\t0\tpref\t\n",
            buildNetscapeCookiesFile(
                "https://www.youtube.com/watch?v=example",
                " session=abc==; invalid; bad name=x; =ignored; unsafe=one\ttwo; pref= ",
            ),
        )
    }

    @Test
    fun netscapeCookiesRejectCleartextAndInvalidInput() {
        assertNull(buildNetscapeCookiesFile("http://www.youtube.com", "session=abc"))
        assertNull(buildNetscapeCookiesFile("https:///watch", "session=abc"))
        assertNull(buildNetscapeCookiesFile("https://www.youtube.com", " "))
        assertNull(buildNetscapeCookiesFile("https://www.youtube.com", "bad name=value; missing-equals"))
    }
}
