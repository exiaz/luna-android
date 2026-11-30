package com.luna.android

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.luna.android.ui.LunaApp
import com.luna.android.ui.theme.LunaTheme

class MainActivity : ComponentActivity() {
    private val pendingGrabUrl = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (savedInstanceState == null) {
            pendingGrabUrl.value = intent?.getStringExtra(EXTRA_GRAB_URL)?.takeIf { it.isNotBlank() }
        }
        val container = (application as LunaApplication).container
        setContent {
            LunaTheme {
                LunaApp(
                    appContainer = container,
                    initialGrabUrl = pendingGrabUrl.value,
                    onConsumeGrabUrl = { pendingGrabUrl.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = intent.getStringExtra(EXTRA_GRAB_URL)?.takeIf { it.isNotBlank() }
        if (url != null) {
            pendingGrabUrl.value = url
        }
    }

    companion object {
        const val EXTRA_GRAB_URL = "com.luna.android.extra.GRAB_URL"
    }
}
