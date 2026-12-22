package com.luna.android.ui.components

import androidx.compose.ui.res.stringResource
import com.luna.android.R
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.luna.android.appearance.CustomLogo
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Crop a chosen photo and use it as the in-app logo plus a pinned home-screen shortcut.
 * Android cannot replace the launcher icon itself, so the dialog says so.
 */
@Composable
fun PhotoIconDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onDone: (shortcutRequested: Boolean) -> Unit,
    onError: () -> Unit = onDismiss,
) {
    val context = LocalContext.current
    val colors = LunaTheme.colors
    var decodeFailed by remember(uri) { mutableStateOf(false) }
    val source by produceState<Bitmap?>(initialValue = null, uri) {
        val decoded = withContext(Dispatchers.IO) { CustomLogo.decodeFromUri(context, uri, maxSide = 768) }
        decodeFailed = decoded == null
        value = decoded
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val bitmap = source
    val previewZoom = zoom
    var previewBitmap by remember(bitmap) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(bitmap, previewZoom) {
        if (bitmap == null) return@LaunchedEffect
        delay(40)
        previewBitmap = withContext(Dispatchers.Default) {
            CustomLogo.cropToSquare(bitmap, previewZoom, 256)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = { Text(stringResource(R.string.photo_icon_title), style = LunaTypography.CardTitle, color = colors.text) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val preview = previewBitmap
                if (decodeFailed) {
                    Text(stringResource(R.string.photo_icon_unreadable), style = LunaTypography.Meta, color = colors.muted)
                } else if (preview == null) {
                    Text(stringResource(R.string.status_loading), style = LunaTypography.Meta, color = colors.muted)
                } else {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = stringResource(R.string.photo_icon_preview),
                        modifier = Modifier.size(160.dp).clip(CircleShape),
                    )
                }
                if (bitmap != null) {
                    Slider(
                        value = zoom,
                        onValueChange = { zoom = it },
                        valueRange = 1f..3f,
                        colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                    )
                    Text(
                        stringResource(R.string.photo_icon_body),
                        style = LunaTypography.Meta,
                        color = colors.muted,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = bitmap != null && !saving,
                onClick = {
                    val src = bitmap ?: return@TextButton
                    saving = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val logo = CustomLogo.cropToSquare(src, zoom)
                                CustomLogo.save(context, logo)
                                CustomLogo.requestPinnedShortcut(context, logo)
                            }
                        }
                        saving = false
                        result.fold(onSuccess = onDone, onFailure = { onError() })
                    }
                },
            ) { Text(stringResource(R.string.action_apply), color = colors.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = colors.muted) } },
    )
}
