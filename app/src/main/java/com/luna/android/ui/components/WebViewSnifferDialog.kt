package com.luna.android.ui.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.util.Locale

private val MEDIA_SNIFF_REGEX = Regex("""\.(mp4|m3u8|webm|jpg|jpeg|png|webp)(\?|$)""", RegexOption.IGNORE_CASE)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewSnifferDialog(
    initialUrl: String = "https://www.instagram.com/",
    onDismiss: () -> Unit,
    onDownloadDetected: (String) -> Unit,
) {
    val colors = LunaTheme.colors
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val detectedUrls = remember { mutableStateListOf<String>() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = LunaShapes.Card,
            color = colors.panel,
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Web & IG Media Sniffer",
                            style = LunaTypography.CardTitle.copy(fontSize = 16.sp),
                            color = colors.text,
                        )
                        Text(
                            text = "Cookies stored locally in WebView · ${detectedUrls.size} media found",
                            style = LunaTypography.Meta,
                            color = colors.muted,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(LunaShapes.Inner)
                            .background(colors.tile)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.text)
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = currentUrl,
                        onValueChange = { currentUrl = it },
                        singleLine = true,
                        shape = LunaShapes.Control,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line,
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text,
                            focusedContainerColor = colors.tile,
                            unfocusedContainerColor = colors.tile,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(LunaShapes.Control)
                            .background(colors.accent)
                            .clickable {
                                val target = currentUrl.trim()
                                if (target.isNotEmpty()) webViewRef?.loadUrl(target)
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Go", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(10.dp))

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(LunaShapes.Tile)
                        .border(1.dp, colors.line, LunaShapes.Tile),
                    factory = { ctx ->
                        CookieManager.getInstance().setAcceptCookie(true)
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val url = request?.url?.toString().orEmpty()
                                    if (url.isNotEmpty() &&
                                        MEDIA_SNIFF_REGEX.containsMatchIn(url.lowercase(Locale.ROOT)) &&
                                        url !in detectedUrls
                                    ) {
                                        post {
                                            if (url !in detectedUrls) detectedUrls.add(0, url)
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }
                            loadUrl(initialUrl)
                            webViewRef = this
                        }
                    },
                )

                if (detectedUrls.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Detected Media",
                        style = LunaTypography.CardTitle,
                        color = colors.accent,
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(128.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(detectedUrls, key = { it }) { mediaUrl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(LunaShapes.Inner)
                                    .background(colors.tile)
                                    .border(1.dp, colors.line, LunaShapes.Inner)
                                    .clickable { onDownloadDetected(mediaUrl) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download",
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = mediaUrl,
                                    style = LunaTypography.Meta,
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
