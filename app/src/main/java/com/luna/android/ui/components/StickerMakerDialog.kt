package com.luna.android.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.R
import com.luna.android.sticker.StickerEntry
import com.luna.android.sticker.StickerImage
import com.luna.android.sticker.StickerPackStore
import com.luna.android.sticker.StickerSound
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val STICKER_EMOJIS = listOf("😀", "😂", "😍", "🔥", "👍", "😭", "😡", "🤯", "❤️", "🎵")
private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")

private data class StickerStatusMessage(val text: String, val isError: Boolean)

private data class PickedVisualSource(
    val uri: Uri,
    val isVideo: Boolean,
    val isAudio: Boolean,
)

/**
 * Turns a Luna library item OR any photo, video, or audio picked from the phone's gallery/storage
 * into a static 512x512 WhatsApp sticker, optionally with a sound clip (WhatsApp 2.26.48.10+),
 * and lets users manage and export the Luna sticker pack to WhatsApp.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerMakerDialog(
    item: DownloadItem?,
    onDismiss: () -> Unit,
    onPackChanged: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val colors = LunaTheme.colors
    val scope = rememberCoroutineScope()
    val store = remember { StickerPackStore.of(context) }

    val initialMediaUri = remember(item) {
        item?.contentUri?.let(Uri::parse) ?: item?.localFilePath?.let { Uri.fromFile(File(it)) }
    }
    val initialVisual = remember(item, initialMediaUri) {
        initialMediaUri?.let { uri ->
            PickedVisualSource(
                uri = uri,
                isVideo = item?.category == MediaCategory.VIDEO,
                isAudio = item?.category == MediaCategory.AUDIO,
            )
        }
    }
    val initialAudioUri = remember(item, initialMediaUri) {
        if (item != null && (item.category == MediaCategory.VIDEO || item.category == MediaCategory.AUDIO)) {
            initialMediaUri
        } else {
            null
        }
    }

    var pack by remember { mutableStateOf(store.read()) }
    var visualSource by remember(item) { mutableStateOf(initialVisual) }
    var audioSourceUri by remember(item) { mutableStateOf(initialAudioUri) }
    var sourceLabel by remember(item) { mutableStateOf(item?.name) }
    var cropSquare by remember(item) { mutableStateOf(item?.category == MediaCategory.VIDEO) }
    var startMs by remember(item) { mutableFloatStateOf(0f) }
    var lengthMs by remember(item) { mutableFloatStateOf(5_000f) }
    var withSound by remember(item) { mutableStateOf(initialAudioUri != null && StickerSound.isSupported) }
    var emoji by remember { mutableStateOf(STICKER_EMOJIS.first()) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var loadingPreview by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<StickerStatusMessage?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val hasEditor = visualSource != null || audioSourceUri != null
    val isVideoVisual = visualSource?.isVideo == true
    val timelineUri = when {
        isVideoVisual -> visualSource?.uri
        audioSourceUri != null -> audioSourceUri
        else -> null
    }
    val hasTimeline = timelineUri != null
    val canAttachSound = audioSourceUri != null

    // Live audio clip preview player (released on scrub or dialog close).
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playStopJob by remember { mutableStateOf<Job?>(null) }
    var isPlayingPreview by remember { mutableStateOf(false) }

    fun stopAudioPreview() {
        playStopJob?.cancel()
        playStopJob = null
        player?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        player = null
        isPlayingPreview = false
    }

    DisposableEffect(Unit) {
        onDispose { stopAudioPreview() }
    }

    LaunchedEffect(confirmClear) {
        if (confirmClear) {
            delay(3_500)
            confirmClear = false
        }
    }

    val durationMs by produceState(0L, timelineUri) {
        value = if (timelineUri != null) {
            withContext(Dispatchers.IO) { StickerImage.durationMs(context, timelineUri) }
        } else {
            0L
        }
    }

    val maxStartMs = if (durationMs > 0L) (durationMs - 1_000L).coerceAtLeast(0L).toFloat() else 0f
    val clampedStartMs = startMs.coerceIn(0f, maxStartMs)
    val maxSoundLengthMs = if (durationMs > 0L) {
        minOf(StickerSound.MAX_MS, (durationMs - clampedStartMs.toLong()).coerceAtLeast(1_000L)).toFloat()
    } else {
        StickerSound.MAX_MS.toFloat()
    }
    val effectiveLengthMs = lengthMs.coerceIn(1_000f, maxSoundLengthMs)

    fun toggleAudioPreview() {
        if (isPlayingPreview) {
            stopAudioPreview()
            return
        }
        val uri = audioSourceUri ?: return
        stopAudioPreview()
        val startAt = clampedStartMs.toInt()
        val clipDuration = effectiveLengthMs.toLong()
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    MediaPlayer().apply {
                        setDataSource(context, uri)
                        prepare()
                        seekTo(startAt)
                    }
                }.getOrNull()
            }
            if (prepared == null) return@launch
            player = prepared
            isPlayingPreview = true
            prepared.setOnCompletionListener { stopAudioPreview() }
            runCatching { prepared.start() }.onFailure { stopAudioPreview() }
            playStopJob = scope.launch {
                delay(clipDuration)
                stopAudioPreview()
            }
        }
    }

    // Pick any Photo or Video from the device gallery (Android Photo Picker).
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopAudioPreview()
        status = null
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val pickedIsVideo = mime.startsWith("video/")
        val keepingSeparateAudio = !pickedIsVideo && audioSourceUri != null && visualSource?.isAudio == true
        visualSource = PickedVisualSource(uri = uri, isVideo = pickedIsVideo, isAudio = false)
        if (pickedIsVideo) {
            audioSourceUri = uri
            withSound = StickerSound.isSupported
            cropSquare = true
            startMs = 0f
            lengthMs = 5_000f
        } else if (!keepingSeparateAudio) {
            // Fresh photo selected: keep audio only if user previously picked an audio-only track for it.
            if (audioSourceUri == initialMediaUri && initialVisual?.isVideo == true) {
                audioSourceUri = null
                withSound = false
            }
            cropSquare = false
        }
        scope.launch {
            val resolvedName = withContext(Dispatchers.IO) { queryDisplayName(context, uri) }
            if (!keepingSeparateAudio && resolvedName != null) {
                sourceLabel = resolvedName
            }
        }
    }

    // Pick any Audio file from device storage (MP3, M4A, FLAC, WAV, OGG, etc.).
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopAudioPreview()
        status = null
        audioSourceUri = uri
        withSound = StickerSound.isSupported
        startMs = 0f
        lengthMs = 5_000f
        if (visualSource == null) {
            visualSource = PickedVisualSource(uri = uri, isVideo = false, isAudio = true)
        }
        scope.launch {
            val resolvedName = withContext(Dispatchers.IO) { queryDisplayName(context, uri) }
            if (resolvedName != null && (sourceLabel.isNullOrBlank() || visualSource?.uri == uri)) {
                sourceLabel = resolvedName
            }
        }
    }

    val msgAdded = stringResource(R.string.sticker_added_to_whatsapp)
    val msgRejected = stringResource(R.string.sticker_whatsapp_rejected)
    val addToWhatsApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val error = result.data?.getStringExtra("validation_error")
        status = when {
            result.resultCode == Activity.RESULT_OK -> StickerStatusMessage(msgAdded, isError = false)
            error != null -> StickerStatusMessage("$msgRejected: $error", isError = true)
            else -> null
        }
    }

    // Re-render the preview when visual source, framing mode, or video frame position changes.
    LaunchedEffect(visualSource, cropSquare, if (isVideoVisual) clampedStartMs.toLong() / 250 else 0L) {
        val currentVisual = visualSource
        if (currentVisual == null) {
            preview = null
            loadingPreview = false
            return@LaunchedEffect
        }
        loadingPreview = true
        delay(100)
        preview = withContext(Dispatchers.IO) {
            val source = StickerImage.loadSource(
                context = context,
                uri = currentVisual.uri,
                isVideo = currentVisual.isVideo,
                isAudio = currentVisual.isAudio,
                atMs = if (currentVisual.isVideo) clampedStartMs.toLong() else 0L,
            )
            source?.let { StickerImage.fit(it, cropSquare = cropSquare) }
        }
        loadingPreview = false
    }

    // Load cached thumbnails of stickers currently in the pack.
    val packThumbs by produceState<Map<String, ImageBitmap>>(emptyMap(), pack.version) {
        value = withContext(Dispatchers.IO) {
            pack.stickers.mapNotNull { entry ->
                val f = store.file(entry.image)
                if (!f.isFile) return@mapNotNull null
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(f.absolutePath, opts)?.asImageBitmap()?.let { entry.image to it }
            }.toMap()
        }
    }

    val msgFailed = stringResource(R.string.sticker_failed)
    val msgSaved = stringResource(R.string.sticker_saved)
    fun save() {
        val image = preview ?: return
        stopAudioPreview()
        busy = true
        confirmClear = false
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val webp = StickerImage.encodeAnimatedStaticWebp(image)
                    val tray = StickerImage.encodeTray(image)
                    val soundUri = audioSourceUri
                    val sound = if (withSound && soundUri != null) {
                        File(context.cacheDir, "sticker_sound.opus").also {
                            StickerSound.encode(context, soundUri, clampedStartMs.toLong(), effectiveLengthMs.toLong(), it)
                        }
                    } else {
                        null
                    }
                    store.add(webp, tray, emoji, sound).also { sound?.delete() }
                }
            }
            busy = false
            result.onSuccess { updated ->
                pack = updated
                onPackChanged(updated.stickers.size)
                status = StickerStatusMessage(msgSaved, isError = false)
            }.onFailure { err ->
                status = StickerStatusMessage("$msgFailed: ${err.message ?: err.javaClass.simpleName}", isError = true)
            }
        }
    }

    fun removeOne(entry: StickerEntry) {
        if (busy) return
        confirmClear = false
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                val removingFirst = pack.stickers.firstOrNull()?.image == entry.image
                val replacementTray = if (removingFirst && pack.stickers.size > 1) {
                    val nextFile = store.file(pack.stickers[1].image)
                    runCatching {
                        BitmapFactory.decodeFile(nextFile.absolutePath)?.let(StickerImage::encodeTray)
                    }.getOrNull()
                } else {
                    null
                }
                store.remove(entry.image, replacementTray)
            }
            pack = updated
            onPackChanged(updated.stickers.size)
            status = null
        }
    }

    val msgNoWhatsApp = stringResource(R.string.sticker_no_whatsapp)
    fun launchWhatsApp() {
        stopAudioPreview()
        val target = WHATSAPP_PACKAGES.firstOrNull { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
        if (target == null) {
            status = StickerStatusMessage(msgNoWhatsApp, isError = true)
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
            status = StickerStatusMessage(msgNoWhatsApp, isError = true)
        }
    }

    val packReady = pack.stickers.size >= StickerPackStore.MIN_STICKERS
    val packFull = pack.stickers.size >= StickerPackStore.MAX_STICKERS
    val needCount = (StickerPackStore.MIN_STICKERS - pack.stickers.size).coerceAtLeast(0)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = colors.panel,
        scrimColor = Color(0xA607090C),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0x44FFFFFF)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            // Pinned header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 14.dp, top = 4.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(if (hasEditor) R.string.sticker_title else R.string.sticker_pack_title),
                        style = LunaTypography.PageTitle.copy(fontSize = 20.sp),
                        color = colors.text,
                    )
                    sourceLabel?.takeIf { it.isNotBlank() }?.let { name ->
                        Text(
                            text = name,
                            style = LunaTypography.Meta,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.tile)
                        .clickable(enabled = !busy, role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = colors.text,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rule))

            // Scrollable body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (hasEditor) {
                    // Preview stage + Fit/Fill & Device Gallery / Audio controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(144.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, colors.line, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            TransparencyCheckerboard(modifier = Modifier.fillMaxSize())
                            val bitmap = preview
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.sticker_preview),
                                    modifier = Modifier.fillMaxSize().padding(4.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            } else if (!loadingPreview) {
                                Text(
                                    text = stringResource(R.string.sticker_no_image),
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                            if (loadingPreview) {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(Color(0x66000000)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Fit vs Fill segmented toggle
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(LunaShapes.Control)
                                    .background(colors.card)
                                    .border(1.dp, colors.line, LunaShapes.Control)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                FramingOption(
                                    label = stringResource(R.string.sticker_fit),
                                    selected = !cropSquare,
                                    enabled = !busy,
                                    onClick = { cropSquare = false },
                                    modifier = Modifier.weight(1f),
                                )
                                FramingOption(
                                    label = stringResource(R.string.sticker_fill),
                                    selected = cropSquare,
                                    enabled = !busy,
                                    onClick = { cropSquare = true },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                    )
                                },
                                enabled = !busy,
                                shape = LunaShapes.Control,
                                border = BorderStroke(1.dp, colors.line),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                            ) {
                                Icon(
                                    imageVector = LunaIcons.Image,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (preview == null) R.string.sticker_choose_image else R.string.sticker_pick_gallery,
                                    ),
                                    color = colors.text,
                                    style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (StickerSound.isSupported && !isVideoVisual) {
                                OutlinedButton(
                                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                    enabled = !busy,
                                    shape = LunaShapes.Control,
                                    border = BorderStroke(1.dp, colors.line),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                ) {
                                    Icon(
                                        imageVector = LunaIcons.MusicNote,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.sticker_add_audio_file),
                                        color = colors.text,
                                        style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Clip & sound card (videos & audio from Luna OR phone gallery/storage)
                    if (hasTimeline || canAttachSound) {
                        LunaCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = LunaShapes.Tile,
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.sticker_clip_section),
                                        style = LunaTypography.CardTitle,
                                        color = colors.text,
                                    )
                                    if (durationMs > 0L) {
                                        val rangeLabel = if (withSound && StickerSound.isSupported && canAttachSound) {
                                            "${formatClock(clampedStartMs)} – ${formatClock(clampedStartMs + effectiveLengthMs)} / ${formatClock(durationMs.toFloat())}"
                                        } else {
                                            "${formatClock(clampedStartMs)} / ${formatClock(durationMs.toFloat())}"
                                        }
                                        Text(
                                            text = rangeLabel,
                                            style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                            color = colors.accent,
                                        )
                                    }
                                }
                                if (withSound && StickerSound.isSupported && audioSourceUri != null) {
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 40.dp)
                                            .clip(LunaShapes.Control)
                                            .background(if (isPlayingPreview) colors.accent else colors.tile)
                                            .border(
                                                1.dp,
                                                if (isPlayingPreview) colors.accent else colors.line,
                                                LunaShapes.Control,
                                            )
                                            .clickable(enabled = !busy, role = Role.Button) { toggleAudioPreview() }
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingPreview) LunaIcons.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = if (isPlayingPreview) colors.onAccent else colors.accent,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = stringResource(
                                                if (isPlayingPreview) R.string.sticker_stop_preview else R.string.sticker_play_preview,
                                            ),
                                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                            color = if (isPlayingPreview) colors.onAccent else colors.text,
                                        )
                                    }
                                }
                            }

                            if (durationMs > 0L) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.sticker_start, formatClock(clampedStartMs)),
                                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                        color = colors.muted,
                                    )
                                    Text(
                                        text = formatClock(durationMs.toFloat()),
                                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                        color = colors.faint,
                                    )
                                }
                                Slider(
                                    value = clampedStartMs,
                                    onValueChange = {
                                        stopAudioPreview()
                                        startMs = it
                                    },
                                    valueRange = 0f..maxOf(maxStartMs, 1f),
                                    enabled = !busy && maxStartMs > 0f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = colors.accent,
                                        activeTrackColor = colors.accent,
                                        inactiveTrackColor = colors.tile,
                                    ),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.sticker_sound),
                                    style = LunaTypography.Body,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = withSound,
                                    onCheckedChange = {
                                        stopAudioPreview()
                                        withSound = it
                                    },
                                    enabled = StickerSound.isSupported && canAttachSound && !busy,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccent,
                                        checkedTrackColor = colors.accent,
                                        uncheckedThumbColor = colors.muted,
                                        uncheckedTrackColor = colors.tile,
                                        uncheckedBorderColor = colors.line,
                                    ),
                                )
                            }

                            if (!StickerSound.isSupported) {
                                Text(
                                    text = stringResource(R.string.sticker_sound_unsupported),
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                )
                            } else if (withSound && canAttachSound) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.sticker_length, formatSeconds(effectiveLengthMs)),
                                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                        color = colors.muted,
                                    )
                                    Text(
                                        text = "max ${formatSeconds(maxSoundLengthMs)}",
                                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                                        color = colors.faint,
                                    )
                                }
                                Slider(
                                    value = effectiveLengthMs,
                                    onValueChange = {
                                        stopAudioPreview()
                                        lengthMs = it
                                    },
                                    valueRange = 1_000f..maxOf(maxSoundLengthMs, 1_000f),
                                    enabled = !busy && maxSoundLengthMs > 1_000f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = colors.accent,
                                        activeTrackColor = colors.accent,
                                        inactiveTrackColor = colors.tile,
                                    ),
                                )
                                Text(
                                    text = stringResource(R.string.sticker_sound_note),
                                    style = LunaTypography.Meta,
                                    color = colors.faint,
                                )
                            }
                        }
                    }

                    // Emoji selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.sticker_emoji_label),
                            style = LunaTypography.Meta.copy(fontSize = 12.sp),
                            color = colors.muted,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            STICKER_EMOJIS.forEach { e ->
                                val selected = e == emoji
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) colors.accentSoft else colors.card)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) colors.accent else colors.line,
                                            shape = CircleShape,
                                        )
                                        .clickable(enabled = !busy, role = Role.RadioButton) { emoji = e }
                                        .semantics { contentDescription = e },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(e, fontSize = 19.sp)
                                }
                            }
                        }
                    }
                } else {
                    // Direct device-library picker card (Photo/Video from Gallery + Audio from Storage)
                    LunaCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = LunaShapes.Tile,
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sticker_gallery_hint),
                            style = LunaTypography.Body,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                    )
                                },
                                enabled = !busy && !packFull,
                                shape = LunaShapes.Control,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.onAccent,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                            ) {
                                Icon(LunaIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.sticker_pick_gallery),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                            if (StickerSound.isSupported) {
                                OutlinedButton(
                                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                    enabled = !busy && !packFull,
                                    shape = LunaShapes.Control,
                                    border = BorderStroke(1.dp, colors.line),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Icon(
                                        LunaIcons.MusicNote,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.sticker_pick_audio),
                                        color = colors.text,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // Visual Pack Tray
                LunaCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = LunaShapes.Tile,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sticker_pack_count, pack.stickers.size, StickerPackStore.MAX_STICKERS),
                                style = LunaTypography.CardTitle,
                                color = colors.text,
                            )
                            Text(
                                text = if (packReady) {
                                    stringResource(R.string.sticker_ready_whatsapp)
                                } else {
                                    stringResource(R.string.sticker_need_more, needCount)
                                },
                                style = LunaTypography.Meta,
                                color = if (packReady) colors.ok else colors.muted,
                            )
                        }
                        if (pack.stickers.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(LunaShapes.Chip)
                                    .background(if (confirmClear) colors.errBg else colors.tile)
                                    .border(
                                        1.dp,
                                        if (confirmClear) colors.err else colors.line,
                                        LunaShapes.Chip,
                                    )
                                    .clickable(enabled = !busy, role = Role.Button) {
                                        if (!confirmClear) {
                                            confirmClear = true
                                        } else {
                                            confirmClear = false
                                            pack = store.clear()
                                            onPackChanged(0)
                                            status = null
                                        }
                                    }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(if (confirmClear) R.string.sticker_clear_confirm else R.string.sticker_clear_pack),
                                    style = LunaTypography.Chip,
                                    color = colors.err,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(pack.stickers, key = { it.image }) { entry ->
                            PackStickerTile(
                                entry = entry,
                                thumb = packThumbs[entry.image],
                                enabled = !busy,
                                onRemove = { removeOne(entry) },
                            )
                        }
                        if (pack.stickers.size < StickerPackStore.MIN_STICKERS) {
                            items(StickerPackStore.MIN_STICKERS - pack.stickers.size) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.panel)
                                        .border(1.dp, colors.rule, RoundedCornerShape(14.dp))
                                        .clickable(enabled = !busy && !packFull, role = Role.Button) {
                                            mediaPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = stringResource(R.string.sticker_pick_gallery),
                                        tint = colors.faint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pinned footer with inline feedback & clear CTA hierarchy
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rule))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                status?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LunaShapes.Inner)
                            .background(if (msg.isError) colors.errBg else colors.okBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = msg.text,
                            style = LunaTypography.Meta.copy(fontSize = 12.sp),
                            color = if (msg.isError) colors.err else colors.ok,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (hasEditor) {
                        Button(
                            onClick = ::save,
                            enabled = !busy && preview != null && !packFull,
                            shape = LunaShapes.Control,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent,
                                disabledContainerColor = colors.tile,
                                disabledContentColor = colors.faint,
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.onAccent,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = stringResource(if (busy) R.string.sticker_working else R.string.sticker_add_to_pack),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }

                    val exportPrimary = !hasEditor && packReady
                    if (exportPrimary) {
                        Button(
                            onClick = ::launchWhatsApp,
                            enabled = !busy && packReady,
                            shape = LunaShapes.Control,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent,
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sticker_add_to_whatsapp),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = ::launchWhatsApp,
                            enabled = !busy && packReady,
                            shape = LunaShapes.Control,
                            border = BorderStroke(1.dp, if (packReady) colors.ok else colors.line),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (packReady) colors.okBg else Color.Transparent,
                                contentColor = if (packReady) colors.ok else colors.faint,
                                disabledContentColor = colors.faint,
                            ),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sticker_add_to_whatsapp),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
    }
}.getOrNull()

@Composable
private fun FramingOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(LunaShapes.Control)
            .background(if (selected) colors.accent else Color.Transparent)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip.copy(fontSize = 12.sp),
            color = if (selected) colors.onAccent else colors.muted,
            maxLines = 1,
        )
    }
}

@Composable
private fun PackStickerTile(
    entry: StickerEntry,
    thumb: ImageBitmap?,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val colors = LunaTheme.colors
    val removeLabel = stringResource(R.string.sticker_remove_one)
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.tile)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp)),
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        }
        if (entry.sound != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC141C0B)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = LunaIcons.MusicNote,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
        Text(
            text = entry.emoji,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(3.dp),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0xCC0D0E12))
                .clickable(enabled = enabled, role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = removeLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = colors.text,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun TransparencyCheckerboard(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val tile = 10.dp.toPx()
        val a = Color(0xFF212329)
        val b = Color(0xFF2B2E37)
        val cols = (size.width / tile).toInt() + 1
        val rows = (size.height / tile).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) a else b,
                    topLeft = Offset(c * tile, r * tile),
                    size = Size(tile, tile),
                )
            }
        }
    }
}

private fun formatSeconds(ms: Float): String = String.format(Locale.ROOT, "%.1f s", ms / 1000f)

private fun formatClock(ms: Float): String {
    val totalTenths = (ms / 100f).toInt().coerceAtLeast(0)
    val mins = totalTenths / 600
    val secs = (totalTenths % 600) / 10
    val tenths = totalTenths % 10
    return String.format(Locale.ROOT, "%d:%02d.%d", mins, secs, tenths)
}
