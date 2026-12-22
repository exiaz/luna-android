package com.luna.android.ui.components

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.luna.android.R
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
import com.luna.android.storage.SocialPlatform
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

/**
 * Shows the platform's official login page in a plain WebView (default user agent, no script injection, no form
 * automation). When a session cookie appears, [onSignedIn] receives the cookie headers keyed by origin.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SocialLoginDialog(
    platform: SocialPlatform,
    onSignedIn: (cookiesByOrigin: Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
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
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = colors.accent)
                }
                Text(stringResource(R.string.login_title, platform.label), style = LunaTypography.CardTitle, color = colors.text)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.login_official_note, platform.label),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Text(
                    stringResource(R.string.login_cookie_note),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Text(
                    stringResource(R.string.login_terms_note),
                    style = LunaTypography.Meta,
                    color = colors.warn,
                )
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
                                notice = context.getString(R.string.login_only_pages, platform.label)
                                return true
                            }

                            // Form POSTs skip shouldOverrideUrlLoading, so block off-platform main-frame loads here too.
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): android.webkit.WebResourceResponse? =
                                if (request?.isForMainFrame == true && !isAllowedPage(request.url)) {
                                    android.webkit.WebResourceResponse("text/plain", "utf-8", null)
                                } else {
                                    null
                                }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (url != null && isAllowedPage(Uri.parse(url))) notice = null
                                notifyIfSignedIn()
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                notifyIfSignedIn()
                            }

                            private fun isAllowedPage(url: Uri): Boolean =
                                url.scheme == "https" && platform.ownsHost(url.host)

                            private fun notifyIfSignedIn() {
                                if (notified) return
                                val byOrigin = platform.origins
                                    .mapNotNull { origin -> cookies.getCookie(origin)?.let { origin to it } }
                                    .toMap()
                                if (!platform.hasSession(byOrigin.values)) return
                                notified = true
                                latestOnSignedIn(byOrigin)
                            }
                        }
                        loadUrl(platform.loginUrl)
                    }
                },
            )
        }
    }
}
