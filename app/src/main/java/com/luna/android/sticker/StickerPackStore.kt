package com.luna.android.sticker

import android.content.Context
import java.io.File

data class StickerEntry(val image: String, val emoji: String, val sound: String?)

data class StickerPackData(val version: Int, val stickers: List<StickerEntry>) {
    /** Names WhatsApp may fetch through the provider; anything else is refused. */
    fun servesFile(name: String): Boolean =
        name == StickerPackStore.TRAY_FILE || stickers.any { it.image == name || it.sound == name }

    fun encode(): String = buildString {
        append("v=").append(version).append('\n')
        stickers.forEach { append(it.image).append('\t').append(it.emoji).append('\t').append(it.sound.orEmpty()).append('\n') }
    }

    companion object {
        val EMPTY = StickerPackData(version = 1, stickers = emptyList())

        fun decode(text: String): StickerPackData {
            val lines = text.lines().filter { it.isNotBlank() }
            val version = lines.firstOrNull()?.removePrefix("v=")?.toIntOrNull() ?: return EMPTY
            val stickers = lines.drop(1).mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 2 || parts[0].isBlank()) null
                else StickerEntry(parts[0], parts[1], parts.getOrNull(2)?.takeIf { it.isNotBlank() })
            }
            return StickerPackData(version, stickers)
        }
    }
}

/**
 * One static sticker pack ("Luna") stored in app-private storage and served to WhatsApp by
 * [StickerContentProvider]. Every change bumps the version so WhatsApp refetches the pack.
 */
class StickerPackStore(private val dir: File) {
    private val packFile get() = File(dir, "pack.txt")

    fun read(): StickerPackData = synchronized(LOCK) {
        runCatching { StickerPackData.decode(packFile.readText()) }.getOrDefault(StickerPackData.EMPTY)
    }

    fun file(name: String): File = File(dir, name)

    /** Adds a sticker; [webp] is the 512x512 image, [tray] the 96x96 PNG, [sound] an optional .opus file. */
    fun add(webp: ByteArray, tray: ByteArray, emoji: String, sound: File?): StickerPackData = synchronized(LOCK) {
        val current = read()
        check(current.stickers.size < MAX_STICKERS) { "Pack is full ($MAX_STICKERS stickers)" }
        dir.mkdirs()
        val stamp = System.currentTimeMillis()
        val image = "s_$stamp.webp"
        File(dir, image).writeBytes(webp)
        val soundName = sound?.let { "s_$stamp.opus" }?.also { name -> sound.copyTo(File(dir, name), overwrite = true) }
        // The tray icon follows the first sticker.
        if (current.stickers.isEmpty() || !File(dir, TRAY_FILE).exists()) File(dir, TRAY_FILE).writeBytes(tray)
        val next = StickerPackData(current.version + 1, current.stickers + StickerEntry(image, emoji, soundName))
        write(next)
        next
    }

    fun clear(): StickerPackData = synchronized(LOCK) {
        val next = StickerPackData(read().version + 1, emptyList())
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

    companion object {
        const val IDENTIFIER = "luna_stickers"
        const val NAME = "Luna"
        const val PUBLISHER = "Luna"
        const val TRAY_FILE = "tray.png"
        const val MIN_STICKERS = 3
        const val MAX_STICKERS = 30
        private val LOCK = Any()

        fun of(context: Context) = StickerPackStore(File(context.filesDir, "stickers/$IDENTIFIER"))

        fun authority(context: Context) = "${context.packageName}.stickers"
    }
}
