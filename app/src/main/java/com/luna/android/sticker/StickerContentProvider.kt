package com.luna.android.sticker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor

/**
 * Serves the Luna sticker pack to WhatsApp, following the contract of github.com/WhatsApp/stickers.
 * Exported, but readable only by holders of com.whatsapp.sticker.READ (declared in the manifest).
 */
class StickerContentProvider : ContentProvider() {
    private val store by lazy { StickerPackStore.of(requireNotNull(context)) }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val segments = uri.pathSegments
        val pack = store.read()
        return when {
            segments.firstOrNull() == METADATA && (segments.size == 1 || segments.getOrNull(1) == StickerPackStore.IDENTIFIER) ->
                metadataCursor(pack)
            segments.size == 2 && segments[0] == STICKERS && segments[1] == StickerPackStore.IDENTIFIER -> {
                MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text", "sticker_sound_file_name")).apply {
                    pack.stickers.forEach { addRow(arrayOf(it.image, it.emoji, null, it.sound)) }
                }
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    private fun metadataCursor(pack: StickerPackData) = MatrixCursor(
        arrayOf(
            "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
            "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email",
            "sticker_pack_publisher_website", "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website", "image_data_version", "whatsapp_will_not_cache_stickers",
            "animated_sticker_pack",
        ),
    ).apply {
        addRow(
            arrayOf(
                StickerPackStore.IDENTIFIER, StickerPackStore.NAME, StickerPackStore.PUBLISHER, StickerPackStore.TRAY_FILE,
                "", "", "", "", "", "", pack.version.toString(), 0, 0,
            ),
        )
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val segments = uri.pathSegments
        if (segments.size != 3 || segments[0] != STICKERS_ASSET || segments[1] != StickerPackStore.IDENTIFIER) return null
        val name = segments[2]
        // Only files listed in the pack are served, which also blocks path traversal.
        if (!store.read().servesFile(name)) return null
        val file = store.file(name).takeIf { it.isFile } ?: return null
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, file.length())
    }

    override fun getType(uri: Uri): String {
        val segments = uri.pathSegments
        val authority = uri.authority
        return when (segments.firstOrNull()) {
            METADATA -> if (segments.size == 1) "vnd.android.cursor.dir/vnd.$authority.$METADATA" else "vnd.android.cursor.item/vnd.$authority.$METADATA"
            STICKERS -> "vnd.android.cursor.dir/vnd.$authority.$STICKERS"
            STICKERS_ASSET -> when {
                uri.lastPathSegment.orEmpty().endsWith(".png") -> "image/png"
                uri.lastPathSegment.orEmpty().endsWith(".opus") -> "audio/ogg"
                else -> "image/webp"
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    private companion object {
        const val METADATA = "metadata"
        const val STICKERS = "stickers"
        const val STICKERS_ASSET = "stickers_asset"
    }
}
