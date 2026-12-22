package com.luna.android.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import android.widget.VideoView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.luna.android.R
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_ZOOM = 5f
private const val MAX_PHOTO_SIDE = 3072

private val PREVIEW_CATEGORIES = setOf(MediaCategory.PHOTO, MediaCategory.VIDEO, MediaCategory.AUDIO)

internal val DownloadItem.canPreview: Boolean
    get() = status == DownloadStatus.COMPLETED && category in PREVIEW_CATEGORIES &&
        !(contentUri.isNullOrBlank() && localFilePath.isNullOrBlank())

private fun DownloadItem.mediaUri(): Uri =
    contentUri?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: Uri.fromFile(File(localFilePath.orEmpty()))

/** Full-screen photo, video and audio viewer. Swipe moves through [items]. */
@Composable
fun MediaPreviewDialog(
    items: List<DownloadItem>,
    startId: String,
    onOpenExternally: (DownloadItem) -> Unit,
    onShare: (DownloadItem) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window?.let {
                // Without this the dialog starts below the status bar and its bottom controls fall off the screen.
                it.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                it.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                it.attributes = it.attributes.apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                WindowCompat.getInsetsController(it, it.decorView).run {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        val pager = rememberPagerState(initialPage = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)) { items.size }
        var zoomed by remember { mutableStateOf(false) }
        LaunchedEffect(pager.settledPage) { zoomed = false }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pager,
                key = { items[it].id },
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = items[page]
                val active = page == pager.settledPage
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (item.category == MediaCategory.PHOTO) {
                        PhotoPage(item, active, onZoomedChange = { zoomed = it })
                    } else if (active) {
                        PlayerPage(item)
                    }
                }
            }
            items.getOrNull(pager.currentPage)?.let { item ->
                PreviewTopBar(
                    item = item,
                    position = if (items.size > 1) "${pager.currentPage + 1}/${items.size}" else null,
                    onOpenExternally = { onOpenExternally(item) },
                    onShare = { onShare(item) },
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun PreviewTopBar(
    item: DownloadItem,
    position: String?,
    onOpenExternally: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x99000000))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, stringResource(R.string.action_close), tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(item.name, style = LunaTypography.CardTitle, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOfNotNull(position, rememberMediaDetails(item)).joinToString(" · "),
                style = LunaTypography.Meta,
                color = Color(0xFFBDBDBD),
            )
        }
        IconButton(onClick = onOpenExternally) {
            Icon(LunaIcons.OpenInNew, stringResource(R.string.preview_open_external), tint = Color.White)
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Rounded.Share, stringResource(R.string.action_share), tint = Color.White)
        }
    }
}

private sealed interface PhotoState {
    data object Loading : PhotoState
    data object Failed : PhotoState
    data class Ready(val bitmap: Bitmap) : PhotoState
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoPage(item: DownloadItem, active: Boolean, onZoomedChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val photo by produceState<PhotoState>(PhotoState.Loading, item.id) {
        value = withContext(Dispatchers.IO) {
            try {
                decodePhoto(context, item.mediaUri())?.let { PhotoState.Ready(it) }
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        } ?: PhotoState.Failed
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun update(newScale: Float, newOffset: Offset) {
        scale = newScale.coerceIn(1f, MAX_ZOOM)
        offset = clampPan(newOffset, scale, size.width, size.height)
        onZoomedChange(scale > 1f)
    }
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    when (val state = photo) {
        PhotoState.Loading -> CircularProgressIndicator(color = LunaTheme.colors.accent)
        PhotoState.Failed -> PreviewFailed()
        is PhotoState.Ready -> Image(
            bitmap = remember(state.bitmap) { state.bitmap.asImageBitmap() },
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size = it }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { if (scale > 1f) update(1f, Offset.Zero) else update(2.5f, Offset.Zero) })
                }
                .transformable(
                    state = rememberTransformableState { zoom, pan, _ -> update(scale * zoom, offset + pan) },
                    canPan = { scale > 1f },
                )
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

/** Keeps a zoomed photo from being dragged off the screen. */
internal fun clampPan(offset: Offset, scale: Float, width: Int, height: Int): Offset {
    val maxX = width * (scale - 1f) / 2f
    val maxY = height * (scale - 1f) / 2f
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

private fun decodePhoto(context: Context, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = if (uri.scheme == "file") {
            ImageDecoder.createSource(File(uri.path.orEmpty()))
        } else {
            ImageDecoder.createSource(context.contentResolver, uri)
        }
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > MAX_PHOTO_SIDE) {
                val ratio = MAX_PHOTO_SIDE.toFloat() / longest
                decoder.setTargetSize(
                    (info.size.width * ratio).toInt().coerceAtLeast(1),
                    (info.size.height * ratio).toInt().coerceAtLeast(1),
                )
            }
        }
    }
    // shortcut: ignores EXIF rotation on Android 8.x, add androidx.exifinterface if users there report sideways photos.
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / sample > MAX_PHOTO_SIDE) sample *= 2
    opts.inJustDecodeBounds = false
    opts.inSampleSize = sample
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}

@Composable
private fun BoxScope.PlayerPage(item: DownloadItem) {
    val colors = LunaTheme.colors
    var view by remember { mutableStateOf<VideoView?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var aspect by remember { mutableStateOf<Float?>(null) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by rememberSaveable { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }

    fun toggle() {
        val video = view?.takeIf { ready } ?: return
        if (video.isPlaying) video.pause() else video.start()
        playing = video.isPlaying
    }

    // VideoView.seekTo jumps to the previous keyframe, seconds away in many clips.
    fun seekExact(ms: Int) {
        runCatching { checkNotNull(player).seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST) }.onFailure { view?.seekTo(ms) }
    }

    if (failed) {
        PreviewFailed()
        return
    }

    // VideoView drops its player when the app leaves the screen; onPrepared restores the position from here.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        view?.takeIf { ready }?.let {
            positionMs = it.currentPosition
            it.pause()
        }
        playing = false
    }
    LaunchedEffect(playing, ready, dragging) {
        while (playing && ready && !dragging) {
            view?.let {
                positionMs = it.currentPosition
                // Another app can take the audio, so follow the real state.
                if (!it.isPlaying && positionMs > 0) playing = false
            }
            delay(200)
        }
    }

    AndroidView(
        factory = { ctx ->
            VideoView(ctx).apply {
                setOnPreparedListener { mp ->
                    player = mp
                    aspect = if (mp.videoWidth > 0 && mp.videoHeight > 0) mp.videoWidth.toFloat() / mp.videoHeight else null
                    durationMs = duration.coerceAtLeast(0)
                    if (positionMs > 0) seekExact(positionMs)
                    if (playing) start()
                    ready = true
                }
                setOnCompletionListener {
                    playing = false
                    positionMs = 0
                    seekTo(1)
                }
                setOnErrorListener { _, _, _ ->
                    failed = true
                    true
                }
                setVideoURI(item.mediaUri())
                view = this
            }
        },
        onRelease = {
            it.stopPlayback()
            view = null
            player = null
        },
        modifier = Modifier.align(Alignment.Center).then(aspect?.let { Modifier.aspectRatio(it) } ?: Modifier.fillMaxSize()),
    )
    if (item.category == MediaCategory.AUDIO) {
        Icon(LunaIcons.MusicNote, contentDescription = null, tint = colors.accent, modifier = Modifier.size(96.dp))
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { toggle() }) })
    if (!ready) CircularProgressIndicator(color = colors.accent)

    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Color(0x99000000))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = ::toggle, enabled = ready) {
            Icon(
                imageVector = if (playing) LunaIcons.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (playing) R.string.action_pause else R.string.action_play),
                tint = Color.White,
            )
        }
        Text(playbackTime(positionMs), style = LunaTypography.Meta, color = Color.White)
        val seekLabel = stringResource(R.string.preview_seek)
        Slider(
            value = positionMs.toFloat().coerceIn(0f, durationMs.coerceAtLeast(1).toFloat()),
            onValueChange = {
                dragging = true
                positionMs = it.toInt()
            },
            onValueChangeFinished = {
                seekExact(positionMs)
                dragging = false
            },
            valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
            enabled = ready && durationMs > 0,
            colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = seekLabel },
        )
        Text(playbackTime(durationMs), style = LunaTypography.Meta, color = Color.White, modifier = Modifier.padding(end = 8.dp))
    }
}

private fun playbackTime(ms: Int): String = mediaDetailsLabel(ms.toLong(), 0, 0).ifEmpty { "0:00" }

@Composable
private fun PreviewFailed() {
    Text(
        text = stringResource(R.string.preview_failed),
        style = LunaTypography.Body,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(32.dp),
    )
}
