package com.luna.android.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luna.android.mornye.MornyeVerificationChallenge
import com.luna.android.mornye.matchingVerificationGrant
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography

private const val FALLBACK_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * Centered floating WebView pop-up that lets the user complete source verification
 * (such as Cloudflare Turnstile challenges) and intercepts the `mornye://session-grant` callback.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MornyeVerificationDialog(
    challenge: MornyeVerificationChallenge,
    onVerified: (grant: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val latestOnVerified by rememberUpdatedState(onVerified)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    var submitted by remember(challenge.expectedState) { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val hostLabel = remember(challenge.authUrl) {
        runCatching { Uri.parse(challenge.authUrl).host.orEmpty() }.getOrDefault("")
    }

    fun trySubmitCallback(rawUrl: String): Boolean {
        val grant = matchingVerificationGrant(rawUrl, challenge.expectedState)
        if (grant.isNotEmpty() && !submitted) {
            submitted = true
            latestOnVerified(grant)
            return true
        }
        return false
    }

    Dialog(
        onDismissRequest = { if (!submitted) latestOnDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler { if (!submitted) latestOnDismiss() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA607090C))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f),
                shape = RoundedCornerShape(26.dp),
                color = colors.panel,
                border = BorderStroke(1.dp, colors.line),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.card)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Complete Verification",
                                style = LunaTypography.CardTitle.copy(fontSize = 14.5.sp),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hostLabel.ifBlank { challenge.extensionId },
                                style = LunaTypography.Meta,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.tile)
                                .clickable(role = Role.Button) {
                                    notice = null
                                    webViewRef?.reload()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reload",
                                tint = colors.text,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(challenge.authUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }.onFailure { notice = "Couldn't open external browser." }
                            },
                            shape = LunaShapes.Chip,
                            border = BorderStroke(1.dp, colors.line),
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text("Browser", fontSize = 11.5.sp, color = colors.text, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text.orEmpty()
                                if (!trySubmitCallback(pasted)) {
                                    notice = "Copy the callback link from the verification page, then tap Paste."
                                }
                            },
                            shape = LunaShapes.Chip,
                            border = BorderStroke(1.dp, colors.line),
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text("Paste", fontSize = 11.5.sp, color = colors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.tile)
                                .clickable(role = Role.Button) { if (!submitted) latestOnDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close verification",
                                tint = colors.text,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    notice?.let { msg ->
                        Text(
                            text = msg,
                            style = LunaTypography.Meta,
                            color = colors.warn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.warnBg)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }

                    if (progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = colors.accent,
                            trackColor = colors.tile,
                        )
                    }

                    AndroidView(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        onRelease = { webView ->
                            if (webViewRef === webView) webViewRef = null
                            webView.stopLoading()
                            webView.webChromeClient = null
                            webView.webViewClient = WebViewClient()
                            webView.destroy()
                        },
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewRef = this
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                setBackgroundColor(AndroidColor.parseColor("#16171A"))
                                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

                                val cleanUa = runCatching { WebSettings.getDefaultUserAgent(ctx) }
                                    .getOrNull()
                                    ?.replace("; wv", "")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: FALLBACK_CHROME_UA
                                settings.userAgentString = cleanUa
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.javaScriptCanOpenWindowsAutomatically = true
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.setSupportMultipleWindows(false)
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true

                                val cookies = CookieManager.getInstance()
                                cookies.setAcceptCookie(true)
                                cookies.setAcceptThirdPartyCookies(this, true)
                                cookies.flush()

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    private fun interceptMornye(url: String): Boolean {
                                        if (!url.startsWith("mornye://", ignoreCase = true)) return false
                                        if (!trySubmitCallback(url)) {
                                            notice = "Verification callback state mismatch. Please retry."
                                        }
                                        return true
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean = interceptMornye(request?.url?.toString().orEmpty())

                                    @Suppress("OVERRIDE_DEPRECATION")
                                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                                        interceptMornye(url.orEmpty())

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (interceptMornye(url.orEmpty())) {
                                            view?.stopLoading()
                                        }
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        CookieManager.getInstance().flush()
                                    }
                                }
                                loadUrl(challenge.authUrl)
                            }
                        },
                    )
                }
            }
        }
    }
}
