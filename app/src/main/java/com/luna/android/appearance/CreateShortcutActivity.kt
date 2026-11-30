package com.luna.android.appearance

import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import com.luna.android.MainActivity

/**
 * Answers the launcher's "Shortcuts" widget picker (ACTION_CREATE_SHORTCUT). Launchers such as MIUI/HyperOS
 * badge shortcuts pinned through requestPinShortcut with a small app icon; this older picker route is what
 * icon-changer apps use and usually creates the shortcut without that badge. Unverified on HyperOS.
 */
class CreateShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val logo = CustomLogo.load(this)
        if (logo == null) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val adaptive = CustomLogo.toAdaptiveBitmap(logo)
        val launch = Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
        val result = runCatching {
            val info = ShortcutInfo.Builder(this, "luna_photo_shortcut")
                .setShortLabel("Luna")
                .setIntent(launch)
                .setIcon(Icon.createWithAdaptiveBitmap(adaptive))
                .build()
            getSystemService(ShortcutManager::class.java).createShortcutResultIntent(info)
        }.getOrNull() ?: Intent()
        // Legacy extras for launchers that ignore the modern result.
        result.putExtra(Intent.EXTRA_SHORTCUT_INTENT, launch)
        result.putExtra(Intent.EXTRA_SHORTCUT_NAME, "Luna")
        result.putExtra(Intent.EXTRA_SHORTCUT_ICON, adaptive)
        setResult(RESULT_OK, result)
        finish()
    }
}
