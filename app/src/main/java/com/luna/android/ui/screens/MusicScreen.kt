package com.luna.android.ui.screens

import com.luna.android.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luna.android.mornye.MornyeDownloadOptions
import com.luna.android.mornye.MornyeEngine
import com.luna.android.mornye.MornyeEngineState
import com.luna.android.mornye.MornyeExtension
import com.luna.android.mornye.MornyePreferences
import com.luna.android.mornye.MornyeRepoExtension
import com.luna.android.mornye.MornyeTrack
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaCard
import com.luna.android.ui.components.NetworkThumbnail
import com.luna.android.ui.theme.LunaIcons
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import kotlinx.coroutines.launch

/** Retained across tab switches so checking Downloads doesn't wipe Music search results. */
class MusicSearchState {
    var query by mutableStateOf("")
    var resultTitle by mutableStateOf("")
    var tracks by mutableStateOf<List<MornyeTrack>>(emptyList())
    var searchError by mutableStateOf<String?>(null)
}

@Composable
fun MusicScreen(
    engine: MornyeEngine,
    engineState: MornyeEngineState,
    preferences: MornyePreferences,
    musicFolderLabel: String,
    queuedTrackKeys: Set<String>,
    onQueueTracks: (tracks: List<MornyeTrack>, options: MornyeDownloadOptions) -> Unit,
    onPickExtensionFile: () -> Unit,
    openExtensionsInitially: Boolean = false,
    onConsumeOpenExtensions: () -> Unit = {},
    initialMusicQuery: String? = null,
    onConsumeInitialMusicQuery: () -> Unit = {},
    extensionsRefreshKey: Int = 0,
    searchState: MusicSearchState = remember { MusicSearchState() },
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var showExtensions by rememberSaveable { mutableStateOf(openExtensionsInitially) }
    LaunchedEffect(openExtensionsInitially) {
        if (openExtensionsInitially) {
            showExtensions = true
            onConsumeOpenExtensions()
        }
    }
    BackHandler(enabled = showExtensions) { showExtensions = false }

    var searching by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    var installedExtensions by remember { mutableStateOf<List<MornyeExtension>>(emptyList()) }
    var extensionsLoaded by remember { mutableStateOf(false) }
    var extensionsBusy by remember { mutableStateOf(false) }
    var extensionsStatus by remember { mutableStateOf<String?>(null) }

    var pendingDownloadTracks by remember { mutableStateOf<List<MornyeTrack>>(emptyList()) }
    var pendingDownloadTitle by remember { mutableStateOf("") }

    fun refreshExtensions() {
        if (!engine.isSupported || extensionsBusy) return
        extensionsBusy = true
        scope.launch {
            engine.getInstalledExtensions()
                .onSuccess {
                    installedExtensions = it
                    extensionsLoaded = true
                }
                .onFailure { extensionsStatus = it.message }
            extensionsBusy = false
        }
    }

    LaunchedEffect(engine.isSupported, extensionsRefreshKey) {
        if (engine.isSupported && (!extensionsLoaded || extensionsRefreshKey > 0)) {
            refreshExtensions()
        }
    }

    fun runFind(raw: String) {
        val q = raw.trim()
        if (q.isEmpty() || searching) return
        focusManager.clearFocus()
        searching = true
        searchState.searchError = null
        scope.launch {
            val res = engine.find(q)
            searchState.tracks = res.tracks
            searchState.resultTitle = res.title
            searchState.searchError = res.error?.let { err ->
                if (err.startsWith("no extension found", ignoreCase = true)) {
                    "No installed extension supports this link. Install one from Extensions."
                } else {
                    err
                }
            }
            searching = false
        }
    }

    LaunchedEffect(initialMusicQuery) {
        val q = initialMusicQuery?.trim().orEmpty()
        if (q.isNotEmpty() && engine.isSupported) {
            showExtensions = false
            searchState.query = q
            onConsumeInitialMusicQuery()
            runFind(q)
        }
    }

    if (showExtensions) {
        ExtensionsScreen(
            engine = engine,
            extensions = installedExtensions,
            preferences = preferences,
            busy = extensionsBusy,
            statusMessage = extensionsStatus,
            onBack = { showExtensions = false },
            onRefresh = ::refreshExtensions,
            onPickExtensionFile = onPickExtensionFile,
            onStatus = { extensionsStatus = it },
            modifier = modifier,
        )
    } else {
        val overlayInsets = LocalOverlayInsets.current
        val enabledDownloadCount = installedExtensions.count { it.canDownload }
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = overlayInsets.calculateTopPadding() + 12.dp,
                bottom = overlayInsets.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.nav_music),
                        style = LunaTypography.PageTitle.copy(fontSize = 28.sp),
                        color = colors.text,
                    )
                    SidecarStatusPill(state = engineState)
                }
            }

            if (!engine.isSupported) {
                item {
                    LunaCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Mornye Engine Unavailable", style = LunaTypography.CardTitle, color = colors.text)
                        Text(
                            "The Mornye engine does not support this device (arm64 or x86_64 is required).",
                            style = LunaTypography.Meta,
                            color = colors.muted,
                        )
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LunaShapes.Control)
                            .background(colors.panel)
                            .border(1.dp, colors.line, LunaShapes.Control)
                            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = searchState.query,
                            onValueChange = { searchState.query = it },
                            placeholder = {
                                Text("Search tracks or paste link...", color = colors.faint, fontSize = 13.sp)
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runFind(searchState.query) }),
                            trailingIcon = if (searchState.query.isNotEmpty()) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) {
                                                searchState.query = ""
                                                searchState.tracks = emptyList()
                                                searchState.resultTitle = ""
                                                searchState.searchError = null
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear",
                                            tint = colors.muted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedTextColor = colors.text,
                                unfocusedTextColor = colors.text,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.tile)
                                .clickable(role = Role.Button) {
                                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        searchState.query = pasted
                                        runFind(pasted)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = LunaIcons.ContentPaste,
                                contentDescription = "Paste",
                                tint = colors.text,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(LunaShapes.Chip)
                                .background(if (searchState.query.isNotBlank()) colors.accent else colors.tile)
                                .clickable(enabled = !searching && searchState.query.isNotBlank(), role = Role.Button) {
                                    runFind(searchState.query)
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (searching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.onAccent,
                                )
                            } else {
                                Text(
                                    "Go",
                                    style = LunaTypography.Chip,
                                    color = if (searchState.query.isNotBlank()) colors.onAccent else colors.faint,
                                )
                            }
                        }
                    }
                }

                item {
                    Surface(
                        shape = LunaShapes.Tile,
                        color = colors.tile,
                        border = BorderStroke(1.dp, colors.rule),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val extLabel = if (installedExtensions.size == 1) "Extension" else "Extensions"
                                val providerLabel = if (enabledDownloadCount == 1) "Download Provider" else "Download Providers"
                                Text(
                                    text = "${installedExtensions.size} $extLabel · $enabledDownloadCount $providerLabel",
                                    style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = musicFolderLabel,
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(LunaShapes.Chip)
                                    .background(colors.card)
                                    .border(1.dp, colors.line, LunaShapes.Chip)
                                    .clickable(role = Role.Button) { showExtensions = true }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text("Extensions", style = LunaTypography.Chip, color = colors.text)
                            }
                        }
                    }
                }

                if (installedExtensions.isEmpty() && extensionsLoaded) {
                    item {
                        LunaCard(modifier = Modifier.fillMaxWidth()) {
                            Text("No extensions installed", style = LunaTypography.CardTitle, color = colors.text)
                            Text(
                                "Install .mornye-ext files or open an extension repository.",
                                style = LunaTypography.Meta,
                                color = colors.muted,
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { showExtensions = true },
                                shape = LunaShapes.Control,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.onAccent,
                                ),
                            ) {
                                Text("Install Extension", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                val tracks = searchState.tracks
                val resultTitle = searchState.resultTitle
                val searchError = searchState.searchError

                if (installedExtensions.isNotEmpty() && tracks.isEmpty() && !searching && searchError == null) {
                    item {
                        LunaCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            Text(
                                text = "Lossless music search",
                                style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                                color = colors.text,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Search by track, artist, or album — or paste a Spotify, Apple Music, Tidal, or Qobuz link to download in FLAC or Hi-Res.",
                                style = LunaTypography.Body,
                                color = colors.muted,
                            )
                        }
                    }
                }

                if (tracks.size > 1) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LunaShapes.Tile)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(colors.accentSoft, Color(0x263B52D4)),
                                    ),
                                )
                                .border(1.dp, Color(0x55D3F569), LunaShapes.Tile)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resultTitle.ifBlank { "Results" },
                                    style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                    color = colors.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${tracks.size} tracks",
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    pendingDownloadTitle = resultTitle.ifBlank { "${tracks.size} tracks" }
                                    pendingDownloadTracks = tracks
                                },
                                shape = LunaShapes.Chip,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.onAccent,
                                ),
                            ) {
                                Text("Download All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                searchError?.let { err ->
                    item {
                        LunaCard(modifier = Modifier.fillMaxWidth()) {
                            Text(err, style = LunaTypography.Meta, color = colors.warn)
                        }
                    }
                }

                items(tracks, key = { "${it.id}-${it.name}-${it.artists}" }) { track ->
                    val trackKey = "${track.id}:${track.name}"
                    val isQueued = trackKey in queuedTrackKeys
                    TrackResultCard(
                        track = track,
                        isQueued = isQueued,
                        onDownload = {
                            pendingDownloadTitle = track.name
                            pendingDownloadTracks = listOf(track)
                        },
                    )
                }
            }
        }
    }

    if (pendingDownloadTracks.isNotEmpty()) {
        MornyeDownloadOptionsSheet(
            title = pendingDownloadTitle,
            destinationLabel = musicFolderLabel,
            installedProviders = installedExtensions.filter { it.canDownload },
            preferences = preferences,
            onDismiss = { pendingDownloadTracks = emptyList() },
            onConfirm = { opts ->
                onQueueTracks(pendingDownloadTracks, opts)
                pendingDownloadTracks = emptyList()
            },
        )
    }
}

@Composable
private fun SidecarStatusPill(state: MornyeEngineState) {
    val colors = LunaTheme.colors
    val (label, dotColor) = when (state) {
        MornyeEngineState.ACTIVE -> "Sidecar Active" to colors.ok
        MornyeEngineState.IDLE -> "Idle · 0 MB" to colors.faint
        MornyeEngineState.UNAVAILABLE -> "Unavailable" to colors.err
    }
    Row(
        modifier = Modifier
            .clip(LunaShapes.Chip)
            .background(colors.card)
            .border(1.dp, colors.line, LunaShapes.Chip)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
        Text(label, style = LunaTypography.Chip, color = colors.muted)
    }
}

@Composable
private fun TrackResultCard(
    track: MornyeTrack,
    isQueued: Boolean,
    onDownload: () -> Unit,
) {
    val colors = LunaTheme.colors
    LunaCard(
        modifier = Modifier.fillMaxWidth(),
        shape = LunaShapes.Tile,
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.tile),
                contentAlignment = Alignment.Center,
            ) {
                if (track.coverUrl.startsWith("https://")) {
                    NetworkThumbnail(
                        url = track.coverUrl,
                        isVideo = false,
                        fallbackIcon = LunaIcons.MusicNote,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = LunaIcons.MusicNote,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.name,
                    style = LunaTypography.CardTitle.copy(fontSize = 13.5.sp),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildString {
                    append(track.artists)
                    if (track.albumName.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(track.albumName)
                    }
                }.ifBlank { "Track" }
                Text(
                    text = subtitle,
                    style = LunaTypography.Meta,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.formattedDuration.isNotEmpty() || track.source.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (track.source.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(LunaShapes.Chip)
                                    .background(colors.accentSoft)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(track.source, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                            }
                        }
                        if (track.formattedDuration.isNotEmpty()) {
                            Text(
                                text = track.formattedDuration,
                                style = LunaTypography.Meta.copy(fontFeatureSettings = "tnum"),
                                color = colors.faint,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(LunaShapes.Chip)
                    .background(if (isQueued) colors.okBg else colors.accent)
                    .clickable(enabled = !isQueued, role = Role.Button, onClick = onDownload)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    text = if (isQueued) "Queued" else "Download",
                    style = LunaTypography.Chip,
                    color = if (isQueued) colors.ok else colors.onAccent,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MornyeDownloadOptionsSheet(
    title: String,
    destinationLabel: String,
    installedProviders: List<MornyeExtension>,
    preferences: MornyePreferences,
    onDismiss: () -> Unit,
    onConfirm: (MornyeDownloadOptions) -> Unit,
) {
    val colors = LunaTheme.colors
    var selectedProviderId by remember { mutableStateOf("") }
    var selectedQuality by remember { mutableStateOf(preferences.defaultQuality.value) }
    var qualityFallback by remember { mutableStateOf(preferences.qualityFallback.value) }
    var providerFallback by remember { mutableStateOf(preferences.providerFallback.value) }
    var embedMetadata by remember { mutableStateOf(preferences.embedMetadata.value) }
    var embedLyrics by remember { mutableStateOf(preferences.embedLyrics.value) }

    val qualityPresets = listOf(
        Triple("HI_RES_LOSSLESS", "Hi-Res FLAC Max", "24-bit / 192kHz"),
        Triple("HI_RES", "Hi-Res FLAC", "24-bit / 96kHz"),
        Triple("LOSSLESS", "FLAC Lossless", "16-bit / 44.1kHz"),
        Triple("HIGH", "High", "320 kbps"),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.statusBarsPadding(),
        containerColor = colors.panel,
        scrimColor = Color(0xA607090C),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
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
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title.ifBlank { "Download Options" },
                        style = LunaTypography.CardTitle.copy(fontSize = 17.sp),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(destinationLabel, style = LunaTypography.Meta, color = colors.muted)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(colors.tile)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.text, modifier = Modifier.size(18.dp))
                }
            }

            Text("PROVIDER", style = LunaTypography.Chip, color = colors.faint)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val autoSelected = selectedProviderId.isEmpty()
                ProviderChip("Auto (Download Priority)", autoSelected) { selectedProviderId = "" }
                installedProviders.forEach { ext ->
                    ProviderChip(ext.label, selectedProviderId == ext.id) { selectedProviderId = ext.id }
                }
            }

            Text("AUDIO QUALITY", style = LunaTypography.Chip, color = colors.faint)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                qualityPresets.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { (id, label, desc) ->
                            val selected = selectedQuality == id
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(LunaShapes.Inner)
                                    .background(if (selected) colors.accentSoft else colors.card)
                                    .border(1.dp, if (selected) colors.accent else colors.rule, LunaShapes.Inner)
                                    .clickable(role = Role.RadioButton) { selectedQuality = id }
                                    .padding(10.dp),
                            ) {
                                Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colors.text)
                                Text(desc, fontSize = 11.sp, color = colors.muted)
                            }
                        }
                    }
                }
            }

            Text("OPTIONS", style = LunaTypography.Chip, color = colors.faint)
            LunaCard(
                modifier = Modifier.fillMaxWidth(),
                shape = LunaShapes.Tile,
                backgroundColor = colors.card,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                OptionSwitchRow("Quality Fallback", "Step down if unavailable", qualityFallback) { qualityFallback = it }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rule))
                OptionSwitchRow("Fallback Extensions", "Try backup providers", providerFallback) { providerFallback = it }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rule))
                OptionSwitchRow("Embed Metadata", "Tags & cover art", embedMetadata) { embedMetadata = it }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.rule))
                OptionSwitchRow("Embed Lyrics", "Synced .lrc", embedLyrics) { embedLyrics = it }
            }

            Button(
                onClick = {
                    preferences.setDefaultQuality(selectedQuality)
                    preferences.setQualityFallback(qualityFallback)
                    preferences.setProviderFallback(providerFallback)
                    preferences.setEmbedMetadata(embedMetadata)
                    preferences.setEmbedLyrics(embedLyrics)
                    onConfirm(
                        MornyeDownloadOptions(
                            providerId = selectedProviderId,
                            quality = selectedQuality,
                            qualityFallback = qualityFallback,
                            providerFallback = providerFallback,
                            embedMetadata = embedMetadata,
                            embedLyrics = embedLyrics,
                        ),
                    )
                },
                shape = LunaShapes.Control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Start Download", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ProviderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .clip(LunaShapes.Chip)
            .background(if (selected) colors.accent else colors.card)
            .border(1.dp, if (selected) colors.accent else colors.rule, LunaShapes.Chip)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(label, style = LunaTypography.Chip, color = if (selected) colors.onAccent else colors.text)
    }
}

@Composable
private fun OptionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = LunaTypography.CardTitle.copy(fontSize = 13.sp), color = colors.text)
            Text(subtitle, style = LunaTypography.Meta, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.panel,
            ),
        )
    }
}

@Composable
fun ExtensionsScreen(
    engine: MornyeEngine,
    extensions: List<MornyeExtension>,
    preferences: MornyePreferences,
    busy: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPickExtensionFile: () -> Unit,
    onStatus: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val scope = rememberCoroutineScope()
    val overlayInsets = LocalOverlayInsets.current

    var repoUrl by rememberSaveable { mutableStateOf(preferences.lastRepoUrl.value) }
    var resolvedRepoUrl by rememberSaveable { mutableStateOf("") }
    var repoCatalog by remember { mutableStateOf<List<MornyeRepoExtension>>(emptyList()) }
    var repoLoading by remember { mutableStateOf(false) }

    val order = preferences.providerOrder.value
    val fallbackDisabled = preferences.fallbackDisabled.value
    val sorted = remember(extensions, order) {
        val map = order.withIndex().associate { it.value.lowercase() to it.index }
        extensions.withIndex()
            .sortedWith(compareBy({ map[it.value.id.lowercase()] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }
    val downloadIds = sorted.filter { it.hasDownloadProvider }.map { it.id }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = overlayInsets.calculateTopPadding() + 12.dp,
            bottom = overlayInsets.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.card)
                            .border(1.dp, colors.line, CircleShape)
                            .clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.text, modifier = Modifier.size(18.dp))
                    }
                    Text("Extensions", style = LunaTypography.PageTitle.copy(fontSize = 22.sp), color = colors.text)
                }
                Box(
                    modifier = Modifier
                        .clip(LunaShapes.Chip)
                        .background(colors.accentSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("0 Bundled", style = LunaTypography.Chip, color = colors.accent)
                }
            }
        }

        statusMessage?.takeIf { it.isNotBlank() }?.let { msg ->
            item {
                LunaCard(modifier = Modifier.fillMaxWidth()) {
                    Text(msg, style = LunaTypography.Meta, color = colors.muted)
                }
            }
        }

        item {
            LunaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Installed Extensions", style = LunaTypography.CardTitle, color = colors.text)
                        Text("Set download order and fallback", style = LunaTypography.Meta, color = colors.muted)
                    }
                    OutlinedButton(
                        onClick = onPickExtensionFile,
                        shape = LunaShapes.Chip,
                        border = BorderStroke(1.dp, colors.line),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Install", color = colors.text, fontSize = 12.sp)
                    }
                }

                if (sorted.isEmpty()) {
                    Text(
                        if (busy) "Loading extensions..." else "No extensions installed.",
                        style = LunaTypography.Meta,
                        color = colors.faint,
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    sorted.forEach { ext ->
                        val dlPos = downloadIds.indexOf(ext.id)
                        val isBackupAllowed = fallbackDisabled.none { it.equals(ext.id, ignoreCase = true) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LunaShapes.Tile)
                                .background(colors.tile)
                                .border(1.dp, colors.rule, LunaShapes.Tile)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${ext.label} ${ext.version}",
                                        style = LunaTypography.CardTitle.copy(fontSize = 13.5.sp),
                                        color = colors.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val cap = when {
                                        ext.status == "error" -> "Error: ${ext.errorMessage}"
                                        ext.hasDownloadProvider -> "Download Provider"
                                        else -> "Metadata Provider"
                                    }
                                    Text(
                                        cap,
                                        style = LunaTypography.Meta,
                                        color = if (ext.status == "error") colors.err else if (ext.canDownload) colors.ok else colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Switch(
                                    checked = ext.enabled,
                                    onCheckedChange = { want ->
                                        scope.launch {
                                            engine.setExtensionEnabled(ext.id, want)
                                                .onFailure { onStatus(it.message) }
                                            onRefresh()
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccent,
                                        checkedTrackColor = colors.accent,
                                    ),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (ext.hasDownloadProvider) {
                                        SmallExtAction("↑", enabled = dlPos > 0) {
                                            val updated = downloadIds.toMutableList()
                                            val tmp = updated[dlPos]
                                            updated[dlPos] = updated[dlPos - 1]
                                            updated[dlPos - 1] = tmp
                                            preferences.setProviderOrder(updated)
                                            scope.launch {
                                                engine.setProviderPriority(updated)
                                                onRefresh()
                                            }
                                        }
                                        SmallExtAction("↓", enabled = dlPos in 0 until downloadIds.lastIndex) {
                                            val updated = downloadIds.toMutableList()
                                            val tmp = updated[dlPos]
                                            updated[dlPos] = updated[dlPos + 1]
                                            updated[dlPos + 1] = tmp
                                            preferences.setProviderOrder(updated)
                                            scope.launch {
                                                engine.setProviderPriority(updated)
                                                onRefresh()
                                            }
                                        }
                                        SmallExtAction(
                                            if (isBackupAllowed) "Fallback ✓" else "Fallback",
                                            accent = isBackupAllowed,
                                        ) {
                                            val nextDisabled = if (isBackupAllowed) {
                                                fallbackDisabled + ext.id
                                            } else {
                                                fallbackDisabled.filterNot { it.equals(ext.id, ignoreCase = true) }
                                            }
                                            preferences.setFallbackDisabled(nextDisabled)
                                            val allowed = downloadIds.filter { id ->
                                                nextDisabled.none { it.equals(id, ignoreCase = true) }
                                            }
                                            scope.launch {
                                                engine.setFallbackExtensionIds(allowed)
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .clip(LunaShapes.Chip)
                                                .background(colors.panel)
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Text("Metadata Only", fontSize = 11.sp, color = colors.muted)
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(LunaShapes.Inner)
                                        .background(colors.errBg)
                                        .clickable(role = Role.Button) {
                                            scope.launch {
                                                engine.removeExtension(ext.id)
                                                    .onFailure { onStatus(it.message) }
                                                onRefresh()
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = colors.err, modifier = Modifier.size(13.dp))
                                        Text("Uninstall", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.err)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }

        item {
            LunaCard(modifier = Modifier.fillMaxWidth()) {
                Text("Extension Repositories", style = LunaTypography.CardTitle, color = colors.text)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = repoUrl,
                        onValueChange = { repoUrl = it },
                        placeholder = { Text("https://...", color = colors.faint) },
                        singleLine = true,
                        shape = LunaShapes.Tile,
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
                    Button(
                        onClick = {
                            val trimmed = repoUrl.trim()
                            if (!trimmed.startsWith("https://")) {
                                onStatus("Use an https:// repository URL.")
                                return@Button
                            }
                            repoLoading = true
                            scope.launch {
                                engine.openRepository(trimmed)
                                    .onSuccess { (resolved, items) ->
                                        resolvedRepoUrl = resolved
                                        repoCatalog = items
                                        preferences.setLastRepoUrl(trimmed)
                                        onStatus(if (items.isEmpty()) "Repository is empty." else null)
                                    }
                                    .onFailure { onStatus(it.message) }
                                repoLoading = false
                            }
                        },
                        enabled = !repoLoading && repoUrl.isNotBlank(),
                        shape = LunaShapes.Chip,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent,
                        ),
                    ) {
                        Text(if (repoLoading) "..." else "Open", fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LunaShapes.Inner)
                        .background(colors.warnBg)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        "Only install extensions from trusted sources.",
                        style = LunaTypography.Meta,
                        color = colors.warn,
                    )
                }
                repoCatalog.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LunaShapes.Tile)
                            .background(colors.tile)
                            .border(1.dp, colors.rule, LunaShapes.Tile)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${item.label} ${item.version}",
                                style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                item.description.ifBlank { "Extension" },
                                style = LunaTypography.Meta,
                                color = colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        val isAdded = extensions.any { it.id.equals(item.id, ignoreCase = true) }
                        val actionLabel = when {
                            isAdded && item.hasUpdate -> "Update"
                            isAdded -> "Added"
                            else -> "Install"
                        }
                        Button(
                            onClick = {
                                if (resolvedRepoUrl.isEmpty()) return@Button
                                repoLoading = true
                                scope.launch {
                                    engine.installOrUpdateRepoExtension(item.id, resolvedRepoUrl, isAdded && item.hasUpdate)
                                        .onSuccess { msg ->
                                            repoCatalog = repoCatalog.map { entry ->
                                                if (entry.id.equals(item.id, ignoreCase = true)) {
                                                    entry.copy(isInstalled = true, hasUpdate = false)
                                                } else {
                                                    entry
                                                }
                                            }
                                            onStatus(msg)
                                            onRefresh()
                                        }
                                        .onFailure { onStatus(it.message) }
                                    repoLoading = false
                                }
                            },
                            enabled = !repoLoading && (!isAdded || item.hasUpdate),
                            shape = LunaShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isAdded && !item.hasUpdate) colors.okBg else colors.accent,
                                contentColor = if (isAdded && !item.hasUpdate) colors.ok else colors.onAccent,
                            ),
                        ) {
                            Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallExtAction(
    label: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panel)
            .border(1.dp, if (accent) colors.accent else colors.rule, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !enabled -> colors.faint
                accent -> colors.accent
                else -> colors.text
            },
        )
    }
}
