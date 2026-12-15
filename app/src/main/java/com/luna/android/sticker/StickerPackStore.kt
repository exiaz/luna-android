package com.luna.android.sticker

import android.content.Context
import android.net.Uri
import java.io.File

data class StickerEntry(
    val image: String,
    val emoji: String,
    val sound: String?,
    val isAnimated: Boolean = false,
)

data class StickerPackData(
    val version: Int,
    val stickers: List<StickerEntry>,
    val exportedVersion: Int = 0,
    val name: String = StickerPackStore.NAME,
) {
    /** Names WhatsApp may fetch through the provider; anything else is refused. */
    fun servesFile(name: String): Boolean =
        name == StickerPackStore.TRAY_FILE || stickers.any { it.image == name || it.sound == name }

    fun encode(): String = buildString {
        append("v=").append(version).append('\n')
        if (exportedVersion > 0) append("e=").append(exportedVersion).append('\n')
        val cleanName = StickerPackStore.sanitizePackName(name)
        if (cleanName.isNotEmpty() && cleanName != StickerPackStore.NAME) {
            append("n=").append(cleanName).append('\n')
        }
        stickers.forEach {
            append(it.image)
                .append('\t').append(it.emoji)
                .append('\t').append(it.sound.orEmpty())
                .append('\t').append(if (it.isAnimated) "1" else "0")
                .append('\n')
        }
    }

    companion object {
        val EMPTY = StickerPackData(version = 1, stickers = emptyList(), exportedVersion = 0, name = StickerPackStore.NAME)

        fun decode(text: String): StickerPackData {
            val lines = text.lines().filter { it.isNotBlank() }
            val version = lines.firstOrNull()?.removePrefix("v=")?.toIntOrNull() ?: return EMPTY
            var cursor = 1
            var exported = 0
            var packName = StickerPackStore.NAME
            while (cursor < lines.size) {
                val line = lines[cursor]
                when {
                    line.startsWith("e=") -> {
                        exported = line.removePrefix("e=").toIntOrNull() ?: 0
                        cursor++
                    }
                    line.startsWith("n=") -> {
                        packName = StickerPackStore.sanitizePackName(line.removePrefix("n="))
                            .ifEmpty { StickerPackStore.NAME }
                        cursor++
                    }
                    else -> break
                }
            }
            val stickers = lines.drop(cursor).mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 2 || parts[0].isBlank()) null
                else StickerEntry(
                    image = parts[0],
                    emoji = parts[1],
                    sound = parts.getOrNull(2)?.takeIf { it.isNotBlank() },
                    isAnimated = parts.getOrNull(3) == "1",
                )
            }
            return StickerPackData(version, stickers, exported, packName)
        }
    }
}

/**
 * Unified WhatsApp sticker pack ("Luna") stored in app-private storage and served by
 * [StickerContentProvider] with `animated_sticker_pack = 1`. Both moving video stickers
 * and static photo stickers (wrapped as 2-frame animated WebP) live in this single pack.
 */
class StickerPackStore(private val dir: File) {
    private val packFile get() = File(dir, "pack.txt")

    fun read(): StickerPackData = synchronized(LOCK) {
        runCatching { StickerPackData.decode(packFile.readText()) }.getOrDefault(StickerPackData.EMPTY)
    }

    fun file(name: String): File = File(dir, name)

    /** Adds a sticker; [webp] is 512x512 animated WebP, [tray] 96x96 PNG, [sound] optional .opus. */
    fun add(
        webp: ByteArray,
        tray: ByteArray,
        emoji: String,
        sound: File?,
        isAnimated: Boolean = false,
    ): StickerPackData = synchronized(LOCK) {
        val current = read()
        check(current.stickers.size < MAX_STICKERS) { "Pack is full ($MAX_STICKERS stickers)" }
        dir.mkdirs()
        val stamp = nextUniqueStamp(current)
        val image = "s_$stamp.webp"
        File(dir, image).writeBytes(webp)
        val soundName = sound?.let { "s_$stamp.opus" }?.also { name -> sound.copyTo(File(dir, name), overwrite = true) }
        // The tray icon follows the first sticker.
        if (tray.isNotEmpty() && (current.stickers.isEmpty() || !File(dir, TRAY_FILE).exists())) {
            File(dir, TRAY_FILE).writeBytes(tray)
        }
        val next = StickerPackData(
            version = current.version + 1,
            stickers = current.stickers + StickerEntry(image, emoji, soundName, isAnimated),
            exportedVersion = current.exportedVersion,
            name = current.name,
        )
        write(next)
        next
    }

    /** Renames this sticker pack and bumps version so WhatsApp refreshes the pack title. */
    fun rename(newName: String): StickerPackData = synchronized(LOCK) {
        val clean = sanitizePackName(newName)
        val current = read()
        if (clean.isEmpty() || clean == current.name) return current
        val next = current.copy(version = current.version + 1, name = clean)
        write(next)
        next
    }

    /** Initializes an empty pack file with [initialName] if not yet created. */
    internal fun initializeName(initialName: String): StickerPackData = synchronized(LOCK) {
        val clean = sanitizePackName(initialName).ifEmpty { NAME }
        val current = read()
        if (packFile.isFile) return current
        val initial = StickerPackData(version = 1, stickers = emptyList(), exportedVersion = 0, name = clean)
        write(initial)
        initial
    }

    /** Updates an existing sticker's emoji in place and bumps pack version for WhatsApp refresh. */
    fun updateEmoji(imageName: String, newEmoji: String): StickerPackData = synchronized(LOCK) {
        val current = read()
        val idx = current.stickers.indexOfFirst { it.image == imageName }
        if (idx < 0 || current.stickers[idx].emoji == newEmoji) return current
        val updated = current.stickers.toMutableList().apply {
            this[idx] = this[idx].copy(emoji = newEmoji)
        }
        val next = current.copy(version = current.version + 1, stickers = updated)
        write(next)
        next
    }

    /** Replaces or removes an existing sticker's Opus sound file in place. */
    fun updateSound(imageName: String, newSound: File?): StickerPackData = synchronized(LOCK) {
        val current = read()
        val idx = current.stickers.indexOfFirst { it.image == imageName }
        if (idx < 0) return current
        val existing = current.stickers[idx]
        existing.sound?.let { File(dir, it).delete() }
        val newSoundName = newSound?.let {
            val stamp = nextUniqueStamp(current)
            "s_$stamp.opus".also { name -> it.copyTo(File(dir, name), overwrite = true) }
        }
        val updated = current.stickers.toMutableList().apply {
            this[idx] = existing.copy(sound = newSoundName)
        }
        val next = current.copy(version = current.version + 1, stickers = updated)
        write(next)
        next
    }

    /** Replaces an existing sticker's media, emoji, and sound in place at the same grid position. */
    fun replace(
        imageName: String,
        webp: ByteArray,
        tray: ByteArray,
        emoji: String,
        sound: File?,
        isAnimated: Boolean = false,
    ): StickerPackData = synchronized(LOCK) {
        val current = read()
        val idx = current.stickers.indexOfFirst { it.image == imageName }
        if (idx < 0) return add(webp, tray, emoji, sound, isAnimated)
        dir.mkdirs()
        val existing = current.stickers[idx]
        val stamp = nextUniqueStamp(current)
        val newImage = "s_$stamp.webp"
        File(dir, newImage).writeBytes(webp)
        val newSoundName = sound?.let { "s_$stamp.opus" }?.also { name -> sound.copyTo(File(dir, name), overwrite = true) }
        File(dir, existing.image).delete()
        existing.sound?.let { File(dir, it).delete() }
        if (idx == 0 && tray.isNotEmpty()) {
            File(dir, TRAY_FILE).writeBytes(tray)
        }
        val updated = current.stickers.toMutableList().apply {
            this[idx] = StickerEntry(newImage, emoji, newSoundName, isAnimated)
        }
        val next = current.copy(version = current.version + 1, stickers = updated)
        write(next)
        next
    }

    /** Moves an existing sticker to slot #1 and updates the WhatsApp pack tray icon to match it. */
    fun moveToFront(imageName: String, tray: ByteArray): StickerPackData = synchronized(LOCK) {
        val current = read()
        val idx = current.stickers.indexOfFirst { it.image == imageName }
        if (idx <= 0) return current
        val item = current.stickers[idx]
        val reordered = buildList(current.stickers.size) {
            add(item)
            current.stickers.forEachIndexed { i, entry -> if (i != idx) add(entry) }
        }
        if (tray.isNotEmpty()) {
            File(dir, TRAY_FILE).writeBytes(tray)
        }
        val next = current.copy(version = current.version + 1, stickers = reordered)
        write(next)
        next
    }

    /** Records that the user exported up to [version] to WhatsApp without bumping image_data_version. */
    fun markExported(version: Int = read().version): StickerPackData = synchronized(LOCK) {
        val current = read()
        val next = current.copy(exportedVersion = version)
        write(next)
        next
    }

    private fun nextUniqueStamp(current: StickerPackData): Long {
        var stamp = System.currentTimeMillis()
        while (current.stickers.any { it.image == "s_$stamp.webp" }) {
            stamp += 1L
        }
        return stamp
    }

    fun remove(imageName: String, replacementTray: ByteArray? = null): StickerPackData = synchronized(LOCK) {
        val current = read()
        val idx = current.stickers.indexOfFirst { it.image == imageName }
        if (idx < 0) return current
        val removed = current.stickers[idx]
        File(dir, removed.image).delete()
        removed.sound?.let { File(dir, it).delete() }
        val remaining = current.stickers.filterNot { it.image == imageName }
        if (remaining.isEmpty()) {
            File(dir, TRAY_FILE).delete()
        } else if (idx == 0 && replacementTray != null) {
            File(dir, TRAY_FILE).writeBytes(replacementTray)
        }
        val next = current.copy(version = current.version + 1, stickers = remaining)
        write(next)
        next
    }

    fun clear(): StickerPackData = synchronized(LOCK) {
        val current = read()
        val next = current.copy(version = current.version + 1, stickers = emptyList())
        dir.listFiles()?.filter { it.name != packFile.name }?.forEach { it.delete() }
        write(next)
        next
    }

    private fun write(data: StickerPackData) {
        dir.mkdirs()
        val tmp = File(dir, "pack.tmp")
        tmp.writeText(data.encode())
        if (!tmp.renameTo(packFile)) {
            packFile.writeText(data.encode())
            tmp.delete()
        }
    }

    /**
     * Merges legacy separate static/animated pack directories into this unified pack once,
     * wrapping any static single-frame WebPs into 2-frame animated WebPs so WhatsApp accepts
     * all existing stickers in one pack.
     */
    internal fun migrateLegacyDirs(legacyDirs: List<Pair<File, Boolean>>): StickerPackData = synchronized(LOCK) {
        val sources = legacyDirs.filter { (legacyDir, _) -> legacyDir.isDirectory && File(legacyDir, "pack.txt").isFile }
        if (sources.isEmpty()) return read()

        var current = read()
        var changed = false
        for ((legacyDir, wasAnimatedPack) in sources) {
            val legacyStore = StickerPackStore(legacyDir)
            val legacyData = legacyStore.read()
            val legacyTray = File(legacyDir, TRAY_FILE).takeIf { it.isFile }?.readBytes()
            for (entry in legacyData.stickers) {
                if (current.stickers.size >= MAX_STICKERS) break
                val srcImg = legacyStore.file(entry.image)
                if (!srcImg.isFile) continue
                val rawBytes = runCatching { srcImg.readBytes() }.getOrNull() ?: continue
                val webpBytes = runCatching {
                    if (AnimatedWebpWriter.isAnimatedWebp(rawBytes)) rawBytes
                    else AnimatedWebpWriter.wrapStaticFrame(rawBytes)
                }.getOrNull() ?: continue
                val srcSound = entry.sound?.let { legacyStore.file(it) }?.takeIf { it.isFile }
                val trayBytes = legacyTray ?: ByteArray(0)
                val isMotion = wasAnimatedPack || entry.isAnimated
                current = add(webpBytes, trayBytes, entry.emoji, srcSound, isAnimated = isMotion)
                changed = true
            }
            runCatching { legacyDir.deleteRecursively() }
        }
        if (changed) current else read()
    }

    companion object {
        const val IDENTIFIER = "luna_stickers_pack"
        const val NAME = "Luna"
        const val PUBLISHER = "Luna"
        const val TRAY_FILE = "tray.png"
        const val MIN_STICKERS = 3
        const val MAX_STICKERS = 30
        const val MAX_NAME_LENGTH = 40
        internal const val LEGACY_STATIC_IDENTIFIER = "luna_stickers"
        internal const val LEGACY_ANIMATED_IDENTIFIER = "luna_stickers_animated"
        private const val PACKS_INDEX_FILE = "packs.txt"
        private val VALID_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")
        private val LOCK = Any()

        fun sanitizePackName(raw: String): String =
            raw.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim().take(MAX_NAME_LENGTH)

        fun of(context: Context): StickerPackStore {
            val root = File(context.filesDir, "stickers")
            val unified = StickerPackStore(File(root, IDENTIFIER))
            unified.migrateLegacyDirs(
                listOf(
                    File(root, LEGACY_ANIMATED_IDENTIFIER) to true,
                    File(root, LEGACY_STATIC_IDENTIFIER) to false,
                ),
            )
            return unified
        }

        fun ofId(context: Context, packId: String): StickerPackStore {
            val safeId = if (VALID_ID_REGEX.matches(packId)) packId else IDENTIFIER
            if (safeId == IDENTIFIER) return of(context)
            return StickerPackStore(File(File(context.filesDir, "stickers"), safeId))
        }

        /** Ordered list of all sticker pack IDs managed by Luna (always starts with [IDENTIFIER]). */
        fun listPackIds(context: Context): List<String> = synchronized(LOCK) {
            of(context) // ensure legacy migration runs once
            listPackIdsInRoot(File(context.filesDir, "stickers"))
        }

        internal fun listPackIdsInRoot(root: File): List<String> = synchronized(LOCK) {
            val indexFile = File(root, PACKS_INDEX_FILE)
            val saved = if (indexFile.isFile) {
                runCatching {
                    indexFile.readText().lines().map { it.trim() }.filter { VALID_ID_REGEX.matches(it) }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val ordered = LinkedHashSet<String>().apply {
                add(IDENTIFIER)
                addAll(saved)
            }
            ordered.toList()
        }

        /** Creates a brand new WhatsApp sticker pack with a unique identifier and registers it. */
        fun createNewPack(context: Context, customName: String? = null): Pair<String, StickerPackStore> =
            createNewPackInRoot(File(context.filesDir, "stickers"), customName)

        internal fun createNewPackInRoot(root: File, customName: String? = null): Pair<String, StickerPackStore> =
            synchronized(LOCK) {
                val existing = listPackIdsInRoot(root).toMutableList()
                var nextNum = 2
                while ("${IDENTIFIER}_$nextNum" in existing) {
                    nextNum++
                }
                val newId = "${IDENTIFIER}_$nextNum"
                val resolvedName = customName?.let(::sanitizePackName)?.takeIf { it.isNotEmpty() } ?: "$NAME $nextNum"
                val store = StickerPackStore(File(root, newId))
                store.initializeName(resolvedName)
                existing += newId
                writePackIndex(root, existing)
                newId to store
            }

        /** Deletes a non-default pack directory and removes it from the pack registry. */
        fun deletePack(context: Context, packId: String): List<String> =
            deletePackInRoot(File(context.filesDir, "stickers"), packId)

        internal fun deletePackInRoot(root: File, packId: String): List<String> = synchronized(LOCK) {
            if (packId == IDENTIFIER || !VALID_ID_REGEX.matches(packId)) return listPackIdsInRoot(root)
            runCatching { File(root, packId).deleteRecursively() }
            val updated = listPackIdsInRoot(root).filterNot { it == packId }
            writePackIndex(root, updated)
            updated
        }

        fun totalStickerCount(context: Context): Int =
            listPackIds(context).sumOf { id -> ofId(context, id).read().stickers.size }

        private fun writePackIndex(root: File, ids: List<String>) {
            root.mkdirs()
            val indexFile = File(root, PACKS_INDEX_FILE)
            val tmp = File(root, "packs.tmp")
            val content = ids.joinToString("\n") + "\n"
            tmp.writeText(content)
            if (!tmp.renameTo(indexFile)) {
                indexFile.writeText(content)
                tmp.delete()
            }
        }

        fun authority(context: Context) = "${context.packageName}.stickers"

        /** Notifies WhatsApp's ContentObserver when stickers are added, renamed, or edited in a pack. */
        fun notifyContentChanged(context: Context, packId: String = IDENTIFIER) {
            val auth = authority(context)
            runCatching {
                context.contentResolver.notifyChange(Uri.parse("content://$auth/metadata"), null)
                context.contentResolver.notifyChange(Uri.parse("content://$auth/metadata/$packId"), null)
                context.contentResolver.notifyChange(Uri.parse("content://$auth/stickers/$packId"), null)
            }
        }

        /** Queries WhatsApp's whitelist provider to check if [packId] is already added in WhatsApp. */
        fun isAddedInWhatsApp(context: Context, whatsappPkg: String, packId: String = IDENTIFIER): Boolean = runCatching {
            val uri = Uri.Builder()
                .scheme("content")
                .authority("$whatsappPkg.provider.sticker_whitelist_check")
                .appendPath("is_whitelisted")
                .appendQueryParameter("authority", authority(context))
                .appendQueryParameter("identifier", packId)
                .build()
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) == 1 else false
            } ?: false
        }.getOrDefault(false)
    }
}
