package com.luna.android.capture

import com.luna.android.R
import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.luna.android.LunaApplication
import com.luna.android.MainActivity
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.mornye.matchingVerificationGrant
import com.luna.android.service.DownloadForegroundService

open class SilentCaptureActivity : Activity() {
    protected open val readsClipboard = false

    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!readsClipboard) {
            handleDirectIntent(intent)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !handled && readsClipboard) {
            handled = true
            val clipboard = getSystemService(ClipboardManager::class.java)
            val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            val url = UrlExtractor.extractFirstHttpUrl(text)
            if (url != null) {
                dispatchCapturedUrl(url, getString(R.string.toast_clip_started))
            } else {
                Toast.makeText(this, getString(R.string.toast_clip_empty), Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }

    private fun handleDirectIntent(intent: Intent?) {
        if (handled) return
        handled = true
        val data = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && data?.scheme.equals("mornye", ignoreCase = true)) {
            submitMornyeGrant(data.toString())
            finish()
            return
        }
        val raw = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        val url = UrlExtractor.extractFirstHttpUrl(raw)
        if (url != null) {
            dispatchCapturedUrl(url, getString(R.string.toast_started))
        } else {
            Toast.makeText(this, getString(R.string.toast_no_link), Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    // Callback from verification done in the external browser, where Turnstile always renders.
    private fun submitMornyeGrant(callbackUrl: String) {
        val engine = (application as LunaApplication).container.mornyeEngine
        val state = engine.pendingVerification.value?.expectedState.orEmpty()
        val grant = matchingVerificationGrant(callbackUrl, state)
        if (grant.isEmpty()) {
            Toast.makeText(this, getString(R.string.toast_verify_expired), Toast.LENGTH_SHORT).show()
            return
        }
        engine.submitVerificationGrant(state, grant)
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    private fun dispatchCapturedUrl(url: String, directToast: String) {
        if (UrlExtractor.classifyPlatform(url) != SocialPlatform.DIRECT
        ) {
            val openPickerIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_GRAB_URL, url)
            }
            startActivity(openPickerIntent)
        } else {
            DownloadForegroundService.enqueue(this, url)
            Toast.makeText(this, directToast, Toast.LENGTH_SHORT).show()
        }
    }
}

/** Not exported: SilentCaptureActivity is, and other apps must not be able to make Luna read the clipboard. */
class ClipboardCaptureActivity : SilentCaptureActivity() {
    override val readsClipboard = true
}
