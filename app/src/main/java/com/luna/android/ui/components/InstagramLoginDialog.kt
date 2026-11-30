package com.luna.android.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luna.android.storage.isInstagramSession
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

private const val INSTAGRAM_ORIGIN = "https://www.instagram.com"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InstagramLoginDialog(onSignedIn: () -> Unit, onDismiss: () -> Unit) {
    val colors = LunaTheme.colors
    val latestOnSignedIn by rememberUpdatedState(onSignedIn)
    var notice by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.panel)
                .imePadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().background(colors.card).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.accent)
                }
                Text("Instagram sign-in", style = LunaTypography.CardTitle, color = colors.text)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Only the session cookie is stored, encrypted on this device.",
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Text("Your password is never stored.", style = LunaTypography.Meta, color = colors.muted)
                Text("Nothing leaves your device.", style = LunaTypography.Meta, color = colors.muted)
                Text("Use a spare account.", style = LunaTypography.Meta, color = colors.warn)
                notice?.let { Text(it, style = LunaTypography.Meta, color = colors.warn) }
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                onRelease = { webView ->
                    webView.stopLoading()
                    webView.webViewClient = WebViewClient()
                    webView.destroy()
                },
                factory = { context ->
                    WebView(context).apply {
                        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        val cookies = CookieManager.getInstance()
                        cookies.setAcceptCookie(true)
                        cookies.setAcceptThirdPartyCookies(this, true)

                        webViewClient = object : WebViewClient() {
                            private var notified = false

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                if (request?.isForMainFrame != true) return false
                                if (isAllowedPage(request.url)) return false
                                notice = "Only instagram.com pages can be opened here."
                                return true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (url != null && isAllowedPage(Uri.parse(url))) notice = null
                                notifyIfSignedIn()
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                notifyIfSignedIn()
                            }

                            private fun isAllowedPage(url: Uri): Boolean {
                                val host = url.host.orEmpty()
                                return url.scheme == "https" &&
                                    (host == "instagram.com" || host.endsWith(".instagram.com"))
                            }

                            private fun notifyIfSignedIn() {
                                if (notified || !isInstagramSession(cookies.getCookie(INSTAGRAM_ORIGIN))) return
                                notified = true
                                latestOnSignedIn()
                            }
                        }
                        loadUrl("$INSTAGRAM_ORIGIN/accounts/login/")
                    }
                },
            )
        }
    }
}
