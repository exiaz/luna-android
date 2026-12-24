package com.luna.android.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.Surface
import android.view.TextureView
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luna.android.R
import com.luna.android.extractor.UrlExtractor
import com.luna.android.sticker.ScrubFrames
import com.luna.android.sticker.ScrubTimeline
import com.luna.android.sticker.StickerAnimated
import com.luna.android.sticker.StickerEntry
import com.luna.android.sticker.StickerImage
import com.luna.android.sticker.StickerPackStore
import com.luna.android.sticker.StickerSound
import com.luna.android.sticker.StickerTransform
import com.luna.android.ui.components.LocalMediaThumbnail
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaCard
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val STUDIO_EMOJIS = listOf("😀", "😂", "😍", "🔥", "👍", "😭", "😡", "🤯", "❤️", "🎵")
private val STUDIO_WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
private val STUDIO_MEDIA_CATEGORIES = setOf(MediaCategory.PHOTO, MediaCategory.VIDEO, MediaCategory.AUDIO)
private val DIRECT_MEDIA_EXTENSIONS = setOf(
    "mp4", "webm", "mov", "mkv", "gif", "jpg", "jpeg", "png", "webp", "mp3", "m4a", "wav", "ogg", "opus",
)

private const val SCRUB_SETTLE_MS = 120L

private data class StudioStatus(val text: String, val isError: Boolean)

private data class StudioVisualSource(
    val uri: Uri,
    val isVideo: Boolean,
    val isAudio: Boolean,
)

/**
 * Dedicated full-screen Sticker Maker Studio:
 * - Single unified WhatsApp pack ("Luna") mixing moving video stickers, static photo stickers
 *   (auto-wrapped as 2-frame animated WebP), and optional Opus audio clips.
 * - Automatic clipboard link detection + inline link import (downloads & auto-loads right here).
 * - Fast 1-pass animated encoding with live progress and clear max-duration caps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerStudioScreen(
    initialItem: DownloadItem? = null,
    lunaLibraryItems: List<DownloadItem> = emptyList(),
    activeDownloads: List<DownloadItem> = emptyList(),
    isImportingLink: Boolean = false,
    onImportUrl: (String) -> Unit = {},
    onConsumeInitialItem: () -> Unit = {},
    onPackChanged: (Int) -> Unit = {},
    onEditorOpenChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val colors = LunaTheme.colors
    val scope = rememberCoroutineScope()
    var packIds by remember { mutableStateOf(StickerPackStore.listPackIds(context)) }
    var activePackId by rememberSaveable { mutableStateOf(StickerPackStore.IDENTIFIER) }
    val resolvedPackId = if (activePackId in packIds) activePackId else StickerPackStore.IDENTIFIER
    val store = remember(resolvedPackId) { StickerPackStore.ofId(context, resolvedPackId) }

    var pack by remember(resolvedPackId) { mutableStateOf(store.read()) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var visualSource by remember { mutableStateOf<StudioVisualSource?>(null) }
    var audioSourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceLabel by remember { mutableStateOf<String?>(null) }
    var animatedStickerMode by remember { mutableStateOf(false) }
    var cropSquare by remember { mutableStateOf(false) }
    var stickerTransform by remember { mutableStateOf(StickerTransform.IDENTITY) }
    var startMs by remember { mutableFloatStateOf(0f) }
    var lengthMs by remember { mutableFloatStateOf(4_000f) }
    var scrubPositionMs by remember { mutableStateOf<Int?>(null) }
    var livePlayheadMs by remember { mutableStateOf<Int?>(null) }
    // Position of the prepared frame on screen; it stays until the exact frame is ready.
    var scrubHoldMs by remember { mutableStateOf<Int?>(null) }
    var dragPrecision by remember { mutableStateOf<Float?>(null) }
    var frameStepJob by remember { mutableStateOf<Job?>(null) }
    var withSound by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf(STUDIO_EMOJIS.first()) }
    var sourceBitmap by remember(visualSource) { mutableStateOf<Bitmap?>(null) }
    // Reported by the player, so framing also works when no still frame could be read.
    var videoSize by remember(visualSource) { mutableStateOf<IntSize?>(null) }
    var videoFirstFrameReady by remember { mutableStateOf(false) }
    var loadingPreview by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var encodeProgress by remember { mutableFloatStateOf(0f) }
    var encodeStage by remember { mutableStateOf(StickerAnimated.Stage.EXTRACTING) }
    var status by remember { mutableStateOf<StudioStatus?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var showLunaShelf by remember { mutableStateOf(false) }
    var editingSheetEntry by remember { mutableStateOf<StickerEntry?>(null) }
    var replacingEntry by remember { mutableStateOf<StickerEntry?>(null) }
    var soundUpdateTarget by remember { mutableStateOf<StickerEntry?>(null) }
    var rawExistingAnimatedWebp by remember { mutableStateOf<ByteArray?>(null) }
    var isInWhatsApp by remember { mutableStateOf(false) }

    // Clipboard link detection & inline link importer
    var showLinkBar by remember { mutableStateOf(false) }
    var linkInput by rememberSaveable { mutableStateOf("") }
    var detectedLink by remember { mutableStateOf<String?>(null) }
    var dismissedLink by rememberSaveable { mutableStateOf<String?>(null) }

    val eligibleLunaItems = remember(lunaLibraryItems) {
        lunaLibraryItems.filter { it.category in STUDIO_MEDIA_CATEGORIES }
    }

    // Live audio clip preview player
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playStopJob by remember { mutableStateOf<Job?>(null) }
    var isPlayingPreview by remember { mutableStateOf(false) }
    var isScreenResumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isScreenResumed = true
            else if (event == Lifecycle.Event.ON_PAUSE) isScreenResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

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

    val msgLinkReady = stringResource(R.string.sticker_link_ready)

    fun loadLunaItem(item: DownloadItem, fromLink: Boolean = false) {
        val uri = item.contentUri?.let(Uri::parse) ?: item.localFilePath?.let { Uri.fromFile(File(it)) } ?: return
        stopAudioPreview()
        scrubPositionMs = null
        scrubHoldMs = null
        rawExistingAnimatedWebp = null
        status = if (fromLink) StudioStatus(msgLinkReady, isError = false) else null
        val isVideo = item.category == MediaCategory.VIDEO
        val isAudio = item.category == MediaCategory.AUDIO
        visualSource = StudioVisualSource(uri = uri, isVideo = isVideo, isAudio = isAudio)
        audioSourceUri = if (isVideo || isAudio) uri else null
        sourceLabel = item.name
        animatedStickerMode = isVideo
        cropSquare = isVideo
        stickerTransform = StickerTransform.IDENTITY
        videoFirstFrameReady = false
        startMs = 0f
        lengthMs = if (isVideo) 4_000f else 5_000f
        withSound = (isVideo || isAudio) && StickerSound.isSupported
        showLunaShelf = false
        showLinkBar = false
    }

    // Auto-detect supported media/social links in clipboard when opening or returning to Sticker Maker.
    DisposableEffect(lifecycleOwner, context, dismissedLink) {
        val handler = Handler(Looper.getMainLooper())
        fun inspectClipboard(): Boolean {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val raw = runCatching { cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
            if (raw.isNullOrBlank()) return false
            val candidate = extractStickerSupportedUrl(raw)
            if (candidate != null && candidate != dismissedLink) {
                detectedLink = candidate
            }
            return true
        }
        handler.postDelayed({
            if (!inspectClipboard()) {
                handler.postDelayed({ inspectClipboard() }, 350L)
            }
        }, 120L)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({
                    if (!inspectClipboard()) {
                        handler.postDelayed({ inspectClipboard() }, 350L)
                    }
                }, 220L)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            handler.removeCallbacksAndMessages(null)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(initialItem) {
        if (initialItem != null) {
            loadLunaItem(initialItem, fromLink = true)
            onConsumeInitialItem()
        }
    }

    LaunchedEffect(pack.stickers.size, packIds.size) {
        onPackChanged(StickerPackStore.totalStickerCount(context))
    }

    LaunchedEffect(isScreenResumed, resolvedPackId, pack.version) {
        if (!isScreenResumed) return@LaunchedEffect
        isInWhatsApp = withContext(Dispatchers.IO) {
            STUDIO_WHATSAPP_PACKAGES.any { pkg -> StickerPackStore.isAddedInWhatsApp(context, pkg, resolvedPackId) }
        }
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

    val hasEditor = visualSource != null || audioSourceUri != null
    val isVideoVisual = visualSource?.isVideo == true
    val isAnimatedOutput = isVideoVisual && animatedStickerMode
    val mediaReady = sourceBitmap != null || (isAnimatedOutput && videoSize != null)
    LaunchedEffect(hasEditor) { onEditorOpenChanged(hasEditor) }
    val timelineUri = when {
        isVideoVisual -> visualSource?.uri
        audioSourceUri != null -> audioSourceUri
        else -> null
    }
    val hasTimeline = timelineUri != null
    val canAttachSound = audioSourceUri != null

    val durationMs by produceState(0L, timelineUri) {
        value = if (timelineUri != null) {
            withContext(Dispatchers.IO) { StickerImage.durationMs(context, timelineUri) }
        } else {
            0L
        }
    }

    val scrubTimeline = remember(visualSource?.uri, isVideoVisual, durationMs) {
        if (isVideoVisual && durationMs > 0L) ScrubTimeline<ImageBitmap>(durationMs) else null
    }
    var scrubTimelineReady by remember(scrubTimeline) { mutableStateOf(false) }
    LaunchedEffect(scrubTimeline, busy, isScreenResumed) {
        val uri = visualSource?.uri
        if (scrubTimeline == null || uri == null || busy || !isScreenResumed || scrubTimeline.complete) return@LaunchedEffect
        delay(300)
        withContext(Dispatchers.IO) { ScrubFrames.fill(context, uri, scrubTimeline) { isActive } }
        scrubTimelineReady = scrubTimeline.complete
    }
    val scrubFrame = remember(scrubTimeline, scrubHoldMs) { scrubHoldMs?.let { scrubTimeline?.nearest(it.toLong()) } }

    fun scrubTo(posMs: Int) {
        frameStepJob?.cancel()
        scrubPositionMs = posMs
        scrubHoldMs = posMs
    }

    fun onExactFrameShown(posMs: Int) {
        if (scrubPositionMs == null || scrubPositionMs == posMs) scrubHoldMs = null
    }
    LaunchedEffect(scrubHoldMs, scrubPositionMs) {
        // Never leave a prepared frame on screen when the player does not answer.
        if (scrubHoldMs != null && scrubPositionMs == null) {
            delay(1_000)
            scrubHoldMs = null
        }
    }

    // Fast 8-frame video filmstrip for visual trimming context (OPTION_CLOSEST_SYNC ~40 ms total).
    val filmstripFrames by produceState<List<ImageBitmap>>(emptyList(), visualSource?.uri, isVideoVisual, durationMs) {
        val uri = visualSource?.uri
        value = if (isVideoVisual && uri != null && durationMs > 0L) {
            withContext(Dispatchers.IO) { extractFilmstripFrames(context, uri, durationMs, count = 8) }
        } else {
            emptyList()
        }
    }
    // Replaces the quick strip, whose nearest-keyframe pictures repeat on videos with few keyframes.
    val exactFilmstrip = remember(scrubTimeline, scrubTimelineReady) {
        if (scrubTimeline == null || !scrubTimelineReady) emptyList()
        else (0 until 8).mapNotNull { scrubTimeline.nearest((durationMs * (it + 0.5f) / 8f).toLong()) }
    }

    // Enforce clear, error-proof max duration caps (6.0 s smooth animated, 9.9 s static + sound).
    val minClipMs = StickerAnimated.MIN_DURATION_MS.toFloat()
    val maxClipCap = if (isAnimatedOutput) StickerAnimated.MAX_DURATION_MS else StickerSound.MAX_MS
    val maxStartMs = if (durationMs > StickerAnimated.MIN_DURATION_MS) {
        (durationMs - StickerAnimated.MIN_DURATION_MS).coerceAtLeast(0L).toFloat()
    } else {
        0f
    }
    val clampedStartMs = startMs.coerceIn(0f, maxStartMs)
    val maxClipLengthMs = if (durationMs > 0L) {
        minOf(maxClipCap, (durationMs - clampedStartMs.toLong()).coerceAtLeast(StickerAnimated.MIN_DURATION_MS)).toFloat()
    } else {
        maxClipCap.toFloat()
    }
    val effectiveLengthMs = lengthMs.coerceIn(minClipMs, maxOf(minClipMs, maxClipLengthMs))

    fun submitLink(raw: String) {
        val url = UrlExtractor.extractFirstHttpUrl(raw) ?: raw.trim()
        if (url.isBlank()) return
        detectedLink = null
        dismissedLink = url
        linkInput = ""
        showLinkBar = false
        status = null
        onImportUrl(url)
    }

    fun toggleAudioPreview() {
        if (isPlayingPreview) {
            stopAudioPreview()
            return
        }
        val uri = audioSourceUri ?: return
        stopAudioPreview()
        val clipDuration = effectiveLengthMs.toLong()
        // When previewing an animated video with its own audio track, unmute the live video preview so A/V stays synced.
        if (isAnimatedOutput && visualSource?.uri == uri && !busy) {
            isPlayingPreview = true
            playStopJob = scope.launch {
                delay(clipDuration)
                isPlayingPreview = false
            }
            return
        }
        val startAt = clampedStartMs.toInt()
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

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopAudioPreview()
        scrubPositionMs = null
        scrubHoldMs = null
        rawExistingAnimatedWebp = null
        status = null
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val pickedIsVideo = mime.startsWith("video/")
        val keepingSeparateAudio = !pickedIsVideo && audioSourceUri != null && visualSource?.isAudio == true
        visualSource = StudioVisualSource(uri = uri, isVideo = pickedIsVideo, isAudio = false)
        stickerTransform = StickerTransform.IDENTITY
        videoFirstFrameReady = false
        if (pickedIsVideo) {
            audioSourceUri = uri
            animatedStickerMode = true
            withSound = StickerSound.isSupported
            cropSquare = true
            startMs = 0f
            lengthMs = 4_000f
        } else {
            animatedStickerMode = false
            if (!keepingSeparateAudio) {
                if (audioSourceUri != null && isVideoVisual) {
                    audioSourceUri = null
                    withSound = false
                }
                cropSquare = false
            }
        }
        scope.launch {
            val (resolvedName, existingAnimated) = withContext(Dispatchers.IO) {
                val name = studioDisplayName(context, uri)
                val existing = if (!pickedIsVideo) StickerImage.readExistingAnimatedWebp(context, uri) else null
                name to existing
            }
            if (!keepingSeparateAudio && resolvedName != null) {
                sourceLabel = resolvedName
            }
            rawExistingAnimatedWebp = existingAnimated
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopAudioPreview()
        status = null
        audioSourceUri = uri
        withSound = StickerSound.isSupported
        startMs = 0f
        lengthMs = 5_000f
        if (visualSource == null) {
            visualSource = StudioVisualSource(uri = uri, isVideo = false, isAudio = true)
            animatedStickerMode = false
        }
        scope.launch {
            val resolvedName = withContext(Dispatchers.IO) { studioDisplayName(context, uri) }
            if (resolvedName != null && (sourceLabel.isNullOrBlank() || visualSource?.uri == uri)) {
                sourceLabel = resolvedName
            }
        }
    }

    val msgUpdated = stringResource(R.string.sticker_updated)
    val msgFailedSound = stringResource(R.string.sticker_failed)
    val editSoundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = soundUpdateTarget
        soundUpdateTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        busy = true
        status = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dur = StickerImage.durationMs(context, uri).coerceIn(500L, StickerSound.MAX_MS)
                    val out = File(context.cacheDir, "sticker_edit_sound_${System.nanoTime()}.opus")
                    try {
                        StickerSound.encode(context, uri, 0L, dur, out)
                        store.updateSound(target.image, out)
                    } finally {
                        out.delete()
                    }
                }
            }
            busy = false
            result.onSuccess { updated ->
                pack = updated
                StickerPackStore.notifyContentChanged(context, resolvedPackId)
                editingSheetEntry = updated.stickers.firstOrNull { it.image == target.image }
                status = StudioStatus(msgUpdated, isError = false)
            }.onFailure { err ->
                status = StudioStatus("$msgFailedSound: ${err.message ?: err.javaClass.simpleName}", isError = true)
            }
        }
    }

    val msgAdded = stringResource(R.string.sticker_added_to_whatsapp)
    val msgRejected = stringResource(R.string.sticker_whatsapp_rejected)
    val addToWhatsApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val error = result.data?.getStringExtra("validation_error")
        when {
            result.resultCode == Activity.RESULT_OK -> {
                pack = store.markExported(pack.version)
                isInWhatsApp = true
                status = StudioStatus(msgAdded, isError = false)
            }
            error != null -> status = StudioStatus("$msgRejected: $error", isError = true)
            else -> {
                scope.launch {
                    val synced = withContext(Dispatchers.IO) {
                        STUDIO_WHATSAPP_PACKAGES.any { pkg -> StickerPackStore.isAddedInWhatsApp(context, pkg, resolvedPackId) }
                    }
                    isInWhatsApp = synced
                    if (synced) pack = store.markExported(pack.version)
                }
            }
        }
    }

    val staticPreviewAtMs = scrubPositionMs?.toLong() ?: clampedStartMs.toLong()
    LaunchedEffect(visualSource, if (isVideoVisual) staticPreviewAtMs else 0L) {
        val currentVisual = visualSource
        if (currentVisual == null) {
            sourceBitmap = null
            loadingPreview = false
            return@LaunchedEffect
        }
        if (sourceBitmap == null) loadingPreview = true
        delay(if (scrubFrame != null) SCRUB_SETTLE_MS else 35L)
        suspend fun loadFrame() = withContext(Dispatchers.IO) {
            StickerImage.loadSource(
                context = context,
                uri = currentVisual.uri,
                isVideo = currentVisual.isVideo,
                isAudio = currentVisual.isAudio,
                atMs = if (currentVisual.isVideo) staticPreviewAtMs else 0L,
            )
        }
        var frame = loadFrame()
        // The player, filmstrip and scrub decoders start together, and a phone can refuse one more for a moment.
        repeat(3) {
            if (frame == null && currentVisual.isVideo) {
                delay(500)
                frame = loadFrame()
            }
        }
        // Keep the last good frame: without one the sticker can be neither framed nor saved.
        if (frame != null) sourceBitmap = frame
        loadingPreview = false
        if (!isAnimatedOutput) onExactFrameShown(staticPreviewAtMs.toInt())
    }
    val sourceImageBitmap = remember(sourceBitmap) { sourceBitmap?.asImageBitmap() }

    val packThumbs by produceState<Map<String, ImageBitmap>>(emptyMap(), resolvedPackId, pack.version) {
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
    val msgSavedStatic = stringResource(R.string.sticker_saved)
    val msgSavedAnimated = stringResource(R.string.sticker_saved_animated)
    val msgAutoNewPack = stringResource(R.string.sticker_auto_new_pack_created, "__NAME__")
    val msgPackRenamed = stringResource(R.string.sticker_pack_renamed, "__NAME__")

    fun switchPack(targetId: String) {
        if (busy) return
        activePackId = targetId
        val targetStore = StickerPackStore.ofId(context, targetId)
        pack = targetStore.read()
        confirmClear = false
        replacingEntry = null
        editingSheetEntry = null
        status = null
    }

    fun createPackManually() {
        if (busy) return
        val (newId, newStore) = StickerPackStore.createNewPack(context)
        packIds = StickerPackStore.listPackIds(context)
        activePackId = newId
        pack = newStore.read()
        confirmClear = false
        replacingEntry = null
        editingSheetEntry = null
        StickerPackStore.notifyContentChanged(context, newId)
        status = null
    }

    fun renameCurrentPack(newName: String) {
        val clean = StickerPackStore.sanitizePackName(newName)
        if (clean.isEmpty()) return
        val updated = store.rename(clean)
        pack = updated
        StickerPackStore.notifyContentChanged(context, resolvedPackId)
        status = StudioStatus(msgPackRenamed.replace("__NAME__", updated.name), isError = false)
    }

    fun save() {
        val currentVisual = visualSource
        val still = sourceBitmap
        if (!mediaReady) return
        stopAudioPreview()
        busy = true
        encodeProgress = 0.05f
        encodeStage = StickerAnimated.Stage.EXTRACTING
        confirmClear = false
        status = null
        val targetAnimated = isAnimatedOutput && currentVisual != null
        val existingRawWebp = rawExistingAnimatedWebp
        val replacingTarget = replacingEntry
        val shouldAutoCreatePack = replacingTarget == null && pack.stickers.size >= StickerPackStore.MAX_STICKERS
        val startArg = clampedStartMs.toLong()
        val lengthArg = effectiveLengthMs.toLong()
        val soundUri = audioSourceUri
        val includeSound = withSound && soundUri != null
        val cropArg = cropSquare
        val transformArg = stickerTransform

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    coroutineScope {
                        // Run Opus sound encoding concurrently with video/image encoding.
                        val soundJob = if (includeSound) {
                            async(Dispatchers.IO) {
                                File(context.cacheDir, "sticker_sound_${System.nanoTime()}.opus").also { out ->
                                    StickerSound.encode(context, soundUri!!, startArg, lengthArg, out)
                                }
                            }
                        } else {
                            null
                        }

                        val encodedPair: Pair<ByteArray, ByteArray> = when {
                            targetAnimated -> {
                                val encoded = StickerAnimated.encode(
                                    context = context,
                                    uri = currentVisual!!.uri,
                                    startMs = startArg,
                                    clipDurationMs = lengthArg,
                                    cropSquare = cropArg,
                                    transform = transformArg,
                                    onProgress = { progress, stage ->
                                        scope.launch(Dispatchers.Main.immediate) {
                                            encodeProgress = progress
                                            encodeStage = stage
                                        }
                                    },
                                )
                                encoded.webp to encoded.tray
                            }
                            existingRawWebp != null && transformArg.isIdentity && !cropArg -> {
                                scope.launch(Dispatchers.Main.immediate) {
                                    encodeProgress = 0.75f
                                    encodeStage = StickerAnimated.Stage.COMPRESSING
                                }
                                val srcBitmap = checkNotNull(still)
                                val fittedTraySrc = StickerImage.fit(srcBitmap, size = StickerImage.SIZE, cropSquare = false)
                                try {
                                    existingRawWebp to StickerImage.encodeTray(fittedTraySrc)
                                } finally {
                                    if (fittedTraySrc !== srcBitmap) fittedTraySrc.recycle()
                                }
                            }
                            else -> {
                                scope.launch(Dispatchers.Main.immediate) {
                                    encodeProgress = 0.65f
                                    encodeStage = StickerAnimated.Stage.COMPRESSING
                                }
                                val srcBitmap = checkNotNull(still)
                                val rendered = StickerImage.fit(
                                    source = srcBitmap,
                                    size = StickerImage.SIZE,
                                    cropSquare = cropArg,
                                    transform = transformArg,
                                )
                                try {
                                    val webp = StickerImage.encodeAnimatedStaticWebp(rendered)
                                    val tray = StickerImage.encodeTray(rendered)
                                    webp to tray
                                } finally {
                                    if (rendered !== srcBitmap) rendered.recycle()
                                }
                            }
                        }

                        val soundFile = soundJob?.await()
                        scope.launch(Dispatchers.Main.immediate) {
                            encodeProgress = 0.98f
                            encodeStage = StickerAnimated.Stage.FINALIZING
                        }
                        try {
                            val isMotion = targetAnimated || (existingRawWebp != null && transformArg.isIdentity && !cropArg)
                            when {
                                replacingTarget != null -> {
                                    resolvedPackId to store.replace(
                                        imageName = replacingTarget.image,
                                        webp = encodedPair.first,
                                        tray = encodedPair.second,
                                        emoji = emoji,
                                        sound = soundFile,
                                        isAnimated = isMotion,
                                    )
                                }
                                shouldAutoCreatePack -> {
                                    val (newId, newStore) = StickerPackStore.createNewPack(context)
                                    val added = newStore.add(
                                        webp = encodedPair.first,
                                        tray = encodedPair.second,
                                        emoji = emoji,
                                        sound = soundFile,
                                        isAnimated = isMotion,
                                    )
                                    newId to added
                                }
                                else -> {
                                    resolvedPackId to store.add(
                                        webp = encodedPair.first,
                                        tray = encodedPair.second,
                                        emoji = emoji,
                                        sound = soundFile,
                                        isAnimated = isMotion,
                                    )
                                }
                            }
                        } finally {
                            soundFile?.delete()
                        }
                    }
                }
            }
            busy = false
            encodeProgress = 0f
            result.onSuccess { (savedPackId, updated) ->
                if (savedPackId != resolvedPackId) {
                    packIds = StickerPackStore.listPackIds(context)
                    activePackId = savedPackId
                }
                pack = updated
                replacingEntry = null
                StickerPackStore.notifyContentChanged(context, savedPackId)
                onPackChanged(StickerPackStore.totalStickerCount(context))
                status = StudioStatus(
                    when {
                        replacingTarget != null -> msgUpdated
                        shouldAutoCreatePack -> msgAutoNewPack.replace("__NAME__", updated.name)
                        targetAnimated || existingRawWebp != null -> msgSavedAnimated
                        else -> msgSavedStatic
                    },
                    isError = false,
                )
            }.onFailure { err ->
                status = StudioStatus("$msgFailed: ${err.message ?: err.javaClass.simpleName}", isError = true)
            }
        }
    }

    fun removeOne(entry: StickerEntry) {
        if (busy) return
        confirmClear = false
        if (replacingEntry?.image == entry.image) replacingEntry = null
        if (editingSheetEntry?.image == entry.image) editingSheetEntry = null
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
            StickerPackStore.notifyContentChanged(context, resolvedPackId)
            onPackChanged(StickerPackStore.totalStickerCount(context))
            status = null
        }
    }

    fun updateExistingEmoji(entry: StickerEntry, newEmoji: String) {
        if (busy) return
        scope.launch {
            val updated = withContext(Dispatchers.IO) { store.updateEmoji(entry.image, newEmoji) }
            pack = updated
            StickerPackStore.notifyContentChanged(context, resolvedPackId)
            editingSheetEntry = updated.stickers.firstOrNull { it.image == entry.image }
        }
    }

    fun removeExistingSound(entry: StickerEntry) {
        if (busy) return
        scope.launch {
            val updated = withContext(Dispatchers.IO) { store.updateSound(entry.image, null) }
            pack = updated
            StickerPackStore.notifyContentChanged(context, resolvedPackId)
            editingSheetEntry = updated.stickers.firstOrNull { it.image == entry.image }
            status = StudioStatus(msgUpdated, isError = false)
        }
    }

    fun makePackIcon(entry: StickerEntry) {
        if (busy) return
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                val imgFile = store.file(entry.image)
                val tray = runCatching {
                    BitmapFactory.decodeFile(imgFile.absolutePath)?.let(StickerImage::encodeTray)
                }.getOrNull() ?: ByteArray(0)
                store.moveToFront(entry.image, tray)
            }
            pack = updated
            StickerPackStore.notifyContentChanged(context, resolvedPackId)
            editingSheetEntry = null
            status = StudioStatus(msgUpdated, isError = false)
        }
    }

    val msgNoWhatsApp = stringResource(R.string.sticker_no_whatsapp)
    fun launchWhatsApp() {
        stopAudioPreview()
        val target = STUDIO_WHATSAPP_PACKAGES.firstOrNull { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
        if (target == null) {
            status = StudioStatus(msgNoWhatsApp, isError = true)
            return
        }
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
            setPackage(target)
            putExtra("sticker_pack_id", resolvedPackId)
            putExtra("sticker_pack_authority", StickerPackStore.authority(context))
            putExtra("sticker_pack_name", pack.name.ifBlank { StickerPackStore.NAME })
        }
        try {
            addToWhatsApp.launch(intent)
        } catch (_: ActivityNotFoundException) {
            status = StudioStatus(msgNoWhatsApp, isError = true)
        }
    }

    fun closeEditor() {
        stopAudioPreview()
        scrubPositionMs = null
        scrubHoldMs = null
        visualSource = null
        audioSourceUri = null
        sourceLabel = null
        stickerTransform = StickerTransform.IDENTITY
        videoFirstFrameReady = false
        status = null
    }
    BackHandler(enabled = hasEditor) { if (!busy) closeEditor() }

    val packReady = pack.stickers.size >= StickerPackStore.MIN_STICKERS
    val packFull = pack.stickers.size >= StickerPackStore.MAX_STICKERS
    val needCount = (StickerPackStore.MIN_STICKERS - pack.stickers.size).coerceAtLeast(0)

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // When media is loaded, pin the live preview stage at the top so trimming sliders below
        // always keep the live preview 100% visible while scrubbing Start & Clip length.
        if (hasEditor) {
            val screen = LocalConfiguration.current
            // Everything else on this screen needs about 565 dp; the canvas takes the rest.
            val canvasSide = minOf((screen.screenHeightDp - 565).coerceIn(180, 300), screen.screenWidthDp - 56).dp
            val activeVideoUri = visualSource?.uri
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp),
            ) {
                StudioInteractiveCanvas(
                    canvasSide = canvasSide,
                    sourceImage = sourceImageBitmap,
                    sourceWidth = sourceBitmap?.width ?: videoSize?.width ?: StickerImage.SIZE,
                    sourceHeight = sourceBitmap?.height ?: videoSize?.height ?: StickerImage.SIZE,
                    cropSquare = cropSquare,
                    transform = stickerTransform,
                    onTransformChange = { stickerTransform = it },
                    isAnimatedVideo = isAnimatedOutput && activeVideoUri != null && !busy,
                    videoUri = activeVideoUri,
                    videoStartMs = clampedStartMs.toInt(),
                    videoLengthMs = effectiveLengthMs.toInt(),
                    scrubPositionMs = scrubPositionMs,
                    scrubFrame = scrubFrame,
                    onExactFrameShown = ::onExactFrameShown,
                    soundOn = isPlayingPreview && audioSourceUri == activeVideoUri,
                    paused = !isScreenResumed,
                    videoFirstFrameReady = videoFirstFrameReady,
                    onVideoFirstFrameReady = { videoFirstFrameReady = true },
                    onVideoSize = { videoSize = it },
                    onPlayheadChanged = { pos -> livePlayheadMs = pos },
                    loading = loadingPreview && !mediaReady,
                    mediaReady = mediaReady,
                    enabled = !busy && mediaReady,
                    modifier = Modifier.fillMaxWidth(),
                    header = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sourceLabel.orEmpty().ifBlank { stringResource(R.string.sticker_title) },
                                    style = LunaTypography.CardTitle.copy(fontSize = 14.sp),
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val estimatedFps = StickerAnimated.targetFpsFor(effectiveLengthMs.toLong())
                                Text(
                                    text = when {
                                        isAnimatedOutput && withSound -> stringResource(R.string.sticker_output_animated_sound, estimatedFps)
                                        isAnimatedOutput -> stringResource(R.string.sticker_output_animated, estimatedFps)
                                        isVideoVisual && withSound -> stringResource(R.string.sticker_output_frame_sound)
                                        isVideoVisual -> stringResource(R.string.sticker_output_frame)
                                        audioSourceUri != null && withSound -> stringResource(R.string.sticker_output_photo_sound)
                                        else -> stringResource(R.string.sticker_output_static)
                                    },
                                    style = LunaTypography.Meta.copy(fontSize = 11.sp),
                                    color = if (isAnimatedOutput) colors.accent else colors.muted,
                                )
                            }
                            StudioHeaderButton(
                                icon = LunaIcons.Image,
                                label = stringResource(R.string.sticker_pick_image),
                                tint = colors.accent,
                                enabled = !busy,
                                onClick = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                    )
                                },
                            )
                            StudioHeaderButton(
                                icon = Icons.Rounded.Close,
                                label = stringResource(R.string.action_clear),
                                tint = colors.muted,
                                enabled = !busy,
                                onClick = ::closeEditor,
                            )
                        }
                    },
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Output type and framing
            if (hasEditor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isVideoVisual) {
                        StudioSegmentedControl(Modifier.weight(1.2f)) {
                            StudioSegmentedOption(
                                label = stringResource(R.string.sticker_mode_animated),
                                selected = animatedStickerMode,
                                enabled = !busy,
                                onClick = {
                                    animatedStickerMode = true
                                    videoFirstFrameReady = false
                                    lengthMs = lengthMs.coerceAtMost(StickerAnimated.MAX_DURATION_MS.toFloat())
                                },
                                modifier = Modifier.weight(1f),
                            )
                            StudioSegmentedOption(
                                label = stringResource(R.string.sticker_mode_static),
                                selected = !animatedStickerMode,
                                enabled = !busy,
                                onClick = { animatedStickerMode = false },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    StudioSegmentedControl(Modifier.weight(1f)) {
                        StudioSegmentedOption(
                            label = stringResource(R.string.sticker_fit),
                            selected = !cropSquare,
                            enabled = !busy,
                            onClick = {
                                cropSquare = false
                                stickerTransform = StickerTransform.IDENTITY
                            },
                            modifier = Modifier.weight(1f),
                        )
                        StudioSegmentedOption(
                            label = stringResource(R.string.sticker_fill),
                            selected = cropSquare,
                            enabled = !busy,
                            onClick = {
                                cropSquare = true
                                stickerTransform = StickerTransform.IDENTITY
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (StickerSound.isSupported && !isVideoVisual) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(LunaShapes.Control)
                                .background(if (audioSourceUri != null) colors.accentSoft else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (audioSourceUri != null) colors.accent.copy(alpha = 0.6f) else colors.line,
                                    LunaShapes.Control,
                                )
                                .clickable(enabled = !busy, role = Role.Button) {
                                    audioPicker.launch(arrayOf("audio/*"))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = LunaIcons.MusicNote,
                                contentDescription = stringResource(R.string.sticker_add_audio_file),
                                tint = colors.accent,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            // Source selector row (shown prominently when canvas is empty)
            if (!hasEditor) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioSourcePill(
                        label = stringResource(R.string.sticker_pick_gallery),
                        icon = LunaIcons.Image,
                        highlighted = !showLinkBar && !showLunaShelf,
                        enabled = !busy,
                        onClick = {
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                            )
                        },
                    )
                    if (StickerSound.isSupported) {
                        StudioSourcePill(
                            label = stringResource(R.string.sticker_pick_audio),
                            icon = LunaIcons.MusicNote,
                            highlighted = false,
                            enabled = !busy,
                            onClick = { audioPicker.launch(arrayOf("audio/*")) },
                        )
                    }
                    StudioSourcePill(
                        label = stringResource(R.string.sticker_source_link),
                        icon = LunaIcons.Language,
                        highlighted = showLinkBar,
                        enabled = !busy,
                        onClick = {
                            showLinkBar = !showLinkBar
                            if (showLinkBar && linkInput.isBlank()) {
                                val pasted = clipboard.getText()?.text
                                val url = pasted?.let(::extractStickerSupportedUrl) ?: detectedLink
                                if (url != null) linkInput = url
                            }
                        },
                    )
                    if (eligibleLunaItems.isNotEmpty()) {
                        StudioSourcePill(
                            label = stringResource(R.string.sticker_source_luna),
                            icon = LunaIcons.Folder,
                            highlighted = showLunaShelf,
                            enabled = !busy,
                            onClick = { showLunaShelf = !showLunaShelf },
                        )
                    }
                }
            }

        // Automatic detected-link banner inside Sticker Maker
        AnimatedVisibility(visible = detectedLink != null && !isImportingLink && !showLinkBar) {
            val url = detectedLink.orEmpty()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(LunaShapes.Tile)
                    .background(colors.card)
                    .border(1.dp, colors.accent.copy(alpha = 0.7f), LunaShapes.Tile)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = LunaIcons.Language,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sticker_link_detected),
                        style = LunaTypography.Chip.copy(fontSize = 12.sp),
                        color = colors.text,
                    )
                    Text(
                        text = url,
                        style = LunaTypography.Meta.copy(fontSize = 11.sp),
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = { submitLink(url) },
                    enabled = !busy,
                    shape = LunaShapes.Control,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                    ),
                    modifier = Modifier.heightIn(min = 36.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sticker_link_use),
                        style = LunaTypography.Chip.copy(fontSize = 12.sp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.tile)
                        .clickable(role = Role.Button) {
                            dismissedLink = url
                            detectedLink = null
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_clear),
                        tint = colors.muted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        // Manual link paste / import bar
        AnimatedVisibility(visible = showLinkBar) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                shape = LunaShapes.Tile,
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = linkInput,
                        onValueChange = { linkInput = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.sticker_link_placeholder),
                                style = LunaTypography.Meta,
                                color = colors.faint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { submitLink(linkInput) }),
                        trailingIcon = {
                            if (linkInput.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) { linkInput = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = colors.muted, modifier = Modifier.size(16.dp))
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) {
                                            clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                                linkInput = UrlExtractor.extractFirstHttpUrl(it) ?: it
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(LunaIcons.ContentPaste, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        shape = LunaShapes.Control,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line,
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text,
                            cursorColor = colors.accent,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { submitLink(linkInput) },
                        enabled = !busy && linkInput.isNotBlank(),
                        shape = LunaShapes.Control,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent,
                            disabledContainerColor = colors.tile,
                            disabledContentColor = colors.faint,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.sticker_link_use), style = LunaTypography.Chip)
                    }
                }
            }
        }

        // Inline link-download progress indicator (stays inside Sticker Maker until media loads)
        AnimatedVisibility(visible = isImportingLink) {
            val active = activeDownloads.firstOrNull()
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                shape = LunaShapes.Tile,
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = active?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.sticker_link_downloading),
                        style = LunaTypography.Chip.copy(fontSize = 12.sp),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    if (active != null && active.progress > 0f) {
                        Text(
                            text = "${(active.progress * 100f).roundToInt()}%",
                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                            color = colors.accent,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (active != null && active.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { active.progress.coerceIn(0f, 1f) },
                        color = colors.accent,
                        trackColor = colors.tile,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        color = colors.accent,
                        trackColor = colors.tile,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )
                }
            }
        }

        // Expandable quick-pick shelf of Luna downloads
        AnimatedVisibility(visible = showLunaShelf && eligibleLunaItems.isNotEmpty()) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                shape = LunaShapes.Tile,
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.sticker_pick_from_luna),
                        style = LunaTypography.Meta.copy(fontSize = 12.sp),
                        color = colors.muted,
                    )
                    Text(
                        text = "${eligibleLunaItems.size}",
                        style = LunaTypography.Chip,
                        color = colors.accent,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(eligibleLunaItems, key = { it.id }) { dlItem ->
                        Column(
                            modifier = Modifier
                                .width(76.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.tile)
                                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button) { loadLunaItem(dlItem) }
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LocalMediaThumbnail(
                                item = dlItem,
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.panel),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when (dlItem.category) {
                                            MediaCategory.VIDEO -> LunaIcons.Movie
                                            MediaCategory.AUDIO -> LunaIcons.MusicNote
                                            else -> LunaIcons.Image
                                        },
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Text(
                                text = dlItem.name,
                                style = LunaTypography.Meta.copy(fontSize = 10.sp),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Empty Studio Canvas Card (when no media is loaded yet)
        if (!hasEditor) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.dp, colors.line, RoundedCornerShape(22.dp))
                            .clickable(enabled = !busy, role = Role.Button) {
                                mediaPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        StudioCheckerboard(modifier = Modifier.fillMaxSize())
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.sticker_pick_gallery),
                                tint = colors.accent,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "512 × 512",
                                style = LunaTypography.Meta,
                                color = colors.muted,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.sticker_gallery_hint),
                        style = LunaTypography.Body,
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Clip & sound card (when video or audio is loaded)
        if (hasEditor && (hasTimeline || canAttachSound)) {
            val showLengthSlider = isAnimatedOutput || (withSound && StickerSound.isSupported && canAttachSound)
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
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
                            val rangeLabel = if (showLengthSlider) {
                                "${studioFormatClock(clampedStartMs)} – ${studioFormatClock(clampedStartMs + effectiveLengthMs)} / ${studioFormatClock(durationMs.toFloat())}"
                            } else {
                                "${studioFormatClock(clampedStartMs)} / ${studioFormatClock(durationMs.toFloat())}"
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
                                text = stringResource(if (isPlayingPreview) R.string.sticker_stop_preview else R.string.sticker_play_preview),
                                style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                color = if (isPlayingPreview) colors.onAccent else colors.text,
                            )
                        }
                    }
                }

                if (durationMs > 0L) {
                    if (filmstripFrames.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        val endTrimMs = if (showLengthSlider) clampedStartMs + effectiveLengthMs else clampedStartMs
                        StudioTrimFilmstrip(
                            frames = exactFilmstrip.ifEmpty { filmstripFrames },
                            durationMs = durationMs.toFloat(),
                            startMs = clampedStartMs,
                            endMs = endTrimMs,
                            minLengthMs = minClipMs,
                            maxLengthMs = maxClipCap.toFloat(),
                            showRange = showLengthSlider,
                            scrubMs = scrubPositionMs?.toFloat() ?: livePlayheadMs?.toFloat(),
                            isScrubbing = scrubPositionMs != null,
                            enabled = !busy && maxStartMs > 0f,
                            onChangeStart = { newStart ->
                                stopAudioPreview()
                                startMs = newStart.coerceIn(0f, maxStartMs)
                            },
                            onChangeLength = { newLen ->
                                stopAudioPreview()
                                lengthMs = newLen.coerceIn(minClipMs, maxClipCap.toFloat())
                            },
                            onScrub = ::scrubTo,
                            onScrubEnd = {
                                scrubPositionMs = null
                                dragPrecision = null
                            },
                            onPrecision = { dragPrecision = it },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = stringResource(R.string.sticker_start, studioFormatClock(clampedStartMs, hundredths = true)),
                            style = LunaTypography.Meta.copy(fontSize = 12.sp),
                            color = colors.muted,
                        )
                        val precision = dragPrecision
                        Text(
                            text = when {
                                precision == null -> studioFormatClock(durationMs.toFloat())
                                precision == 1f -> stringResource(R.string.sticker_trim_precise_hint)
                                else -> stringResource(R.string.sticker_trim_precise, (1f / precision).roundToInt())
                            },
                            style = LunaTypography.Meta.copy(fontSize = 12.sp),
                            color = if (precision == null) colors.faint else colors.accent,
                        )
                    }
                    val stepFrame = { direction: Int ->
                        stopAudioPreview()
                        val target = (clampedStartMs + direction * (scrubTimeline?.frameMs ?: 33f)).coerceIn(0f, maxStartMs)
                        startMs = target
                        // No prepared frame here: neighbours are too close together for it to be right.
                        scrubHoldMs = null
                        scrubPositionMs = target.toInt()
                        frameStepJob?.cancel()
                        frameStepJob = scope.launch {
                            delay(1_200)
                            scrubPositionMs = null
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isVideoVisual) {
                            StudioStepButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                label = stringResource(R.string.sticker_frame_previous),
                                enabled = !busy && clampedStartMs > 0f,
                                onClick = { stepFrame(-1) },
                            )
                        }
                        Slider(
                            modifier = Modifier.weight(1f),
                            value = clampedStartMs,
                            onValueChange = {
                                stopAudioPreview()
                                startMs = it
                                scrubTo(it.toInt())
                            },
                            onValueChangeFinished = { scrubPositionMs = null },
                            valueRange = 0f..maxOf(maxStartMs, 1f),
                            enabled = !busy && maxStartMs > 0f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.tile,
                            ),
                        )
                        if (isVideoVisual) {
                            StudioStepButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                label = stringResource(R.string.sticker_frame_next),
                                enabled = !busy && clampedStartMs < maxStartMs,
                                onClick = { stepFrame(1) },
                            )
                        }
                    }
                }

                if (showLengthSlider) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                if (isAnimatedOutput) R.string.sticker_clip_length else R.string.sticker_length,
                                studioFormatSeconds(effectiveLengthMs),
                            ),
                            style = LunaTypography.Meta.copy(fontSize = 12.sp),
                            color = colors.muted,
                        )
                        Text(
                            text = if (isAnimatedOutput) {
                                stringResource(
                                    R.string.sticker_max_duration_animated,
                                    StickerAnimated.targetFpsFor(effectiveLengthMs.toLong()),
                                    studioFormatSeconds(maxClipCap.toFloat()),
                                )
                            } else {
                                stringResource(
                                    R.string.sticker_max_duration_sound,
                                    studioFormatSeconds(maxClipCap.toFloat()),
                                )
                            },
                            style = LunaTypography.Meta.copy(fontSize = 11.sp),
                            color = colors.accent,
                        )
                    }
                    Slider(
                        value = effectiveLengthMs,
                        onValueChange = {
                            stopAudioPreview()
                            lengthMs = it
                            scrubTo((clampedStartMs + it).toInt().coerceAtMost(durationMs.toInt().coerceAtLeast(1)))
                        },
                        onValueChangeFinished = { scrubPositionMs = null },
                        valueRange = minClipMs..maxOf(maxClipLengthMs, minClipMs + 100f),
                        enabled = !busy && maxClipLengthMs > minClipMs,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.tile,
                        ),
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                    Text(stringResource(R.string.sticker_sound_unsupported), style = LunaTypography.Meta, color = colors.muted)
                } else if (withSound && canAttachSound) {
                    Text(stringResource(R.string.sticker_sound_note), style = LunaTypography.Meta, color = colors.faint)
                }
            }
        }

        // Compact Emoji Tag Selector when media is loaded
        if (hasEditor) {
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.sticker_emoji_label),
                    style = LunaTypography.Meta.copy(fontSize = 12.sp),
                    color = colors.muted,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    STUDIO_EMOJIS.forEach { e ->
                        val selected = e == emoji
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(if (selected) colors.accentSoft else colors.tile)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) colors.accent else colors.line,
                                    shape = CircleShape,
                                )
                                .clickable(enabled = !busy, role = Role.RadioButton) { emoji = e }
                                .semantics { contentDescription = e },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(e, fontSize = 18.sp)
                        }
                    }
                }
            }
        }

        // Editing-existing banner when replacing an existing sticker in place
        replacingEntry?.let { target ->
            val slotNum = (pack.stickers.indexOfFirst { it.image == target.image } + 1).coerceAtLeast(1)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(LunaShapes.Tile)
                    .background(colors.accentSoft)
                    .border(1.dp, colors.accent, LunaShapes.Tile)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.sticker_editing_banner, slotNum),
                    style = LunaTypography.Chip.copy(fontSize = 12.sp),
                    color = colors.accent,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.tile)
                        .clickable(enabled = !busy, role = Role.Button) { replacingEntry = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, tint = colors.muted, modifier = Modifier.size(14.dp))
                }
            }
        }

        if (!hasEditor) status?.let { StudioStatusBanner(it) }

        // Unified Pack Card (supports custom pack rename, multi-pack switcher, and auto-new-pack at 30/30)
        val hasUnsyncedChanges = isInWhatsApp && pack.version > pack.exportedVersion && pack.exportedVersion > 0
        LunaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            if (packIds.size > 1 || packFull) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    packIds.forEach { pid ->
                        val pData = if (pid == resolvedPackId) pack else StickerPackStore.ofId(context, pid).read()
                        val selected = pid == resolvedPackId
                        Box(
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .clip(LunaShapes.Chip)
                                .background(if (selected) colors.accent else colors.tile)
                                .border(1.dp, if (selected) colors.accent else colors.line, LunaShapes.Chip)
                                .clickable(enabled = !busy, role = Role.Tab) { switchPack(pid) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${pData.name} (${pData.stickers.size})",
                                style = LunaTypography.Chip.copy(fontSize = 12.sp),
                                color = if (selected) colors.onAccent else colors.text,
                                maxLines = 1,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(LunaShapes.Chip)
                            .background(colors.panel)
                            .border(1.dp, colors.accent.copy(alpha = 0.5f), LunaShapes.Chip)
                            .clickable(enabled = !busy, role = Role.Button) { createPackManually() }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                        Text(
                            text = stringResource(R.string.sticker_new_pack),
                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                            color = colors.accent,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.clickable(enabled = !busy, role = Role.Button) {
                            renameInput = pack.name
                            showRenameDialog = true
                        },
                    ) {
                        Text(
                            text = stringResource(
                                R.string.sticker_named_pack_count,
                                pack.name.ifBlank { StickerPackStore.NAME },
                                pack.stickers.size,
                                StickerPackStore.MAX_STICKERS,
                            ),
                            style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val renameLabel = stringResource(R.string.sticker_rename_pack)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(colors.tile)
                                .border(1.dp, colors.line, CircleShape)
                                .semantics { contentDescription = renameLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.sticker_rename_pack),
                                tint = colors.accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        text = when {
                            packFull -> stringResource(R.string.sticker_pack_full_auto)
                            !packReady -> stringResource(R.string.sticker_need_more, needCount)
                            hasUnsyncedChanges -> stringResource(R.string.sticker_pending_sync)
                            isInWhatsApp -> stringResource(R.string.sticker_in_whatsapp)
                            else -> stringResource(R.string.sticker_ready_whatsapp)
                        },
                        style = LunaTypography.Meta,
                        color = when {
                            packFull || hasUnsyncedChanges -> colors.accent
                            packReady -> colors.ok
                            else -> colors.muted
                        },
                    )
                }
                if (pack.stickers.isNotEmpty() || resolvedPackId != StickerPackStore.IDENTIFIER) {
                    val deletingEmptySecondary = pack.stickers.isEmpty() && resolvedPackId != StickerPackStore.IDENTIFIER
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(LunaShapes.Chip)
                            .background(if (confirmClear) colors.errBg else colors.tile)
                            .border(1.dp, if (confirmClear) colors.err else colors.line, LunaShapes.Chip)
                            .clickable(enabled = !busy, role = Role.Button) {
                                if (!confirmClear) {
                                    confirmClear = true
                                } else {
                                    confirmClear = false
                                    replacingEntry = null
                                    editingSheetEntry = null
                                    if (resolvedPackId != StickerPackStore.IDENTIFIER) {
                                        val nextIds = StickerPackStore.deletePack(context, resolvedPackId)
                                        packIds = nextIds
                                        activePackId = StickerPackStore.IDENTIFIER
                                        pack = StickerPackStore.of(context).read()
                                        StickerPackStore.notifyContentChanged(context, StickerPackStore.IDENTIFIER)
                                    } else {
                                        pack = store.clear()
                                        StickerPackStore.notifyContentChanged(context, resolvedPackId)
                                    }
                                    onPackChanged(StickerPackStore.totalStickerCount(context))
                                    status = null
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when {
                                confirmClear -> stringResource(R.string.sticker_clear_confirm)
                                deletingEmptySecondary -> stringResource(R.string.sticker_delete_pack)
                                else -> stringResource(R.string.sticker_clear_pack)
                            },
                            style = LunaTypography.Chip,
                            color = colors.err,
                        )
                    }
                }
            }

            // Always show a trailing '+' slot (even when full -> creates new pack on save), scrollable for 3+ rows.
            val slotCount = maxOf(
                StickerPackStore.MIN_STICKERS,
                pack.stickers.size + 1,
            )
            val rows = (0 until slotCount).chunked(4)

            if (pack.stickers.isNotEmpty() && !isInWhatsApp) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.sticker_tap_to_edit),
                    style = LunaTypography.Meta.copy(fontSize = 11.sp),
                    color = colors.faint,
                )
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { rowIndices ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowIndices.forEach { idx ->
                            val entry = pack.stickers.getOrNull(idx)
                            if (entry != null) {
                                StudioPackTile(
                                    entry = entry,
                                    file = store.file(entry.image),
                                    thumb = packThumbs[entry.image],
                                    animate = isScreenResumed && !busy && editingSheetEntry == null,
                                    selected = replacingEntry?.image == entry.image,
                                    enabled = !busy,
                                    onClick = { editingSheetEntry = entry },
                                    onRemove = { removeOne(entry) },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.panel)
                                        .border(1.dp, if (pack.stickers.size >= StickerPackStore.MIN_STICKERS) colors.accent.copy(alpha = 0.45f) else colors.rule, RoundedCornerShape(14.dp))
                                        .clickable(enabled = !busy, role = Role.Button) {
                                            replacingEntry = null
                                            mediaPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = stringResource(R.string.sticker_pick_gallery),
                                        tint = if (pack.stickers.size >= StickerPackStore.MIN_STICKERS) colors.accent else colors.faint,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                        repeat(4 - rowIndices.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = ::launchWhatsApp,
                enabled = !busy && packReady,
                shape = LunaShapes.Control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasEditor && !hasUnsyncedChanges) colors.okBg else colors.accent,
                    contentColor = if (hasEditor && !hasUnsyncedChanges) colors.ok else colors.onAccent,
                    disabledContainerColor = colors.tile,
                    disabledContentColor = colors.faint,
                ),
                border = if (hasEditor && packReady && !hasUnsyncedChanges) BorderStroke(1.dp, colors.ok) else null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isInWhatsApp) R.string.sticker_update_whatsapp else R.string.sticker_add_to_whatsapp,
                    ),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(Modifier.height(LocalOverlayInsets.current.calculateBottomPadding() + 12.dp))
        }

        // Add / Save changes stays in reach below the scrolling options, with live progress while encoding
        if (hasEditor) {
            val pct = (encodeProgress * 100f).roundToInt().coerceIn(1, 99)
            val busyLabel = when (encodeStage) {
                StickerAnimated.Stage.EXTRACTING -> stringResource(R.string.sticker_stage_extracting, pct)
                StickerAnimated.Stage.COMPRESSING -> stringResource(R.string.sticker_stage_compressing, pct)
                StickerAnimated.Stage.FINALIZING -> stringResource(R.string.sticker_stage_saving)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                status?.let { StudioStatusBanner(it) }
                Button(
                    onClick = ::save,
                    enabled = !busy && mediaReady,
                    shape = LunaShapes.Control,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                        disabledContainerColor = colors.tile,
                        disabledContentColor = colors.faint,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = when {
                            busy -> busyLabel
                            replacingEntry != null -> stringResource(R.string.sticker_save_changes)
                            packFull -> stringResource(R.string.sticker_add_to_new_pack)
                            else -> stringResource(R.string.sticker_add_to_pack)
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (busy) {
                    LinearProgressIndicator(
                        progress = { encodeProgress.coerceIn(0.05f, 1f) },
                        color = colors.accent,
                        trackColor = colors.tile,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }

    // Rename pack dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = colors.card,
            title = {
                Text(
                    text = stringResource(R.string.sticker_rename_pack),
                    style = LunaTypography.CardTitle.copy(fontSize = 17.sp),
                    color = colors.text,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = { if (it.length <= StickerPackStore.MAX_NAME_LENGTH) renameInput = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.sticker_rename_placeholder),
                                style = LunaTypography.Meta,
                                color = colors.faint,
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (renameInput.trim().isNotEmpty()) {
                                    renameCurrentPack(renameInput)
                                    showRenameDialog = false
                                }
                            },
                        ),
                        shape = LunaShapes.Control,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.line,
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text,
                            cursorColor = colors.accent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${renameInput.trim().length} / ${StickerPackStore.MAX_NAME_LENGTH}",
                        style = LunaTypography.Meta.copy(fontSize = 11.sp),
                        color = colors.faint,
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = renameInput.trim().isNotEmpty(),
                    onClick = {
                        renameCurrentPack(renameInput)
                        showRenameDialog = false
                    },
                ) {
                    Text(stringResource(R.string.sticker_save_changes), color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = colors.muted)
                }
            },
        )
    }

    // Bottom sheet for editing any existing sticker in Luna pack (emoji, sound, cover icon, replace media, delete)
    editingSheetEntry?.let { entry ->
        val slotIndex = pack.stickers.indexOfFirst { it.image == entry.image }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { editingSheetEntry = null },
            sheetState = sheetState,
            containerColor = colors.panel,
            scrimColor = Color(0xA607090C),
            modifier = Modifier.statusBarsPadding(),
        ) {
            StudioEditStickerSheetContent(
                entry = entry,
                imageFile = store.file(entry.image),
                soundFile = entry.sound?.let(store::file),
                thumb = packThumbs[entry.image],
                isPackCover = slotIndex == 0,
                busy = busy,
                onSelectEmoji = { newEmoji -> updateExistingEmoji(entry, newEmoji) },
                onReplaceMedia = {
                    editingSheetEntry = null
                    replacingEntry = entry
                    emoji = entry.emoji
                    mediaPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                },
                onChangeSound = {
                    soundUpdateTarget = entry
                    editSoundPicker.launch(arrayOf("audio/*"))
                },
                onRemoveSound = { removeExistingSound(entry) },
                onSetPackIcon = { makePackIcon(entry) },
                onDelete = { removeOne(entry) },
            )
        }
    }
}

@Composable
private fun StudioSourcePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(LunaShapes.Control)
            .background(if (highlighted) colors.accent else colors.card)
            .border(1.dp, if (highlighted) colors.accent else colors.line, LunaShapes.Control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlighted) colors.onAccent else colors.accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = LunaTypography.Chip.copy(fontSize = 12.sp),
            color = if (highlighted) colors.onAccent else colors.text,
            maxLines = 1,
        )
    }
}

@Composable
private fun StudioStatusBanner(msg: StudioStatus) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(LunaShapes.Tile)
            .background(if (msg.isError) colors.errBg else colors.okBg)
            .border(1.dp, if (msg.isError) colors.err.copy(alpha = 0.45f) else colors.ok.copy(alpha = 0.45f), LunaShapes.Tile)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = msg.text,
            style = LunaTypography.Meta.copy(fontSize = 12.sp),
            color = if (msg.isError) colors.err else colors.ok,
        )
    }
}

@Composable
private fun StudioHeaderButton(icon: ImageVector, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(LunaTheme.colors.tile)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun StudioSegmentedControl(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = LunaTheme.colors
    Row(
        modifier = modifier
            .clip(LunaShapes.Control)
            .background(colors.panel)
            .border(1.dp, colors.line, LunaShapes.Control)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
private fun StudioSegmentedOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = modifier
            .heightIn(min = 36.dp)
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
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal enum class TrimDragMode { MOVE, RESIZE_LEFT, RESIZE_RIGHT }

/** Handles reach outside the clip; on a narrow clip only its outer quarters count, so the middle still moves it. */
internal fun trimDragModeAt(x: Float, left: Float, right: Float, slop: Float): TrimDragMode {
    val inside = minOf(slop, (right - left) / 4f)
    return when (x) {
        in right - inside..right + slop -> TrimDragMode.RESIZE_RIGHT
        in left - slop..left + inside -> TrimDragMode.RESIZE_LEFT
        else -> TrimDragMode.MOVE
    }
}

/** Drag speed by how far the finger is above or below the strip. */
internal fun trimPrecision(y: Float, height: Float, stepPx: Float): Float {
    val away = maxOf(-y, y - height)
    return when {
        away < stepPx -> 1f
        away < stepPx * 2.5f -> 0.25f
        else -> 0.1f
    }
}

@Composable
private fun StudioStepButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LunaTheme.colors
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(imageVector = icon, contentDescription = label, tint = if (enabled) colors.text else colors.faint)
    }
}

@Composable
private fun StudioTrimFilmstrip(
    frames: List<ImageBitmap>,
    durationMs: Float,
    startMs: Float,
    endMs: Float,
    minLengthMs: Float,
    maxLengthMs: Float,
    showRange: Boolean,
    scrubMs: Float?,
    isScrubbing: Boolean,
    enabled: Boolean,
    onChangeStart: (Float) -> Unit,
    onChangeLength: (Float) -> Unit,
    onScrub: (Int) -> Unit,
    onScrubEnd: () -> Unit,
    onPrecision: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val safeDuration = durationMs.coerceAtLeast(1f)
    val startFrac = (startMs / safeDuration).coerceIn(0f, 1f)
    val endFrac = (endMs / safeDuration).coerceIn(startFrac, 1f)
    val scrubFrac = scrubMs?.let { (it / safeDuration).coerceIn(0f, 1f) }

    val latestStart by rememberUpdatedState(startMs)
    val latestEnd by rememberUpdatedState(endMs)
    val latestMinLen by rememberUpdatedState(minLengthMs)
    val latestMaxLen by rememberUpdatedState(maxLengthMs)
    val latestShowRange by rememberUpdatedState(showRange)
    val latestOnStart by rememberUpdatedState(onChangeStart)
    val latestOnLength by rememberUpdatedState(onChangeLength)
    val latestOnScrub by rememberUpdatedState(onScrub)
    val latestOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val latestOnPrecision by rememberUpdatedState(onPrecision)
    // onDragStart reports the position after touch slop, which is already off the middle of a narrow clip.
    val downX = remember { floatArrayOf(0f) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(
                width = if (isScrubbing) 1.5.dp else 1.dp,
                color = if (isScrubbing) colors.accent else colors.line,
                shape = RoundedCornerShape(12.dp),
            )
            .pointerInput(Unit) {
                awaitEachGesture { downX[0] = awaitFirstDown(requireUnconsumed = false).position.x }
            }
            .pointerInput(enabled, safeDuration) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val tappedMs = ((offset.x / w).coerceIn(0f, 1f)) * safeDuration
                    val curLen = (latestEnd - latestStart).coerceAtLeast(latestMinLen)
                    val maxStart = (safeDuration - latestMinLen).coerceAtLeast(0f)
                    val targetStart = if (latestShowRange) {
                        (tappedMs - curLen / 2f).coerceIn(0f, (safeDuration - curLen).coerceAtLeast(0f))
                    } else {
                        tappedMs.coerceIn(0f, maxStart)
                    }
                    latestOnStart(targetStart)
                }
            }
            .pointerInput(enabled, safeDuration) {
                if (!enabled) return@pointerInput
                var mode = TrimDragMode.MOVE
                var dragStart = 0f
                var dragLen = 0f
                var anchorEnd = 0f

                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        dragStart = latestStart
                        dragLen = (latestEnd - latestStart).coerceAtLeast(latestMinLen)
                        anchorEnd = (dragStart + dragLen).coerceAtMost(safeDuration)

                        val leftPx = w * (dragStart / safeDuration)
                        val rightPx = w * (anchorEnd / safeDuration)
                        val handleSlop = 18.dp.toPx()

                        val grabbed = if (latestShowRange) trimDragModeAt(downX[0], leftPx, rightPx, handleSlop) else TrimDragMode.MOVE
                        mode = when (grabbed) {
                            TrimDragMode.RESIZE_LEFT, TrimDragMode.RESIZE_RIGHT -> grabbed
                            TrimDragMode.MOVE -> {
                                // If dragging outside the active trim box, immediately jump the box to the finger.
                                if (downX[0] < leftPx - handleSlop || downX[0] > rightPx + handleSlop) {
                                    val tappedMs = ((offset.x / w).coerceIn(0f, 1f)) * safeDuration
                                    dragStart = if (latestShowRange) {
                                        (tappedMs - dragLen / 2f).coerceIn(0f, (safeDuration - dragLen).coerceAtLeast(0f))
                                    } else {
                                        tappedMs.coerceIn(0f, (safeDuration - latestMinLen).coerceAtLeast(0f))
                                    }
                                    latestOnStart(dragStart)
                                    latestOnScrub(dragStart.toInt())
                                }
                                TrimDragMode.MOVE
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val precision = trimPrecision(change.position.y, size.height.toFloat(), 48.dp.toPx())
                        latestOnPrecision(precision)
                        val deltaMs = (dragAmount / w) * safeDuration * precision
                        when (mode) {
                            TrimDragMode.MOVE -> {
                                val maxStart = if (latestShowRange) {
                                    (safeDuration - dragLen).coerceAtLeast(0f)
                                } else {
                                    (safeDuration - latestMinLen).coerceAtLeast(0f)
                                }
                                dragStart = (dragStart + deltaMs).coerceIn(0f, maxStart)
                                latestOnStart(dragStart)
                                latestOnScrub(dragStart.toInt())
                            }
                            TrimDragMode.RESIZE_RIGHT -> {
                                val maxAvail = minOf(latestMaxLen, (safeDuration - dragStart).coerceAtLeast(latestMinLen))
                                dragLen = (dragLen + deltaMs).coerceIn(latestMinLen, maxAvail)
                                latestOnLength(dragLen)
                                latestOnScrub((dragStart + dragLen).toInt().coerceAtMost(safeDuration.toInt()))
                            }
                            TrimDragMode.RESIZE_LEFT -> {
                                val minAllowedStart = (anchorEnd - latestMaxLen).coerceAtLeast(0f)
                                val maxAllowedStart = (anchorEnd - latestMinLen).coerceAtLeast(0f)
                                dragStart = (dragStart + deltaMs).coerceIn(minAllowedStart, maxAllowedStart)
                                dragLen = (anchorEnd - dragStart).coerceIn(latestMinLen, latestMaxLen)
                                latestOnStart(dragStart)
                                latestOnLength(dragLen)
                                latestOnScrub(dragStart.toInt())
                            }
                        }
                    },
                    onDragEnd = { latestOnScrubEnd() },
                    onDragCancel = { latestOnScrubEnd() },
                )
            },
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            frames.forEach { frame ->
                Image(
                    bitmap = frame,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val minBoxW = 14.dp.toPx()
            val left = (w * startFrac).coerceIn(0f, (w - minBoxW).coerceAtLeast(0f))
            val right = (w * endFrac).coerceAtLeast(left + minBoxW).coerceAtMost(w)
            // Dim regions outside the selected trim clip
            if (left > 0f) {
                drawRect(Color(0xAD07090C), topLeft = Offset.Zero, size = Size(left, h))
            }
            if (right < w) {
                drawRect(Color(0xAD07090C), topLeft = Offset(right, 0f), size = Size(w - right, h))
            }
            // Active trim window frame + grip handles
            val stroke = 2.5.dp.toPx()
            val handleW = 7.dp.toPx()
            drawRect(
                color = colors.accent,
                topLeft = Offset(left, stroke / 2f),
                size = Size((right - left).coerceAtLeast(stroke), h - stroke),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
            )
            // Left & right lime trim handles with dark center grip tick
            drawRect(color = colors.accent, topLeft = Offset(left, 0f), size = Size(handleW, h))
            drawRect(color = colors.accent, topLeft = Offset((right - handleW).coerceAtLeast(left), 0f), size = Size(handleW, h))
            val tickH = h * 0.36f
            val tickTop = (h - tickH) / 2f
            val tickW = 1.5.dp.toPx()
            drawLine(
                color = colors.onAccent,
                start = Offset(left + handleW / 2f, tickTop),
                end = Offset(left + handleW / 2f, tickTop + tickH),
                strokeWidth = tickW,
            )
            if (right - left > handleW * 2.2f) {
                drawLine(
                    color = colors.onAccent,
                    start = Offset(right - handleW / 2f, tickTop),
                    end = Offset(right - handleW / 2f, tickTop + tickH),
                    strokeWidth = tickW,
                )
            }
            // Live playhead / scrub indicator line
            if (scrubFrac != null) {
                val px = (w * scrubFrac).coerceIn(stroke, w - stroke)
                drawLine(
                    color = Color.White,
                    start = Offset(px, 0f),
                    end = Offset(px, h),
                    strokeWidth = 2.5.dp.toPx(),
                )
            }
        }
    }
}

private fun extractFilmstripFrames(context: Context, uri: Uri, durationMs: Long, count: Int): List<ImageBitmap> {
    if (durationMs <= 0L || count <= 0) return emptyList()
    val out = ArrayList<ImageBitmap>(count)
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        for (i in 0 until count) {
            val frac = if (count == 1) 0f else i.toFloat() / (count - 1)
            val atUs = (durationMs * frac).toLong() * 1_000L
            val raw = if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 128, 128)
            } else {
                retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: continue
            out += raw.asImageBitmap()
        }
    } catch (_: RuntimeException) {
        // Ignore exotic containers that fail thumbnail extraction.
    } finally {
        runCatching { retriever.release() }
    }
    return out
}

private enum class CanvasDragMode { NONE, PAN, RESIZE_CORNER, PINCH }
private enum class ResizeCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

@Composable
private fun StudioInteractiveCanvas(
    canvasSide: Dp,
    sourceImage: ImageBitmap?,
    sourceWidth: Int,
    sourceHeight: Int,
    cropSquare: Boolean,
    transform: StickerTransform,
    onTransformChange: (StickerTransform) -> Unit,
    isAnimatedVideo: Boolean,
    videoUri: Uri?,
    videoStartMs: Int,
    videoLengthMs: Int,
    scrubPositionMs: Int?,
    scrubFrame: ImageBitmap?,
    onExactFrameShown: (Int) -> Unit,
    soundOn: Boolean,
    paused: Boolean,
    videoFirstFrameReady: Boolean,
    onVideoFirstFrameReady: () -> Unit,
    onVideoSize: (IntSize) -> Unit,
    onPlayheadChanged: (Int) -> Unit,
    loading: Boolean,
    mediaReady: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
) {
    val colors = LunaTheme.colors
    var canvasOrigin by remember { mutableStateOf(Offset.Zero) }
    var isInteracting by remember { mutableStateOf(false) }
    var activeCorner by remember { mutableStateOf<ResizeCorner?>(null) }
    var snappedCenterX by remember { mutableStateOf(false) }
    var snappedCenterY by remember { mutableStateOf(false) }

    val latestTransform by rememberUpdatedState(transform)
    val latestOnTransformChange by rememberUpdatedState(onTransformChange)

    // State, not pointerInput keys: a frame that loads during a pinch must not cancel it.
    val safeSrcW by rememberUpdatedState(sourceWidth.coerceAtLeast(1))
    val safeSrcH by rememberUpdatedState(sourceHeight.coerceAtLeast(1))
    val latestCropSquare by rememberUpdatedState(cropSquare)

    // The whole stage listens, because two fingers rarely both land on the canvas itself.
    Column(
        modifier = modifier
            .pointerInput(enabled, canvasSide) {
                if (!enabled) return@pointerInput
                val canvasPx = canvasSide.toPx()
                var lastTapTimeMs = 0L
                var lastTapPos = Offset.Zero
                val touchSlop = viewConfiguration.touchSlop
                val handleInsetPx = 7.dp.toPx()
                val cornerHitRadiusPx = 28.dp.toPx()
                val minCoreInsetPx = 18.dp.toPx()

                awaitEachGesture {
                    // Buttons inside the stage consume their own taps.
                    val firstDown = awaitFirstDown()
                    val downTimeMs = SystemClock.uptimeMillis()
                    val downPos = firstDown.position - canvasOrigin
                    val downOnCanvas = downPos.x in 0f..canvasPx && downPos.y in 0f..canvasPx

                    var workingTransform = latestTransform
                    var mode = CanvasDragMode.NONE
                    var grabbedCorner: ResizeCorner? = null
                    var maxPointers = 1
                    var totalMoved = 0f

                    var resizeStartTransform = workingTransform
                    var resizePivotPx = Offset(canvasPx * 0.5f, canvasPx * 0.5f)
                    var resizeUnitDir = Offset(0.7071f, 0.7071f)
                    var resizeStartDist = 1f

                    var rawOffsetX = workingTransform.offsetX
                    var rawOffsetY = workingTransform.offsetY

                    val startDest = workingTransform.destRect(safeSrcW, safeSrcH, canvasPx, latestCropSquare)
                    val visL = startDest.left.coerceIn(handleInsetPx, canvasPx - handleInsetPx)
                    val visT = startDest.top.coerceIn(handleInsetPx, canvasPx - handleInsetPx)
                    val visR = startDest.right.coerceIn(handleInsetPx, canvasPx - handleInsetPx)
                    val visB = startDest.bottom.coerceIn(handleInsetPx, canvasPx - handleInsetPx)
                    val boxL = minOf(visL, visR)
                    val boxR = maxOf(visL, visR)
                    val boxT = minOf(visT, visB)
                    val boxB = maxOf(visT, visB)
                    val boxW = boxR - boxL
                    val boxH = boxB - boxT

                    val corePadX = minOf(minCoreInsetPx, boxW * 0.25f)
                    val corePadY = minOf(minCoreInsetPx, boxH * 0.25f)
                    val inInnerCore = boxW > 4f && boxH > 4f &&
                        downPos.x in (boxL + corePadX)..(boxR - corePadX) &&
                        downPos.y in (boxT + corePadY)..(boxB - corePadY)

                    if (downOnCanvas && !inInnerCore) {
                        val corners = listOf(
                            ResizeCorner.TOP_LEFT to Offset(boxL, boxT),
                            ResizeCorner.TOP_RIGHT to Offset(boxR, boxT),
                            ResizeCorner.BOTTOM_LEFT to Offset(boxL, boxB),
                            ResizeCorner.BOTTOM_RIGHT to Offset(boxR, boxB),
                        )
                        val nearest = corners.minByOrNull { (_, pt) -> (downPos - pt).getDistance() }
                        if (nearest != null && (downPos - nearest.second).getDistance() <= cornerHitRadiusPx) {
                            mode = CanvasDragMode.RESIZE_CORNER
                            grabbedCorner = nearest.first
                            resizeStartTransform = workingTransform
                            resizePivotPx = Offset((boxL + boxR) * 0.5f, (boxT + boxB) * 0.5f)
                            val cornerVec = nearest.second - resizePivotPx
                            val cornerLen = cornerVec.getDistance()
                            resizeUnitDir = if (cornerLen > 1f) {
                                Offset(cornerVec.x / cornerLen, cornerVec.y / cornerLen)
                            } else {
                                when (nearest.first) {
                                    ResizeCorner.TOP_LEFT -> Offset(-0.7071f, -0.7071f)
                                    ResizeCorner.TOP_RIGHT -> Offset(0.7071f, -0.7071f)
                                    ResizeCorner.BOTTOM_LEFT -> Offset(-0.7071f, 0.7071f)
                                    ResizeCorner.BOTTOM_RIGHT -> Offset(0.7071f, 0.7071f)
                                }
                            }
                            val touchVec = downPos - resizePivotPx
                            val projStart = touchVec.x * resizeUnitDir.x + touchVec.y * resizeUnitDir.y
                            resizeStartDist = projStart
                                .coerceAtLeast(cornerLen * 0.5f)
                                .coerceAtLeast(16.dp.toPx())
                            isInteracting = true
                            activeCorner = grabbedCorner
                            snappedCenterX = false
                            snappedCenterY = false
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size > maxPointers) maxPointers = pressed.size

                        if (pressed.size >= 2) {
                            if (mode != CanvasDragMode.PINCH) {
                                mode = CanvasDragMode.PINCH
                                grabbedCorner = null
                                isInteracting = true
                                activeCorner = null
                                snappedCenterX = false
                                snappedCenterY = false
                            }
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true) - canvasOrigin
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                totalMoved += panChange.getDistance() + kotlin.math.abs(zoomChange - 1f) * canvasPx
                                workingTransform = workingTransform.zoomAround(
                                    zoomFactor = zoomChange,
                                    pivotX = centroid.x / canvasPx,
                                    pivotY = centroid.y / canvasPx,
                                    panX = panChange.x / canvasPx,
                                    panY = panChange.y / canvasPx,
                                    sourceWidth = safeSrcW,
                                    sourceHeight = safeSrcH,
                                    cropSquare = latestCropSquare,
                                )
                                rawOffsetX = workingTransform.offsetX
                                rawOffsetY = workingTransform.offsetY
                                latestOnTransformChange(workingTransform)
                                pressed.forEach { it.consume() }
                            }
                        } else {
                            val change = pressed.first()
                            val delta = change.positionChange()
                            totalMoved += delta.getDistance()

                            if (mode == CanvasDragMode.PINCH) {
                                mode = CanvasDragMode.PAN
                                rawOffsetX = workingTransform.offsetX
                                rawOffsetY = workingTransform.offsetY
                            } else if (mode == CanvasDragMode.NONE && downOnCanvas && totalMoved > touchSlop * 0.5f) {
                                mode = CanvasDragMode.PAN
                                rawOffsetX = workingTransform.offsetX
                                rawOffsetY = workingTransform.offsetY
                                isInteracting = true
                                activeCorner = null
                            }

                            when (mode) {
                                CanvasDragMode.RESIZE_CORNER -> {
                                    if (delta != Offset.Zero) {
                                        val curVec = change.position - canvasOrigin - resizePivotPx
                                        val proj = curVec.x * resizeUnitDir.x + curVec.y * resizeUnitDir.y
                                        val factor = (proj / resizeStartDist).coerceAtLeast(0.05f)
                                        workingTransform = resizeStartTransform.zoomAround(
                                            zoomFactor = factor,
                                            pivotX = (resizePivotPx.x / canvasPx).coerceIn(0f, 1f),
                                            pivotY = (resizePivotPx.y / canvasPx).coerceIn(0f, 1f),
                                            sourceWidth = safeSrcW,
                                            sourceHeight = safeSrcH,
                                            cropSquare = latestCropSquare,
                                        )
                                        latestOnTransformChange(workingTransform)
                                        change.consume()
                                    }
                                }
                                CanvasDragMode.PAN -> {
                                    if (delta != Offset.Zero) {
                                        rawOffsetX += delta.x / canvasPx
                                        rawOffsetY += delta.y / canvasPx
                                        val snappedX = if (kotlin.math.abs(rawOffsetX) <= StickerTransform.CENTER_SNAP_THRESHOLD) 0f else rawOffsetX
                                        val snappedY = if (kotlin.math.abs(rawOffsetY) <= StickerTransform.CENTER_SNAP_THRESHOLD) 0f else rawOffsetY
                                        workingTransform = workingTransform.copy(
                                            offsetX = snappedX,
                                            offsetY = snappedY,
                                        ).clamped(safeSrcW, safeSrcH, latestCropSquare)
                                        if (snappedX != 0f) rawOffsetX = workingTransform.offsetX
                                        if (snappedY != 0f) rawOffsetY = workingTransform.offsetY
                                        snappedCenterX = snappedX == 0f
                                        snappedCenterY = snappedY == 0f
                                        latestOnTransformChange(workingTransform)
                                        change.consume()
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }

                    isInteracting = false
                    activeCorner = null
                    snappedCenterX = false
                    snappedCenterY = false

                    val elapsedMs = SystemClock.uptimeMillis() - downTimeMs
                    if (downOnCanvas && maxPointers == 1 && totalMoved < touchSlop && elapsedMs < 260L) {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastTapTimeMs <= 300L && (downPos - lastTapPos).getDistance() <= 44.dp.toPx()) {
                            latestOnTransformChange(StickerTransform.IDENTITY)
                            lastTapTimeMs = 0L
                        } else {
                            lastTapTimeMs = now
                            lastTapPos = downPos
                        }
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        header()
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(canvasSide)
                .onPlaced { canvasOrigin = it.positionInParent() }
                .clip(RoundedCornerShape(16.dp))
                .border(
                    width = if (isInteracting || scrubPositionMs != null) 1.5.dp else 1.dp,
                    color = if (isInteracting || scrubPositionMs != null) colors.accent else colors.line,
                    shape = RoundedCornerShape(16.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            StudioCheckerboard(modifier = Modifier.fillMaxSize())

            if (sourceImage != null && (!isAnimatedVideo || !videoFirstFrameReady)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val rect = transform.destRect(sourceImage.width, sourceImage.height, size.width, cropSquare)
                    drawImage(
                        image = sourceImage,
                        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                        dstSize = IntSize(
                            rect.width.roundToInt().coerceAtLeast(1),
                            rect.height.roundToInt().coerceAtLeast(1),
                        ),
                        filterQuality = FilterQuality.Medium,
                    )
                }
            } else if (!mediaReady && !loading) {
                Text(
                    text = stringResource(R.string.sticker_no_image),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(10.dp),
                )
            }

            if (isAnimatedVideo && videoUri != null) {
                // Two players take turns. An exact seek back to the clip start can take over half a second, so the
                // idle player already waits on that frame when the clip loops.
                var front by remember(videoUri) { mutableIntStateOf(0) }
                val idleReady = remember(videoUri) { BooleanArray(2) }
                Box(modifier = Modifier.fillMaxSize()) {
                    for (i in 0..1) {
                        val isFront = i == front
                        // It joins after the first picture, and leaves the decoder alone while a finger scrubs.
                        if (!isFront && (sourceImage == null || !videoFirstFrameReady || scrubPositionMs != null)) continue
                        key(i) {
                            StudioAnimatedVideoPreview(
                                uri = videoUri,
                                startMs = videoStartMs,
                                lengthMs = videoLengthMs,
                                scrubPositionMs = scrubPositionMs,
                                hasScrubFrame = scrubFrame != null,
                                onExactFrameShown = { if (isFront) onExactFrameShown(it) },
                                cropSquare = cropSquare,
                                transform = transform,
                                soundOn = soundOn,
                                paused = paused || !isFront,
                                onFirstFrameReady = { if (isFront) onVideoFirstFrameReady() },
                                onVideoSize = onVideoSize,
                                onPlayheadChanged = { if (isFront) onPlayheadChanged(it) },
                                onSeekSettled = { idleReady[i] = it },
                                onLoop = {
                                    val swap = idleReady[1 - i]
                                    if (swap) front = 1 - i
                                    swap
                                },
                                modifier = Modifier.fillMaxSize().zIndex(if (isFront) 1f else 0f),
                            )
                        }
                    }
                }
            }

            if (scrubFrame != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val rect = transform.destRect(safeSrcW, safeSrcH, size.width, cropSquare)
                    drawImage(
                        image = scrubFrame,
                        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                        dstSize = IntSize(
                            rect.width.roundToInt().coerceAtLeast(1),
                            rect.height.roundToInt().coerceAtLeast(1),
                        ),
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }

            // Bounding box, center snap guides, and 4 corner drag handles
            if (mediaReady && !loading) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val canvasPx = size.width
                    val handleInset = 7.dp.toPx()
                    val rect = transform.destRect(safeSrcW, safeSrcH, canvasPx, cropSquare)
                    val visL = rect.left.coerceIn(handleInset, canvasPx - handleInset)
                    val visT = rect.top.coerceIn(handleInset, canvasPx - handleInset)
                    val visR = rect.right.coerceIn(handleInset, canvasPx - handleInset)
                    val visB = rect.bottom.coerceIn(handleInset, canvasPx - handleInset)
                    val boxL = minOf(visL, visR)
                    val boxR = maxOf(visL, visR)
                    val boxT = minOf(visT, visB)
                    val boxB = maxOf(visT, visB)
                    val boxW = (boxR - boxL).coerceAtLeast(1f)
                    val boxH = (boxB - boxT).coerceAtLeast(1f)

                    if (isInteracting && snappedCenterX) {
                        drawLine(
                            color = colors.accent.copy(alpha = 0.7f),
                            start = Offset(canvasPx * 0.5f, 0f),
                            end = Offset(canvasPx * 0.5f, canvasPx),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    if (isInteracting && snappedCenterY) {
                        drawLine(
                            color = colors.accent.copy(alpha = 0.7f),
                            start = Offset(0f, canvasPx * 0.5f),
                            end = Offset(canvasPx, canvasPx * 0.5f),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    drawRect(
                        color = colors.accent.copy(alpha = if (isInteracting) 0.9f else 0.45f),
                        topLeft = Offset(boxL, boxT),
                        size = Size(boxW, boxH),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = if (isInteracting) 1.5.dp.toPx() else 1.dp.toPx(),
                        ),
                    )

                    val bracketLen = minOf(10.dp.toPx(), minOf(boxW, boxH) * 0.28f)
                    val bracketStroke = 2.2.dp.toPx()
                    val corners = listOf(
                        Triple(ResizeCorner.TOP_LEFT, Offset(boxL, boxT), Offset(1f, 1f)),
                        Triple(ResizeCorner.TOP_RIGHT, Offset(boxR, boxT), Offset(-1f, 1f)),
                        Triple(ResizeCorner.BOTTOM_LEFT, Offset(boxL, boxB), Offset(1f, -1f)),
                        Triple(ResizeCorner.BOTTOM_RIGHT, Offset(boxR, boxB), Offset(-1f, -1f)),
                    )
                    corners.forEach { (corner, pt, dir) ->
                        val isActive = activeCorner == corner
                        if (bracketLen >= 5.dp.toPx()) {
                            drawLine(
                                color = colors.accent,
                                start = pt,
                                end = Offset(pt.x + dir.x * bracketLen, pt.y),
                                strokeWidth = bracketStroke,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = colors.accent,
                                start = pt,
                                end = Offset(pt.x, pt.y + dir.y * bracketLen),
                                strokeWidth = bracketStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                        val outerR = if (isActive) 8.dp.toPx() else 5.5.dp.toPx()
                        val innerR = if (isActive) 6.dp.toPx() else 4.dp.toPx()
                        drawCircle(color = Color(0xD90D0E12), radius = outerR, center = pt)
                        drawCircle(color = colors.accent, radius = innerR, center = pt)
                        if (isActive) {
                            drawCircle(color = colors.onAccent, radius = 2.dp.toPx(), center = pt)
                        }
                    }
                }
            }

            scrubPositionMs?.let { scrubMs ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .clip(LunaShapes.Chip)
                        .background(Color(0xD90D0E12))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = studioFormatClock(scrubMs.toFloat()),
                        style = LunaTypography.Chip.copy(fontSize = 10.sp),
                        color = colors.accent,
                    )
                }
            }

            if (loading) {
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

        fun zoomTo(zoomIn: Boolean) = onTransformChange(
            transform.zoomAround(
                zoomFactor = transform.nextScaleStep(zoomIn) / transform.scale,
                pivotX = 0.5f,
                pivotY = 0.5f,
                sourceWidth = safeSrcW,
                sourceHeight = safeSrcH,
                cropSquare = cropSquare,
            ),
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                if (transform.isIdentity) {
                    Text(
                        text = stringResource(R.string.sticker_drag_resize_hint),
                        style = LunaTypography.Meta.copy(fontSize = 11.sp),
                        color = colors.muted,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(LunaShapes.Chip)
                            .background(colors.accentSoft)
                            .border(1.dp, colors.accent.copy(alpha = 0.7f), LunaShapes.Chip)
                            .clickable(enabled = enabled, role = Role.Button) { onTransformChange(StickerTransform.IDENTITY) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sticker_reset_transform),
                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                            color = colors.accent,
                        )
                    }
                }
            }
            StudioStepButton(
                icon = LunaIcons.Remove,
                label = stringResource(R.string.sticker_zoom_out),
                enabled = enabled && transform.scale > StickerTransform.MIN_SCALE,
                onClick = { zoomTo(zoomIn = false) },
            )
            Text(
                text = "${(transform.scale * 100f).roundToInt()}%",
                style = LunaTypography.Chip.copy(fontSize = 13.sp),
                color = if (transform.isIdentity) colors.text else colors.accent,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 44.dp),
            )
            StudioStepButton(
                icon = Icons.Rounded.Add,
                label = stringResource(R.string.sticker_zoom_in),
                enabled = enabled && transform.scale < StickerTransform.MAX_SCALE,
                onClick = { zoomTo(zoomIn = true) },
            )
        }
    }
}

@Composable
private fun StudioAnimatedVideoPreview(
    uri: Uri,
    startMs: Int,
    lengthMs: Int,
    scrubPositionMs: Int?,
    hasScrubFrame: Boolean,
    onExactFrameShown: (Int) -> Unit,
    cropSquare: Boolean,
    transform: StickerTransform,
    soundOn: Boolean,
    paused: Boolean,
    onFirstFrameReady: () -> Unit = {},
    onVideoSize: (IntSize) -> Unit = {},
    onPlayheadChanged: (Int) -> Unit = {},
    onSeekSettled: (Boolean) -> Unit,
    /** Called at the clip end; true when another player takes over, so this one only has to rewind. */
    onLoop: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val latestStartMs by rememberUpdatedState(startMs)
    val latestLengthMs by rememberUpdatedState(lengthMs)
    val latestScrubMs by rememberUpdatedState(scrubPositionMs)
    val latestCropSquare by rememberUpdatedState(cropSquare)
    val latestTransform by rememberUpdatedState(transform)
    val latestSoundOn by rememberUpdatedState(soundOn)
    val latestPaused by rememberUpdatedState(paused)
    val latestOnFirstFrame by rememberUpdatedState(onFirstFrameReady)
    val latestOnVideoSize by rememberUpdatedState(onVideoSize)
    val latestOnPlayhead by rememberUpdatedState(onPlayheadChanged)
    val latestOnExact by rememberUpdatedState(onExactFrameShown)
    val latestOnSettled by rememberUpdatedState(onSeekSettled)
    val latestOnLoop by rememberUpdatedState(onLoop)

    val playerHolder = remember(uri) { arrayOfNulls<MediaPlayer>(1) }
    val surfaceHolder = remember(uri) { arrayOfNulls<Surface>(1) }
    val textureHolder = remember(uri) { arrayOfNulls<TextureView>(1) }
    val videoSize = remember(uri) { intArrayOf(0, 0) }
    val preparedFlag = remember(uri) { booleanArrayOf(false) }
    val lastSeekMs = remember(uri) { intArrayOf(0) }

    fun seekExact(mp: MediaPlayer, targetMs: Int) {
        lastSeekMs[0] = targetMs
        latestOnSettled(false)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                mp.seekTo(targetMs.toLong(), MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(targetMs)
            }
        }
    }

    fun applyTransform() {
        val tv = textureHolder[0] ?: return
        val vw = videoSize[0]
        val vh = videoSize[1]
        val viewW = tv.width
        val viewH = tv.height
        if (vw <= 0 || vh <= 0 || viewW <= 0 || viewH <= 0) return
        val canvasSize = minOf(viewW, viewH).toFloat()
        val rect = latestTransform.destRect(vw, vh, canvasSize, latestCropSquare)
        val sx = rect.width / viewW.toFloat()
        val sy = rect.height / viewH.toFloat()
        val matrix = Matrix().apply {
            setScale(sx, sy, viewW / 2f, viewH / 2f)
            postTranslate(latestTransform.offsetX * viewW, latestTransform.offsetY * viewH)
        }
        tv.setTransform(matrix)
        tv.invalidate()
    }

    fun rewind(mp: MediaPlayer) {
        if (latestOnLoop()) {
            runCatching { if (mp.isPlaying) mp.pause() }
            seekExact(mp, latestStartMs)
        } else {
            seekExact(mp, latestStartMs)
            runCatching { if (!mp.isPlaying) mp.start() }
        }
    }

    fun releasePlayer() {
        preparedFlag[0] = false
        latestOnSettled(false)
        playerHolder[0]?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        playerHolder[0] = null
        surfaceHolder[0]?.let { runCatching { it.release() } }
        surfaceHolder[0] = null
    }

    fun startOnSurface(st: SurfaceTexture) {
        releasePlayer()
        val surface = Surface(st)
        surfaceHolder[0] = surface
        val mp = MediaPlayer()
        playerHolder[0] = mp
        runCatching {
            mp.setDataSource(context, uri)
            mp.setSurface(surface)
            val vol = if (latestSoundOn) 1f else 0f
            mp.setVolume(vol, vol)
            mp.setOnVideoSizeChangedListener { _, w, h ->
                videoSize[0] = w
                videoSize[1] = h
                if (w > 0 && h > 0) latestOnVideoSize(IntSize(w, h))
                applyTransform()
            }
            mp.setOnPreparedListener { ready ->
                preparedFlag[0] = true
                applyTransform()
                val scrub = latestScrubMs
                if (scrub != null) {
                    seekExact(ready, scrub)
                } else {
                    // A player that never started does not decode the frame it was sent to.
                    if (latestPaused) runCatching { ready.start(); ready.pause() }
                    seekExact(ready, latestStartMs)
                    if (!latestPaused) runCatching { ready.start() }
                }
            }
            mp.setOnSeekCompleteListener {
                val shownMs = lastSeekMs[0]
                latestOnSettled(true)
                // The event can arrive just before the picture reaches the TextureView.
                textureHolder[0]?.postDelayed({ latestOnExact(shownMs) }, 50L)
            }
            mp.setOnCompletionListener { done ->
                if (!latestPaused && latestScrubMs == null && preparedFlag[0]) rewind(done)
            }
            mp.prepareAsync()
        }.onFailure {
            releasePlayer()
        }
    }

    LaunchedEffect(uri, cropSquare, transform) {
        applyTransform()
    }

    LaunchedEffect(uri, soundOn) {
        val mp = playerHolder[0] ?: return@LaunchedEffect
        val vol = if (soundOn) 1f else 0f
        runCatching {
            mp.setVolume(vol, vol)
            if (soundOn && preparedFlag[0] && latestScrubMs == null) {
                seekExact(mp, latestStartMs)
                if (!mp.isPlaying && !latestPaused) mp.start()
            }
        }
    }

    LaunchedEffect(uri, paused) {
        val mp = playerHolder[0] ?: return@LaunchedEffect
        if (!preparedFlag[0]) return@LaunchedEffect
        runCatching {
            if (paused && mp.isPlaying) mp.pause()
            else if (!paused && latestScrubMs == null && !mp.isPlaying) mp.start()
        }
    }

    LaunchedEffect(uri, startMs) {
        val mp = playerHolder[0] ?: return@LaunchedEffect
        if (preparedFlag[0] && latestScrubMs == null) {
            seekExact(mp, startMs)
            latestOnPlayhead(startMs)
        }
    }

    // Real-time frame scrubbing while user drags Start or Clip length slider; resumes smooth loop on release.
    LaunchedEffect(uri, scrubPositionMs) {
        val mp = playerHolder[0] ?: return@LaunchedEffect
        if (!preparedFlag[0]) return@LaunchedEffect
        if (scrubPositionMs != null) {
            runCatching { if (mp.isPlaying) mp.pause() }
            // The prepared frame already follows the finger, so decode the exact one only when it rests.
            if (hasScrubFrame) delay(SCRUB_SETTLE_MS)
            seekExact(mp, scrubPositionMs)
        } else {
            seekExact(mp, latestStartMs)
            if (!latestPaused) runCatching { if (!mp.isPlaying) mp.start() }
        }
    }

    LaunchedEffect(uri, startMs, lengthMs, paused, scrubPositionMs != null) {
        if (paused || scrubPositionMs != null) return@LaunchedEffect
        while (true) {
            delay(80)
            val mp = playerHolder[0] ?: continue
            if (!preparedFlag[0] || latestScrubMs != null) continue
            runCatching {
                if (mp.isPlaying) {
                    val pos = mp.currentPosition
                    val endAt = latestStartMs + latestLengthMs
                    if (pos >= endAt || pos < latestStartMs - 250) {
                        rewind(mp)
                        latestOnPlayhead(latestStartMs)
                    } else {
                        latestOnPlayhead(pos)
                    }
                }
            }
        }
    }

    DisposableEffect(uri) {
        onDispose { releasePlayer() }
    }

    key(uri) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    textureHolder[0] = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            startOnSurface(surface)
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                            applyTransform()
                        }

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            releasePlayer()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                            latestOnFirstFrame()
                        }
                    }
                }
            },
            update = { tv ->
                textureHolder[0] = tv
                if (tv.isAvailable && playerHolder[0] == null) {
                    tv.surfaceTexture?.let(::startOnSurface)
                }
                applyTransform()
            },
        )
    }
}

@Composable
private fun StudioEditStickerSheetContent(
    entry: StickerEntry,
    imageFile: File,
    soundFile: File?,
    thumb: ImageBitmap?,
    isPackCover: Boolean,
    busy: Boolean,
    onSelectEmoji: (String) -> Unit,
    onReplaceMedia: () -> Unit,
    onChangeSound: () -> Unit,
    onRemoveSound: () -> Unit,
    onSetPackIcon: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LunaTheme.colors
    var sheetPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingSound by remember { mutableStateOf(false) }

    fun stopSound() {
        sheetPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        sheetPlayer = null
        playingSound = false
    }

    DisposableEffect(Unit) {
        onDispose { stopSound() }
    }

    val animatedDrawable by produceState<Drawable?>(null, entry.image, imageFile.lastModified()) {
        value = if (entry.isAnimated && Build.VERSION.SDK_INT >= 28 && imageFile.isFile) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(imageFile)
                    ImageDecoder.decodeDrawable(source).also { decoded ->
                        (decoded as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    DisposableEffect(animatedDrawable) {
        onDispose {
            if (Build.VERSION.SDK_INT >= 28) {
                (animatedDrawable as? AnimatedImageDrawable)?.stop()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                StudioCheckerboard(modifier = Modifier.fillMaxSize())
                val drawable = animatedDrawable
                if (drawable != null && Build.VERSION.SDK_INT >= 28) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                                    override fun onViewAttachedToWindow(v: android.view.View) {
                                        ((v as? ImageView)?.drawable as? AnimatedImageDrawable)?.start()
                                    }

                                    override fun onViewDetachedFromWindow(v: android.view.View) {
                                        ((v as? ImageView)?.drawable as? AnimatedImageDrawable)?.stop()
                                    }
                                })
                            }
                        },
                        update = { iv ->
                            if (iv.drawable !== drawable) iv.setImageDrawable(drawable)
                            iv.post {
                                if (iv.isAttachedToWindow) {
                                    (drawable as? AnimatedImageDrawable)?.let { if (!it.isRunning) it.start() }
                                }
                            }
                        },
                    )
                } else if (thumb != null) {
                    Image(
                        bitmap = thumb,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.sticker_edit_title),
                    style = LunaTypography.CardTitle.copy(fontSize = 17.sp),
                    color = colors.text,
                )
                val typeLabel = stringResource(
                    if (entry.isAnimated) R.string.sticker_type_animated else R.string.sticker_type_static,
                )
                val soundLabel = stringResource(R.string.sticker_type_sound)
                Text(
                    text = buildString {
                        append(typeLabel)
                        if (entry.sound != null) append(" · $soundLabel")
                        if (imageFile.isFile) append(" · ${imageFile.length() / 1024} KB")
                    },
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                if (soundFile != null && soundFile.isFile) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(LunaShapes.Control)
                            .background(if (playingSound) colors.accent else colors.tile)
                            .border(1.dp, if (playingSound) colors.accent else colors.line, LunaShapes.Control)
                            .clickable(role = Role.Button) {
                                if (playingSound) {
                                    stopSound()
                                } else {
                                    stopSound()
                                    runCatching {
                                        val mp = MediaPlayer().apply {
                                            setDataSource(soundFile.absolutePath)
                                            prepare()
                                            setOnCompletionListener { stopSound() }
                                            start()
                                        }
                                        sheetPlayer = mp
                                        playingSound = true
                                    }.onFailure { stopSound() }
                                }
                            }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (playingSound) LunaIcons.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = if (playingSound) colors.onAccent else colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(if (playingSound) R.string.sticker_stop_preview else R.string.sticker_play_preview),
                            style = LunaTypography.Chip.copy(fontSize = 12.sp),
                            color = if (playingSound) colors.onAccent else colors.text,
                        )
                    }
                }
            }
        }

        // Quick inline emoji update
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.sticker_emoji_label),
                style = LunaTypography.Meta.copy(fontSize = 12.sp),
                color = colors.muted,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                STUDIO_EMOJIS.forEach { e ->
                    val isSelected = e == entry.emoji
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) colors.accentSoft else colors.tile)
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) colors.accent else colors.line,
                                shape = CircleShape,
                            )
                            .clickable(enabled = !busy, role = Role.RadioButton) { onSelectEmoji(e) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(e, fontSize = 18.sp)
                    }
                }
            }
        }

        // Edit actions
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    stopSound()
                    onReplaceMedia()
                },
                enabled = !busy,
                shape = LunaShapes.Control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            ) {
                Icon(LunaIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sticker_replace_media), fontWeight = FontWeight.SemiBold)
            }

            if (StickerSound.isSupported) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            stopSound()
                            onChangeSound()
                        },
                        enabled = !busy,
                        shape = LunaShapes.Control,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Icon(LunaIcons.MusicNote, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (entry.sound != null) R.string.sticker_change_sound else R.string.sticker_add_audio_file),
                            color = colors.text,
                            style = LunaTypography.Chip,
                            maxLines = 1,
                        )
                    }
                    if (entry.sound != null) {
                        OutlinedButton(
                            onClick = {
                                stopSound()
                                onRemoveSound()
                            },
                            enabled = !busy,
                            shape = LunaShapes.Control,
                            border = BorderStroke(1.dp, colors.err.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sticker_remove_sound),
                                color = colors.err,
                                style = LunaTypography.Chip,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!isPackCover) {
                    OutlinedButton(
                        onClick = {
                            stopSound()
                            onSetPackIcon()
                        },
                        enabled = !busy,
                        shape = LunaShapes.Control,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sticker_set_pack_icon),
                            color = colors.text,
                            style = LunaTypography.Chip,
                            maxLines = 1,
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        stopSound()
                        onDelete()
                    },
                    enabled = !busy,
                    shape = LunaShapes.Control,
                    border = BorderStroke(1.dp, colors.err.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sticker_remove_one),
                        color = colors.err,
                        style = LunaTypography.Chip,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioPackTile(
    entry: StickerEntry,
    file: File,
    thumb: ImageBitmap?,
    animate: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val removeLabel = stringResource(R.string.sticker_remove_one)
    val animatedDrawable by produceState<Drawable?>(null, entry.image, entry.isAnimated, file.lastModified()) {
        value = if (entry.isAnimated && Build.VERSION.SDK_INT >= 28 && file.isFile) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(file)
                    ImageDecoder.decodeDrawable(source) { decoder, _, _ ->
                        decoder.setTargetSampleSize(2)
                    }.also { decoded ->
                        (decoded as? AnimatedImageDrawable)?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    DisposableEffect(animatedDrawable) {
        onDispose {
            if (Build.VERSION.SDK_INT >= 28) {
                (animatedDrawable as? AnimatedImageDrawable)?.stop()
            }
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.tile)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.accent else colors.line,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        val drawable = animatedDrawable
        if (drawable != null && Build.VERSION.SDK_INT >= 28) {
            AndroidView(
                modifier = Modifier.fillMaxSize().padding(4.dp),
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: android.view.View) {
                                ((v as? ImageView)?.drawable as? AnimatedImageDrawable)?.let { anim ->
                                    if (!anim.isRunning) anim.start()
                                }
                            }

                            override fun onViewDetachedFromWindow(v: android.view.View) {
                                ((v as? ImageView)?.drawable as? AnimatedImageDrawable)?.stop()
                            }
                        })
                    }
                },
                update = { iv ->
                    if (iv.drawable !== drawable) {
                        iv.setImageDrawable(drawable)
                    }
                    val anim = drawable as? AnimatedImageDrawable
                    if (animate) {
                        iv.post {
                            if (iv.isAttachedToWindow && anim != null && !anim.isRunning) {
                                anim.start()
                            }
                        }
                    } else {
                        anim?.stop()
                    }
                },
            )
        } else if (thumb != null) {
            Image(
                bitmap = thumb,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        }
        Row(
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (entry.isAnimated) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC141C0B)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            if (entry.sound != null) {
                Box(
                    modifier = Modifier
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
        }
        Text(
            text = entry.emoji,
            fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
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
private fun StudioCheckerboard(modifier: Modifier = Modifier) {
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

internal fun extractStickerSupportedUrl(rawText: String): String? {
    val candidate = UrlExtractor.extractFirstHttpUrl(rawText) ?: return null
    if (UrlExtractor.isGrabbableSocialUrl(candidate) || UrlExtractor.isSupportedMusicUrl(candidate)) {
        return candidate
    }
    val path = runCatching { java.net.URI(candidate).path.orEmpty() }.getOrDefault("")
    val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return if (ext in DIRECT_MEDIA_EXTENSIONS) candidate else null
}

private fun studioDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
    }
}.getOrNull()

private fun studioFormatSeconds(ms: Float): String = String.format(Locale.ROOT, "%.1f s", ms / 1000f)

private fun studioFormatClock(ms: Float, hundredths: Boolean = false): String {
    if (hundredths) {
        val total = (ms / 10f).toInt().coerceAtLeast(0)
        return String.format(Locale.ROOT, "%d:%02d.%02d", total / 6_000, total % 6_000 / 100, total % 100)
    }
    val totalTenths = (ms / 100f).toInt().coerceAtLeast(0)
    val mins = totalTenths / 600
    val secs = (totalTenths % 600) / 10
    val tenths = totalTenths % 10
    return String.format(Locale.ROOT, "%d:%02d.%d", mins, secs, tenths)
}
