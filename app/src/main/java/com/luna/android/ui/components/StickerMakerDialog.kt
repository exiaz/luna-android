package com.luna.android.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.R
import com.luna.android.sticker.StickerImage
import com.luna.android.sticker.StickerPackStore
import com.luna.android.sticker.StickerSound
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val STICKER_EMOJIS = listOf("😀", "😂", "😍", "😢", "😡", "👍", "🔥")
private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")

/**
 * Turns a library item into a static WhatsApp sticker, optionally with a sound clip
 * (WhatsApp 2.26.48.10+), and adds the Luna pack to WhatsApp once it has 3 stickers.
 */
@Composable
fun StickerMakerDialog(item: DownloadItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LunaTheme.colors
    val scope = rememberCoroutineScope()
    val store = remember { StickerPackStore.of(context) }
    val mediaUri = remember(item) {
        item.contentUri?.let(Uri::parse) ?: item.localFilePath?.let { Uri.fromFile(File(it)) }
    }
    val isVideo = item.category == MediaCategory.VIDEO
    val isAudio = item.category == MediaCategory.AUDIO
    val hasTimeline = isVideo || isAudio

    var pack by remember { mutableStateOf(store.read()) }
    var pickedImage by remember { mutableStateOf<Uri?>(null) }
    var startMs by remember { mutableFloatStateOf(0f) }
    var lengthMs by remember { mutableFloatStateOf(5_000f) }
    var withSound by remember { mutableStateOf(hasTimeline && StickerSound.isSupported) }
    var emoji by remember { mutableStateOf(STICKER_EMOJIS.first()) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val durationMs by produceState(0L, mediaUri) {
        value = if (hasTimeline && mediaUri != null) withContext(Dispatchers.IO) { StickerImage.durationMs(context, mediaUri) } else 0L
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedImage = uri
    }
    val msgAdded = stringResource(R.string.sticker_added_to_whatsapp)
    val msgRejected = stringResource(R.string.sticker_whatsapp_rejected)
    val addToWhatsApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val error = result.data?.getStringExtra("validation_error")
        status = when {
            result.resultCode == Activity.RESULT_OK -> msgAdded
            error != null -> "$msgRejected: $error"
            else -> null
        }
    }

    // Re-render the preview when the frame position or the chosen image changes.
    LaunchedEffect(mediaUri, pickedImage, startMs.toLong() / 500) {
        delay(150)
        preview = withContext(Dispatchers.IO) {
            val source = pickedImage?.let { StickerImage.loadSource(context, it, isVideo = false, isAudio = false, atMs = 0) }
                ?: mediaUri?.let { StickerImage.loadSource(context, it, isVideo, isAudio, startMs.toLong()) }
            source?.let(StickerImage::fit)
        }
    }

    val msgFailed = stringResource(R.string.sticker_failed)
    val msgSaved = stringResource(R.string.sticker_saved)
    fun save() {
        val image = preview ?: return
        busy = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val webp = StickerImage.encodeWebp(image)
                    val tray = StickerImage.encodeTray(image)
                    val sound = if (withSound && mediaUri != null) {
                        File(context.cacheDir, "sticker_sound.opus").also {
                            StickerSound.encode(context, mediaUri, startMs.toLong(), lengthMs.toLong(), it)
                        }
                    } else {
                        null
                    }
                    store.add(webp, tray, emoji, sound).also { sound?.delete() }
                }
            }
            busy = false
            result.onSuccess { pack = it; status = msgSaved }
                .onFailure { status = "$msgFailed: ${it.message ?: it.javaClass.simpleName}" }
        }
    }

    val msgNoWhatsApp = stringResource(R.string.sticker_no_whatsapp)
    fun launchWhatsApp() {
        val target = WHATSAPP_PACKAGES.firstOrNull { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
        if (target == null) {
            status = msgNoWhatsApp
            return
        }
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
            setPackage(target)
            putExtra("sticker_pack_id", StickerPackStore.IDENTIFIER)
            putExtra("sticker_pack_authority", StickerPackStore.authority(context))
            putExtra("sticker_pack_name", StickerPackStore.NAME)
        }
        try {
            addToWhatsApp.launch(intent)
        } catch (_: ActivityNotFoundException) {
            status = msgNoWhatsApp
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.card,
        title = { Text(stringResource(R.string.sticker_title), style = LunaTypography.CardTitle, color = colors.text) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(180.dp).clip(RoundedCornerShape(16.dp)).background(colors.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = preview
                    if (bitmap != null) {
                        Image(bitmap.asImageBitmap(), contentDescription = stringResource(R.string.sticker_preview), modifier = Modifier.size(170.dp))
                    } else {
                        Text(stringResource(R.string.sticker_no_image), style = LunaTypography.Body, color = colors.muted)
                    }
                }
                TextButton(onClick = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(R.string.sticker_pick_image), color = colors.accent) }

                if (hasTimeline && durationMs > 0) {
                    val maxStart = (durationMs - 1_000).coerceAtLeast(0).toFloat()
                    Text(stringResource(R.string.sticker_start, formatSeconds(startMs)), style = LunaTypography.Body, color = colors.text)
                    Slider(value = startMs.coerceAtMost(maxStart), onValueChange = { startMs = it }, valueRange = 0f..maxOf(maxStart, 1f), enabled = !busy)
                }
                if (hasTimeline) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.sticker_sound), style = LunaTypography.Body, color = colors.text, modifier = Modifier.weight(1f))
                        Switch(checked = withSound, onCheckedChange = { withSound = it }, enabled = StickerSound.isSupported && !busy)
                    }
                    if (!StickerSound.isSupported) {
                        Text(stringResource(R.string.sticker_sound_unsupported), style = LunaTypography.Body, color = colors.muted)
                    } else if (withSound) {
                        Text(stringResource(R.string.sticker_length, formatSeconds(lengthMs)), style = LunaTypography.Body, color = colors.text)
                        Slider(value = lengthMs, onValueChange = { lengthMs = it }, valueRange = 1_000f..StickerSound.MAX_MS.toFloat(), enabled = !busy)
                        Text(stringResource(R.string.sticker_sound_note), style = LunaTypography.Body.copy(fontSize = 12.sp), color = colors.muted)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    STICKER_EMOJIS.forEach { e ->
                        Box(
                            modifier = Modifier.size(32.dp).clip(CircleShape)
                                .background(if (e == emoji) colors.accentSoft else colors.tile)
                                .clickable(role = Role.RadioButton) { emoji = e },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 16.sp) }
                    }
                }
                Text(
                    stringResource(R.string.sticker_pack_count, pack.stickers.size, StickerPackStore.MAX_STICKERS),
                    style = LunaTypography.Body,
                    color = colors.muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = ::launchWhatsApp,
                        enabled = !busy && pack.stickers.size >= StickerPackStore.MIN_STICKERS,
                    ) { Text(stringResource(R.string.sticker_add_to_whatsapp)) }
                    val canClear = !busy && pack.stickers.isNotEmpty()
                    TextButton(
                        onClick = { pack = store.clear(); status = null },
                        enabled = canClear,
                    ) { Text(stringResource(R.string.sticker_clear_pack), color = if (canClear) colors.err else colors.faint) }
                }
                if (pack.stickers.size < StickerPackStore.MIN_STICKERS) {
                    Text(stringResource(R.string.sticker_need_three), style = LunaTypography.Body.copy(fontSize = 12.sp), color = colors.muted)
                }
                status?.let { Text(it, style = LunaTypography.Body, color = colors.text) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = ::save,
                enabled = !busy && preview != null && pack.stickers.size < StickerPackStore.MAX_STICKERS,
            ) { Text(stringResource(if (busy) R.string.sticker_working else R.string.sticker_add_to_pack), color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_close), color = colors.text) }
        },
    )
}

private fun formatSeconds(ms: Float): String = String.format(Locale.ROOT, "%.1f s", ms / 1000f)
