package com.luna.android.capture

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.luna.android.extractor.UrlExtractor
import com.luna.android.service.DownloadForegroundService

class SilentCaptureActivity : Activity() {
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) {
            handleDirectIntent(intent)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !handled && intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) {
            handled = true
            val clipboard = getSystemService(ClipboardManager::class.java)
            val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            val url = UrlExtractor.extractFirstHttpUrl(text)
            if (url != null) {
                DownloadForegroundService.enqueue(this, url)
                Toast.makeText(this, "Luna: mengunduh dari clipboard", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Luna: tidak ada URL di clipboard", Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }

    private fun handleDirectIntent(intent: Intent?) {
        if (handled) return
        handled = true
        val raw = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        val url = UrlExtractor.extractFirstHttpUrl(raw)
        if (url != null) {
            DownloadForegroundService.enqueue(this, url)
            Toast.makeText(this, "Luna: unduhan dimulai di background", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Luna: link tidak ditemukan", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_READ_CLIPBOARD = "com.luna.android.extra.READ_CLIPBOARD"
    }
}
