package com.luna.android.storage

import java.util.Locale

enum class MediaKind(val label: String, val defaultPath: String, val allowedRoots: List<String>) {
    VIDEO("Video", "Movies/Luna", listOf("Movies", "DCIM", "Pictures")),
    PHOTO("Photos", "Pictures/Luna", listOf("Pictures", "DCIM")),
    AUDIO("Audio", "Music/Luna", listOf("Music", "Podcasts", "Audiobooks")),
    FILE("Files", "Download/Luna", listOf("Download")),
    ;

    companion object {
        private val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")
        private val PHOTO_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "avif")
        private val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "alac", "aiff", "dsf", "wv")

        fun of(fileName: String): MediaKind = when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            in VIDEO_EXTS -> VIDEO
            in PHOTO_EXTS -> PHOTO
            in AUDIO_EXTS -> AUDIO
            else -> FILE
        }
    }
}

/**
 * Per-type save locations as MediaStore RELATIVE_PATH values (e.g. "Movies/Luna").
 * A path is valid only if it starts with one of the kind's allowed MediaStore roots.
 */
data class FolderSettings(
    val paths: Map<MediaKind, String> = MediaKind.entries.associateWith { it.defaultPath },
    val platformSubfolders: Boolean = true,
) {
    fun pathFor(kind: MediaKind): String = paths[kind]?.takeIf { isValid(kind, it) } ?: kind.defaultPath

    fun with(kind: MediaKind, root: String, subfolder: String): FolderSettings {
        val clean = sanitizeSegment(subfolder)
        val path = if (clean.isEmpty()) root else "$root/$clean"
        return if (isValid(kind, path)) copy(paths = paths + (kind to path)) else this
    }

    /** Final relative path for one file, adding a platform subfolder when enabled. */
    fun resolve(fileName: String, sourceUrl: String?): String {
        val base = pathFor(MediaKind.of(fileName))
        val platform = if (platformSubfolders) platformOf(sourceUrl) else null
        return if (platform == null) base else "$base/$platform"
    }

    fun encode(): String = buildString {
        MediaKind.entries.forEach { append(it.name).append('=').append(pathFor(it)).append('\n') }
        append("PLATFORM=").append(platformSubfolders)
    }

    companion object {
        fun isValid(kind: MediaKind, path: String): Boolean {
            val parts = path.split('/')
            return parts.isNotEmpty() && parts[0] in kind.allowedRoots && parts.drop(1).all { it == sanitizeSegment(it) && it.isNotEmpty() }
        }

        /** Keep one safe path segment: no separators, dots-only names, or reserved characters. */
        fun sanitizeSegment(raw: String): String =
            raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "").trim().trim('.').take(48)

        fun decode(text: String?): FolderSettings {
            if (text.isNullOrBlank()) return FolderSettings()
            val map = text.lines().mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            val paths = MediaKind.entries.associateWith { kind ->
                map[kind.name]?.takeIf { isValid(kind, it) } ?: kind.defaultPath
            }
            return FolderSettings(paths, map["PLATFORM"]?.toBooleanStrictOrNull() ?: true)
        }

        fun platformOf(url: String?): String? {
            val host = url?.substringAfter("://", "")?.substringBefore('/')?.lowercase(Locale.ROOT).orEmpty()
            return when {
                host.contains("instagram") -> "Instagram"
                host.contains("tiktok") -> "TikTok"
                host.contains("twimg") || host == "x.com" || host.endsWith(".x.com") || host.contains("twitter") -> "X"
                // Exact domains only: fbcdn.net also serves Instagram media.
                listOf("youtube.com", "youtu.be").any { host == it || host.endsWith(".$it") } -> "YouTube"
                listOf("facebook.com", "fb.watch").any { host == it || host.endsWith(".$it") } -> "Facebook"
                listOf("threads.net", "threads.com").any { host == it || host.endsWith(".$it") } -> "Threads"
                host == "pin.it" || host.contains("pinterest.") || host == "i.pinimg.com" -> "Pinterest"
                else -> null
            }
        }
    }
}
