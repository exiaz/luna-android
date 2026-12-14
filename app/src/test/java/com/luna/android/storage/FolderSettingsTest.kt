package com.luna.android.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderSettingsTest {

    @Test
    fun defaults_matchPerTypeLunaFolders() {
        val s = FolderSettings()
        assertEquals("Movies/Luna", s.pathFor(MediaKind.VIDEO))
        assertEquals("Pictures/Luna", s.pathFor(MediaKind.PHOTO))
        assertEquals("Music/Luna", s.pathFor(MediaKind.AUDIO))
        assertEquals("Download/Luna", s.pathFor(MediaKind.FILE))
    }

    @Test
    fun resolve_addsPlatformSubfolderOnlyWhenEnabledAndKnown() {
        val s = FolderSettings()
        assertEquals("Movies/Luna/Instagram", s.resolve("a.mp4", "https://scontent.cdninstagram.com/v/x.mp4"))
        assertEquals("Pictures/Luna/TikTok", s.resolve("a.jpg", "https://p16.tiktokcdn.com/a.jpg"))
        assertEquals("Download/Luna", s.resolve("a.zip", "https://example.com/a.zip"))
        assertEquals("Movies/Luna", s.copy(platformSubfolders = false).resolve("a.mp4", "https://x.cdninstagram.com/a.mp4"))
    }

    @Test
    fun with_rejectsRootsNotAllowedForKind() {
        val s = FolderSettings()
        assertEquals(s, s.with(MediaKind.VIDEO, "Download", "Luna"))
        assertEquals("Movies/Clips", s.with(MediaKind.VIDEO, "Movies", "Clips").pathFor(MediaKind.VIDEO))
    }

    @Test
    fun with_sanitizesUnsafeSegments() {
        val s = FolderSettings().with(MediaKind.PHOTO, "Pictures", "../a/b:c")
        assertEquals("Pictures/abc", s.pathFor(MediaKind.PHOTO))
        assertEquals("Pictures", FolderSettings().with(MediaKind.PHOTO, "Pictures", "..").pathFor(MediaKind.PHOTO))
    }

    @Test
    fun encodeDecode_roundTripsAndRepairsBadData() {
        val s = FolderSettings().with(MediaKind.AUDIO, "Podcasts", "Shows").copy(platformSubfolders = false)
        assertEquals(s, FolderSettings.decode(s.encode()))
        val bad = FolderSettings.decode("VIDEO=Download/Luna\nPHOTO=Pictures/../x\nPLATFORM=maybe")
        assertEquals("Movies/Luna", bad.pathFor(MediaKind.VIDEO))
        assertEquals("Pictures/Luna", bad.pathFor(MediaKind.PHOTO))
        assertTrue(bad.platformSubfolders)
        assertEquals(FolderSettings(), FolderSettings.decode(null))
    }

    @Test
    fun platformDetectionIgnoresLookAlikeHosts() {
        assertNull(FolderSettings.platformOf("https://dl.dropbox.com/a.zip"))
        assertNull(FolderSettings.platformOf("https://www.netflix.com/a"))
        assertNull(FolderSettings.platformOf("https://scontent.xx.fbcdn.net/a.jpg"))
        assertEquals("X", FolderSettings.platformOf("https://x.com/a"))
        assertEquals("YouTube", FolderSettings.platformOf("https://youtu.be/abc"))
        assertEquals("YouTube", FolderSettings.platformOf("https://m.youtube.com/watch?v=abc"))
        assertEquals("Facebook", FolderSettings.platformOf("https://www.facebook.com/reel/1"))
        assertEquals("Threads", FolderSettings.platformOf("https://www.threads.com/@a/post/1"))
        assertEquals("Pinterest", FolderSettings.platformOf("https://id.pinterest.com/pin/1/"))
        assertNull(FolderSettings.platformOf("https://notyoutube.com/a"))
        assertEquals("X", FolderSettings.platformOf("https://video.twimg.com/a.mp4"))
    }

    @Test
    fun documentsRootIsNotAllowedForFiles() {
        assertFalse(FolderSettings.isValid(MediaKind.FILE, "Documents/Luna"))
        assertEquals(FolderSettings(), FolderSettings().with(MediaKind.FILE, "Documents", "Luna"))
    }

    @Test
    fun kindAndPlatformDetection() {
        assertEquals(MediaKind.AUDIO, MediaKind.of("song.M4A"))
        assertEquals(MediaKind.FILE, MediaKind.of("noext"))
        assertNull(FolderSettings.platformOf(null))
        assertFalse(FolderSettings.isValid(MediaKind.FILE, "Download/"))
    }
}
