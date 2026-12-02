package com.luna.android.storage

enum class PhotoDownloadFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
) {
    // Keeps the downloaded bytes untouched (highest quality). Extension is only a fallback name.
    ORIGINAL("Original", "jpg", "image/jpeg"),
    JPG("JPG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    ;

    companion object {
        fun fromName(name: String?): PhotoDownloadFormat =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ORIGINAL
    }
}
